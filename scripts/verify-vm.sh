#!/usr/bin/env bash
# Boot a Golden Gate Desktop ISO in QEMU (headless) and verify that it really
# starts and works, using ADB over the VM's user-mode network:
#   - the VM boots Android and Golden Gate Desktop becomes the HOME app and
#     the resumed (foreground) activity
#   - the Setup Assistant can be skipped, the desktop is shown and the app
#     process stays alive with a clean crash log
#   - screenshots are captured from inside the running desktop
#   - the desktop answers touch input: tapping Safari in the Dock opens it
#
# Usage: scripts/verify-vm.sh <ISO> <OUT_DIR> [BOOT_TIMEOUT_SECONDS]
# Env:   ADB_PORT (default 15555), QEMU_BIN, QEMU_BIOS_ARGS (extra QEMU args, e.g. "-L dir"),
#        ADB (path to adb), FORCE_TCG=1 to skip KVM, GUEST_IP (default 10.0.2.15).
set -uo pipefail

ISO="${1:?usage: verify-vm.sh <ISO> <OUT_DIR> [timeout]}"
OUT="${2:?usage: verify-vm.sh <ISO> <OUT_DIR> [timeout]}"
TIMEOUT="${3:-420}"
ADB_PORT="${ADB_PORT:-15555}"
GUEST_IP="${GUEST_IP:-10.0.2.15}"
QEMU_BIN="${QEMU_BIN:-qemu-system-x86_64}"
ADB_BIN="${ADB:-adb}"
SERIAL="127.0.0.1:$ADB_PORT"
APP="io.github.goldengate.desktop"
mkdir -p "$OUT"
OUT_ABS="$(cd "$OUT" && pwd)"
TMP="$(mktemp -d "${TMPDIR:-/tmp}/ggvm.XXXXXX")"
MON="$TMP/monitor.sock"
QPID="$TMP/qemu.pid"
QEMU_LOG="$OUT_ABS/qemu.log"
FAILED=0

say() { printf '\033[1;36m[vm]\033[0m %s\n' "$*"; }
ok()  { printf '\033[1;32m[vm] PASS:\033[0m %s\n' "$*"; echo "PASS: $*" >> "$OUT_ABS/summary.txt"; }
bad() { printf '\033[1;31m[vm] FAIL:\033[0m %s\n' "$*"; echo "FAIL: $*" >> "$OUT_ABS/summary.txt"; FAILED=1; }
: > "$OUT_ABS/summary.txt"

cleanup() {
  "$ADB_BIN" disconnect "$SERIAL" >/dev/null 2>&1 || true
  if [ -f "$QPID" ]; then
    local pid; pid="$(cat "$QPID" 2>/dev/null || true)"
    [ -n "$pid" ] && kill "$pid" 2>/dev/null || true
    for _ in 1 2 3 4 5 6 7 8 9 10; do kill -0 "$pid" 2>/dev/null || break; sleep 0.5; done
    kill -9 "$pid" 2>/dev/null || true
  fi
  rm -rf "$TMP"
}
trap cleanup EXIT

# Convert a QEMU PPM screendump to PNG with the Python standard library only.
ppm_to_png() {
  python3 - "$1" "$2" <<'PY'
import struct, sys, zlib
src, dst = sys.argv[1], sys.argv[2]
data = open(src, "rb").read()
idx, toks = 0, []
while len(toks) < 4:
    while data[idx:idx+1].isspace(): idx += 1
    if data[idx:idx+1] == b"#":
        while data[idx:idx+1] not in (b"\n", b""): idx += 1
        continue
    start = idx
    while not data[idx:idx+1].isspace(): idx += 1
    toks.append(data[start:idx])
idx += 1
assert toks[0] == b"P6", toks
w, h, maxv = int(toks[1]), int(toks[2]), int(toks[3])
assert maxv == 255
raw = data[idx:idx + w*h*3]
rows = b"".join(b"\x00" + raw[y*w*3:(y+1)*w*3] for y in range(h))
def chunk(t, d):
    return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) \
      + chunk(b"IDAT", zlib.compress(rows, 6)) + chunk(b"IEND", b"")
open(dst, "wb").write(png)
PY
}

# Talk to the QEMU monitor (HMP) through its unix socket.
monitor() {
  python3 - "$MON" "$*" <<'PY'
import socket, sys, time
sock, cmd = sys.argv[1], sys.argv[2]
try:
    s = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM); s.settimeout(5); s.connect(sock)
    time.sleep(0.15)
    try: s.recv(65536)
    except Exception: pass
    s.sendall((cmd + "\n").encode()); time.sleep(0.6)
    try: s.recv(65536)
    except Exception: pass
    s.close()
except Exception as e:
    print("monitor error:", e, file=sys.stderr)
PY
}

screendump() { # <png path>
  local ppm="$TMP/shot.ppm"
  rm -f "$ppm"
  monitor "screendump $ppm"
  for _ in $(seq 1 20); do [ -s "$ppm" ] && break; sleep 0.25; done
  if [ -s "$ppm" ]; then ppm_to_png "$ppm" "$1" && return 0; fi
  return 1
}

adb_shell() { "$ADB_BIN" -s "$SERIAL" shell "$@" 2>/dev/null | tr -d '\r'; }

ui_dump() { # <dest file>
  local i
  for i in $(seq 1 8); do
    adb_shell "rm -f /data/local/tmp/ui.xml; uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1; cat /data/local/tmp/ui.xml" > "$1" 2>/dev/null || true
    if grep -q "<hierarchy" "$1" 2>/dev/null; then return 0; fi
    sleep 2
  done
  return 1
}

# Find the center of a small UI node whose text or content-desc equals <label>,
# preferring the lowest (Dock) node. Prints "x y" or nothing.
ui_find() { # <xml file> <label> [dock-only]
  python3 - "$1" "$2" "${3:-}" <<'PY'
import re, sys
xml = open(sys.argv[1], encoding="utf-8", errors="replace").read()
label, dock = sys.argv[2], sys.argv[3] == "dock"
cands = []
for m in re.finditer(r'<node[^>]*>', xml):
    tag = m.group(0)
    if not re.search(r'(?:text|content-desc)="%s"' % re.escape(label), tag):
        continue
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
    if not b:
        continue
    x1, y1, x2, y2 = map(int, b.groups())
    if x2 - x1 > 0 and y2 - y1 > 0 and (x2 - x1) < 420 and (y2 - y1) < 420:
        cands.append(((x1 + x2) // 2, (y1 + y2) // 2, y2))
if not cands:
    sys.exit(1)
cands.sort(key=lambda c: (-c[2] if dock else c[1]))
print(cands[0][0], cands[0][1])
PY
}

tap_label() { # <xml file> <label> [dock-only]
  local xy
  xy="$(ui_find "$1" "$2" "${3:-}")" || return 1
  # shellcheck disable=SC2086
  adb_shell "input tap $xy" >/dev/null 2>&1
  return 0
}

screenshot() { # <name.png> [fallback-screendump]
  local dest="$OUT_ABS/$1"
  "$ADB_BIN" -s "$SERIAL" exec-out screencap -p > "$dest" 2>/dev/null || true
  if [ ! -s "$dest" ]; then screendump "$dest" || true; fi
  [ -s "$dest" ]
}

# ---------------------------------------------------------------------------
# Start QEMU
# ---------------------------------------------------------------------------
[ -f "$ISO" ] || { echo "ISO not found: $ISO" >&2; exit 2; }
command -v "$QEMU_BIN" >/dev/null 2>&1 || { echo "qemu-system-x86_64 not found" >&2; exit 2; }
command -v "$ADB_BIN" >/dev/null 2>&1 || { echo "adb not found (set ADB=/path/to/adb)" >&2; exit 2; }

ACCEL=()
if [ -z "${FORCE_TCG:-}" ] && [ -r /dev/kvm ] && [ -w /dev/kvm ]; then
  ACCEL=(-enable-kvm -cpu host)
  say "Acceleration: KVM"
else
  ACCEL=(-accel tcg,thread=multi -cpu max)
  say "Acceleration: TCG (software emulation, slower)"
fi

say "Booting $ISO ..."
# shellcheck disable=SC2086
"$QEMU_BIN" -name gg-verify -smp 4 -m 4096 -cdrom "$ISO" -boot d \
  -vga std -device qemu-xhci -device usb-tablet -device usb-kbd \
  -netdev "user,id=n1,hostfwd=tcp:127.0.0.1:$ADB_PORT-$GUEST_IP:5555" -device e1000,netdev=n1 \
  -display none -monitor "unix:$MON,server,nowait" -no-reboot -daemonize \
  -pidfile "$QPID" ${QEMU_BIOS_ARGS:-} "${ACCEL[@]}" \
  -D "$QEMU_LOG" >/dev/null 2>&1 || { echo "QEMU failed to start"; tail -5 "$QEMU_LOG" 2>/dev/null; exit 2; }
say "QEMU pid $(cat "$QPID")"

# ---------------------------------------------------------------------------
# Wait for ADB and Android boot
# ---------------------------------------------------------------------------
"$ADB_BIN" disconnect "$SERIAL" >/dev/null 2>&1 || true
"$ADB_BIN" start-server >/dev/null 2>&1 || true
DEADLINE=$((SECONDS + TIMEOUT))
ONLINE=0
while [ $SECONDS -lt $DEADLINE ]; do
  kill -0 "$(cat "$QPID" 2>/dev/null)" 2>/dev/null || { bad "QEMU exited before the guest came online"; break; }
  state="$("$ADB_BIN" devices 2>/dev/null | awk -v s="$SERIAL" '$1==s {print $2}')"
  if [ "$state" != "device" ]; then
    "$ADB_BIN" connect "$SERIAL" >/dev/null 2>&1 || true
    state="$("$ADB_BIN" devices 2>/dev/null | awk -v s="$SERIAL" '$1==s {print $2}')"
  fi
  if [ "$state" = "device" ]; then ONLINE=1; break; fi
  sleep 4
done

if [ "$ONLINE" = 1 ]; then
  ok "ADB connected to the VM over TCP ($SERIAL) after $((TIMEOUT - (DEADLINE - SECONDS)))s"
else
  bad "ADB did not come online within ${TIMEOUT}s"
  screendump "$OUT_ABS/last-screen.png" || true
fi

BOOTED=0
while [ "$ONLINE" = 1 ] && [ $SECONDS -lt $DEADLINE ]; do
  bc="$(adb_shell getprop sys.boot_completed)"
  if [ "$bc" = "1" ]; then BOOTED=1; break; fi
  sleep 3
done
if [ "$BOOTED" = 1 ]; then ok "Android boot completed"; else bad "Android boot did not complete within ${TIMEOUT}s"; screendump "$OUT_ABS/last-screen.png" || true; fi

if [ "$BOOTED" = 1 ]; then
  adb_shell "getprop" > "$OUT_ABS/props.txt" 2>/dev/null || true
  adb_shell "wm size; wm density; ip addr show eth0; cat /proc/fb" > "$OUT_ABS/display.txt" 2>/dev/null || true

  # Wait for Golden Gate Desktop to become the resumed activity (HOME).
  RESOLVED=0
  for _ in $(seq 1 30); do
    adb_shell "dumpsys activity activities" > "$OUT_ABS/activity.txt" 2>/dev/null || true
    if grep -qE "ResumedActivity.*$APP/\.MainActivity|mResumedActivity.*$APP/\.MainActivity" "$OUT_ABS/activity.txt"; then RESOLVED=1; break; fi
    sleep 3
  done
  if [ "$RESOLVED" = 1 ]; then ok "Golden Gate Desktop is the resumed (foreground) activity"; else bad "Golden Gate Desktop is not the resumed activity"; fi

  HOME_APP="$(adb_shell "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1")"
  echo "HOME resolves to: $HOME_APP" >> "$OUT_ABS/summary.txt"
  case "$HOME_APP" in
    *"$APP/"*) ok "Golden Gate Desktop is the default HOME app ($HOME_APP)";;
    *) bad "Default HOME app is not Golden Gate Desktop: $HOME_APP";;
  esac

  PID="$(adb_shell pidof $APP)"
  if [ -n "$PID" ]; then ok "App process is alive (pid $PID)"; else bad "App process is not running"; fi

  # Setup Assistant: screenshot it, then skip to reach the desktop. Its welcome step
  # animates the greeting non-stop, so uiautomator can fail with "could not get idle
  # state" and return nothing; in that case tap the fixed 'Skip for now' position.
  sleep 4
  ui_dump "$OUT_ABS/ui-welcome.xml" || true
  screenshot "01-setup-assistant.png" || true
  read -r SW SH <<< "$(adb_shell wm size | head -1 | sed 's/[^0-9]/ /g' | awk '{print $1, $2}')"
  SW="${SW:-1024}"; SH="${SH:-768}"
  if grep -q "Skip for now" "$OUT_ABS/ui-welcome.xml" 2>/dev/null; then
    if tap_label "$OUT_ABS/ui-welcome.xml" "Skip for now"; then
      say "Tapped 'Skip for now' on the Setup Assistant"
    else
      # The link is drawn at the bottom centre of the setup card; tap its position.
      adb_shell "input tap $((SW / 2)) $((SH * 733 / 768))" >/dev/null 2>&1 || true
      say "Tapped 'Skip for now' at the bottom centre of the setup card"
    fi
  elif ! grep -q "<hierarchy" "$OUT_ABS/ui-welcome.xml" 2>/dev/null; then
    # No accessibility dump for the animated welcome screen: use the fixed position.
    adb_shell "input tap $((SW / 2)) $((SH * 733 / 768))" >/dev/null 2>&1 || true
    say "Tapped 'Skip for now' at the bottom centre of the setup card (no UI dump)"
  fi
  sleep 6
  ui_dump "$OUT_ABS/ui-desktop.xml" || true
  screenshot "02-desktop.png" || true
  if grep -q "Skip for now" "$OUT_ABS/ui-desktop.xml" 2>/dev/null; then
    bad "Setup Assistant was not dismissed"
  elif ! grep -q "<hierarchy" "$OUT_ABS/ui-desktop.xml" 2>/dev/null; then
    bad "Could not read the desktop UI tree"
  else
    ok "Desktop reached after the Setup Assistant"
  fi
  if grep -qE 'content-desc="(Finder|Safari|Notes|Terminal)"|text="(Finder|Safari|Notes|Terminal)"' "$OUT_ABS/ui-desktop.xml" 2>/dev/null; then
    ok "Desktop UI (menu bar / Dock) is present in the accessibility tree"
  else
    bad "Desktop UI not found in the accessibility tree"
  fi

  # Interaction check: open Safari from the Dock.
  adb_shell "input keyevent KEYCODE_HOME" >/dev/null 2>&1 || true
  sleep 2
  ui_dump "$OUT_ABS/ui-desktop.xml" || true
  cp "$OUT_ABS/ui-desktop.xml" "$OUT_ABS/ui-before.xml" 2>/dev/null || true
  TAP_OK=0
  if tap_label "$OUT_ABS/ui-desktop.xml" "Safari" dock; then
    TAP_OK=1
    say "Tapped Safari in the Dock"
    sleep 6
    ui_dump "$OUT_ABS/ui-after.xml" || true
    screenshot "03-safari-open.png" || true
    if [ -s "$OUT_ABS/ui-after.xml" ] && ! cmp -s "$OUT_ABS/ui-before.xml" "$OUT_ABS/ui-after.xml" \
       && grep -q "Search or enter website name" "$OUT_ABS/ui-after.xml"; then
      ok "Desktop responded to touch input (Safari window opened from the Dock)"
    else
      bad "Desktop did not react to tapping Safari in the Dock"
    fi
  fi
  if [ "$TAP_OK" = 0 ]; then
    bad "Could not find Safari in the accessibility tree (ui-before.xml)"
  fi

  PID2="$(adb_shell pidof $APP)"
  if [ -n "$PID2" ]; then ok "App still alive after interaction (pid $PID2)"; else bad "App died after interaction"; fi
  adb_shell "logcat -d -b crash" > "$OUT_ABS/crash.txt" 2>/dev/null || true
  if grep -q "Process: $APP" "$OUT_ABS/crash.txt" 2>/dev/null; then bad "Crash buffer has a FATAL EXCEPTION from $APP"; else ok "No crash from $APP in the crash log"; fi
  adb_shell "logcat -d" > "$OUT_ABS/logcat.txt" 2>/dev/null || true
  adb_shell "dumpsys activity activities" > "$OUT_ABS/activity.txt" 2>/dev/null || true
fi

echo "---- summary ($OUT_ABS/summary.txt) ----"
cat "$OUT_ABS/summary.txt"
if [ "$FAILED" = 0 ] && [ "$BOOTED" = 1 ] && [ "$ONLINE" = 1 ]; then exit 0; else exit 1; fi
