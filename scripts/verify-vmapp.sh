#!/usr/bin/env bash
# Smoke test for GoldenGateVM.apk on a running Android emulator (x86_64).
#
# Installs the app, starts a VM with a small dummy OS file, and checks that the
# bundled QEMU engine starts inside the app and that the app does not crash.
# Usage: scripts/verify-vmapp.sh [APK] [OUTPUT_DIR]
set -euo pipefail

APK="${1:-dist/GoldenGateVM.apk}"
OUT="${2:-vmapp-output}"
PKG="io.github.goldengate.vm"
ACT="$PKG/$PKG.MainActivity"
mkdir -p "$OUT"

adb wait-for-device
for _ in $(seq 1 90); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
echo "boot_completed=$(adb shell getprop sys.boot_completed | tr -d '\r')"

adb install -r "$APK"
adb shell pm grant "$PKG" android.permission.READ_EXTERNAL_STORAGE || true

head -c 1048576 /dev/zero > /tmp/vmapp-smoke.iso
adb push /tmp/vmapp-smoke.iso /sdcard/Download/vmapp-smoke.iso

adb logcat -c
adb shell am start -W -n "$ACT" \
  --es iso_path /sdcard/Download/vmapp-smoke.iso \
  --es vm_name "CI Smoke" --ei ram_mb 512 --ei cpus 1 --ez auto_start true

ok=0
for _ in $(seq 1 45); do
  if adb shell ps -A 2>/dev/null | grep -q "qemu-system-x86_64"; then ok=1; break; fi
  sleep 2
done
sleep 6

adb exec-out screencap -p > "$OUT/vmapp-smoke.png" || true
adb shell ps -A > "$OUT/ps.txt" || true
adb logcat -d > "$OUT/logcat.txt" || true
adb shell dumpsys activity top > "$OUT/activity-top.txt" 2>/dev/null || true
adb shell am force-stop "$PKG" || true

if [ "$ok" != "1" ]; then
  echo "FAIL: qemu-system-x86_64 did not start inside the app"
  exit 1
fi
if grep -A8 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "$PKG"; then
  echo "FAIL: the app crashed"
  exit 1
fi
echo "OK: QEMU started inside GoldenGateVM on the emulator"
