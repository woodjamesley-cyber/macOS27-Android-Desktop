#!/usr/bin/env bash
# Build a bootable Golden Gate Desktop ISO (x86_64) from the Android-x86 9.0-r2
# live ISO. Works as a normal user: it only uses user-space tools (xorriso,
# squashfs-tools, e2fsprogs' debugfs) and never mounts anything or needs root.
#
# Usage: scripts/build-iso.sh [APK] [OUT_ISO]
#   APK       Golden Gate Desktop release APK (default: out/GoldenGateDesktop.apk)
#   OUT_ISO   Output ISO (default: out/GoldenGateDesktop-x86_64.iso)
# Environment:
#   BASE_ISO   path to a pre-downloaded android-x86_64-9.0-r2.iso (optional)
#   WORK_DIR   scratch directory (default: build/iso)
#   ISO_CACHE  where the base ISO is cached (default: build/iso-cache)
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APK="$(realpath "${1:-$ROOT_DIR/out/GoldenGateDesktop.apk}")"
OUT="$(realpath -m "${2:-$ROOT_DIR/out/GoldenGateDesktop-x86_64.iso}")"
WORK="$(realpath -m "${WORK_DIR:-$ROOT_DIR/build/iso}")"
CACHE="$(realpath -m "${ISO_CACHE:-$ROOT_DIR/build/iso-cache}")"

ISO_NAME="android-x86_64-9.0-r2.iso"
ISO_URL="https://downloads.sourceforge.net/project/android-x86/Release%209.0/$ISO_NAME"
ISO_SHA1="1cc85b5ed7c830ff71aecf8405c7281a9c995aa0"

APP_ID="io.github.goldengate.desktop"
# Stock apps removed from Android-x86 9.0-r2:
#  - Launcher3QuickStep and Taskbar are HOME apps; removing both makes Golden Gate
#    Desktop the only HOME app, so the VM boots straight into it.
#  - AnalyticsService (org.android_x86.analytics) is Android-x86's usage reporter; it
#    crashes on every boot in this build and only adds a crash dialog / log noise.
#  - Phonesky (Google Play Store) and Velvet (Google app) start in the background and
#    post heads-up notifications ("Update Google Play services", Play Protect) over the
#    desktop, which also makes Android reveal its status and navigation bars.
#  - The remaining Google services/apps are removed too: without Play Store they cannot
#    sign in, but GmsCore and GoogleServicesFramework still start persistent background
#    processes, slow down boot and raise "not responding" dialogs under slow emulation.
STOCK_REMOVE_APKS=(
  "/priv-app/Launcher3QuickStep/Launcher3QuickStep.apk"
  "/priv-app/Taskbar/Taskbar.apk"
  "/priv-app/AnalyticsService/AnalyticsService.apk"
  "/priv-app/Phonesky/Phonesky.apk"
  "/priv-app/Velvet/Velvet.apk"
  "/priv-app/SetupWizard/SetupWizard.apk"
  "/priv-app/GmsCore/GmsCore.apk"
  "/priv-app/GoogleServicesFramework/GoogleServicesFramework.apk"
  "/priv-app/GoogleLoginService/GoogleLoginService.apk"
  "/priv-app/GooglePartnerSetup/GooglePartnerSetup.apk"
  "/priv-app/GoogleOneTimeInitializer/GoogleOneTimeInitializer.apk"
  "/priv-app/GoogleFeedback/GoogleFeedback.apk"
  "/priv-app/GoogleBackupTransport/GoogleBackupTransport.apk"
  "/priv-app/GoogleRestore/GoogleRestore.apk"
  "/priv-app/FusedLocation/FusedLocation.apk"
  "/app/Gmail2/Gmail2.apk"
  "/app/GoogleCalendarSyncAdapter/GoogleCalendarSyncAdapter.apk"
  "/app/GoogleContactsSyncAdapter/GoogleContactsSyncAdapter.apk"
  "/app/GooglePrintRecommendationService/GooglePrintRecommendationService.apk"
  # Unused stock Android phone, contacts, calendar, camera, gallery, clock, printing,
  # legacy wallpaper/home and test apps. On software CPU emulation (QEMU TCG, used by
  # GoldenGateVM on phones) they started extra processes, HOME cycling and boot broadcasts
  # while GoldenGate Desktop was drawing its first frame. The desktop's own apps are part
  # of GoldenGateDesktop.apk, so these stock apps are not needed in the VM.
  "/priv-app/TSCalibration2/TSCalibration2.apk"
  "/priv-app/CalendarProvider/CalendarProvider.apk"
  "/priv-app/Contacts/Contacts.apk"
  "/priv-app/ContactsProvider/ContactsProvider.apk"
  "/priv-app/CallLogBackup/CallLogBackup.apk"
  "/priv-app/Dialer/Dialer.apk"
  "/priv-app/CellBroadcastReceiver/CellBroadcastReceiver.apk"
  "/app/DeskClock/DeskClock.apk"
  "/app/Gallery2/Gallery2.apk"
  "/app/Camera2/Camera2.apk"
  "/app/Calendar/Calendar.apk"
  "/app/Traceur/Traceur.apk"
  "/app/PrintSpooler/PrintSpooler.apk"
  "/app/BuiltInPrintService/BuiltInPrintService.apk"
  "/app/TermOnePlus/TermOnePlus.apk"
  "/app/RSSReader/RSSReader.apk"
  "/app/NotePad/NotePad.apk"
  "/app/EasterEgg/EasterEgg.apk"
  "/app/BasicDreams/BasicDreams.apk"
  "/app/WallpaperPicker/WallpaperPicker.apk"
  "/app/WallpaperBackup/WallpaperBackup.apk"
  "/app/LiveWallpapersPicker/LiveWallpapersPicker.apk"
  "/app/HTMLViewer/HTMLViewer.apk"
)
# GoogleExtShared and GoogleExtServices stay: the system image requires the
# android.ext.services shared library at boot (PackageManagerService fails without it).
# Chrome stays too: it is the system WebView provider that Safari uses.
PRIV_DIR="/priv-app/GoldenGateDesktop"
PRIV_APK="$PRIV_DIR/GoldenGateDesktop.apk"

log() { printf '\033[1;35m[iso]\033[0m %s\n' "$*"; }
die() { printf '\033[1;31m[iso] ERROR:\033[0m %s\n' "$*" >&2; exit 1; }

for tool in xorriso unsquashfs mksquashfs debugfs sha1sum sha256sum curl python3; do
  command -v "$tool" >/dev/null 2>&1 || die "missing required tool: $tool"
done
[ -f "$APK" ] || die "APK not found: $APK (pass the APK path as the first argument)"
mkdir -p "$(dirname "$OUT")" "$WORK" "$CACHE"

# ---------------------------------------------------------------------------
# 1. Base ISO (Android-x86 9.0-r2, 64-bit, with BIOS + UEFI boot)
# ---------------------------------------------------------------------------
if [ -z "${BASE_ISO:-}" ]; then
  BASE_ISO="$CACHE/$ISO_NAME"
  if [ ! -f "$BASE_ISO" ] || ! echo "$ISO_SHA1  $BASE_ISO" | sha1sum -c - >/dev/null 2>&1; then
    log "Downloading base ISO ($ISO_NAME, ~966 MB)..."
    curl -fL --retry 3 --retry-delay 5 -o "$BASE_ISO.part" "$ISO_URL"
    mv "$BASE_ISO.part" "$BASE_ISO"
  fi
fi
[ -f "$BASE_ISO" ] || die "base ISO not found: $BASE_ISO"
log "Checking base ISO checksum..."
echo "$ISO_SHA1  $BASE_ISO" | sha1sum -c - >/dev/null || die "base ISO SHA-1 mismatch: $BASE_ISO"
log "Base ISO: $BASE_ISO"

# ---------------------------------------------------------------------------
# 2. Extract the ISO and the system image (squashfs -> ext4)
# ---------------------------------------------------------------------------
log "Extracting ISO tree..."
rm -rf "$WORK/extracted" "$WORK/sfs" "$WORK/build.prop"
mkdir -p "$WORK/extracted" "$WORK/sfs"
xorriso -osirrox on -indev "$BASE_ISO" -extract / "$WORK/extracted" >/dev/null 2>&1
chmod -R u+w "$WORK/extracted"

log "Unpacking system.sfs (this takes a moment)..."
unsquashfs -d "$WORK/sfs/root" "$WORK/extracted/system.sfs" >/dev/null
IMG="$WORK/sfs/root/system.img"
[ -f "$IMG" ] || die "system.img not found in system.sfs"

# ---------------------------------------------------------------------------
# 3. Customise the Android system image
#    - remove the stock HOME apps so Golden Gate Desktop is the only one
#    - install Golden Gate Desktop as a preinstalled system app
#    - disable the setup wizard, enable ADB over TCP 5555 (for VM automation/debugging)
# ---------------------------------------------------------------------------
log "Removing stock HOME apps, AnalyticsService and the Google apps/services..."
for stock in "${STOCK_REMOVE_APKS[@]}"; do
  debugfs -w -R "rm $stock" "$IMG" >/dev/null 2>&1 || die "could not remove $stock"
done

log "Installing Golden Gate Desktop into /system$PRIV_DIR ..."
debugfs -w -R "mkdir $PRIV_DIR" "$IMG" >/dev/null 2>&1 || die "could not create $PRIV_DIR"
debugfs -w -R "write $APK $PRIV_APK" "$IMG" >/dev/null 2>&1 || die "could not write $PRIV_APK"
debugfs -w -R "set_inode_field $PRIV_APK mode 0100644" "$IMG" >/dev/null 2>&1
debugfs -w -R "set_inode_field $PRIV_APK gid 0" "$IMG" >/dev/null 2>&1
debugfs -w -R "set_inode_field $PRIV_APK uid 0" "$IMG" >/dev/null 2>&1

log "Patching /system/build.prop ..."
debugfs -R "dump /build.prop $WORK/build.prop" "$IMG" >/dev/null 2>&1 || die "could not read /build.prop"
python3 - "$WORK/build.prop" <<'PY'
import sys
p = sys.argv[1]
lines = open(p, encoding="utf-8").read().splitlines()
out, seen_sw = [], False
for line in lines:
    if line.startswith("ro.setupwizard.mode="):
        out.append("ro.setupwizard.mode=DISABLED"); seen_sw = True
    elif line.startswith("service.adb.tcp.port=") or line.startswith("persist.adb.tcp.port="):
        continue
    else:
        out.append(line)
if not seen_sw:
    out.append("ro.setupwizard.mode=DISABLED")
out.append("service.adb.tcp.port=5555")
out.append("persist.adb.tcp.port=5555")
# The live VM image is a developer desktop: no RSA prompt for ADB over TCP.
out.append("ro.adb.secure=0")
# /data is a fresh RAM disk on every live boot, so Android would normally run
# dex2oat (AOT compilation) for every system app on every boot. Under QEMU's
# software CPU emulation (TCG, used by GoldenGateVM on phones) that takes many
# minutes and can look like a hang. The trusted system apps skip verification and
# compilation on first boot; user app installs and background optimization use
# verify-only. ART's JIT still compiles hot code at runtime.
out.append("pm.dexopt.first-boot=assume-verified")
out.append("pm.dexopt.install=verify")
out.append("pm.dexopt.bg-dexopt=verify")
out.append("pm.dexopt.ab-ota=verify")
# Do not start the background dexopt job right after boot: under software
# emulation it competes with the desktop startup and can trip the system_server
# watchdog (which restarts Android's framework).
out.append("pm.dexopt.disable_bg_dexopt=true")
# Skip the software-rendered boot animation: it uses a lot of CPU under TCG and
# hides early boot progress from the host. The desktop appears when the UI is ready.
out.append("debug.sf.nobootanimation=1")
open(p, "w", encoding="utf-8").write("\n".join(out) + "\n")
PY
debugfs -w -R "rm /build.prop" "$IMG" >/dev/null 2>&1
debugfs -w -R "write $WORK/build.prop /build.prop" "$IMG" >/dev/null 2>&1
debugfs -w -R "set_inode_field /build.prop mode 0100644" "$IMG" >/dev/null 2>&1
debugfs -w -R "set_inode_field /build.prop uid 0" "$IMG" >/dev/null 2>&1
debugfs -w -R "set_inode_field /build.prop gid 0" "$IMG" >/dev/null 2>&1

log "Enabling ADB over TCP in /system/etc/init.sh ..."
debugfs -R "dump /etc/init.sh $WORK/init.sh" "$IMG" >/dev/null 2>&1 || die "could not read /etc/init.sh"
python3 - "$WORK/init.sh" <<'PY'
import sys
p = sys.argv[1]
s = open(p, encoding="utf-8").read()
a = "function do_init()\n{\n\tinit_misc"
b = "function do_bootcomplete()\n{\n"
assert a in s and b in s, "unexpected /etc/init.sh layout"
# Load the common virtual-machine network cards (QEMU e1000/virtio-net,
# VirtualBox e1000, VMware e1000e/vmxnet3), set the ADB TCP port before adbd
# starts, and ask init to restart adbd once boot completes (ctl.restart is
# queued and handled by init after init.sh exits) so adbd always listens on
# TCP 5555 in the VM (used for automation and debugging).
# At boot completion, also hide the Android status and navigation bars for every
# app (immersive mode), so the desktop owns the whole screen on Android 9.
s = s.replace(a, "function do_init()\n{\n\tsetprop service.adb.tcp.port 5555\n\tfor m in e1000 e1000e vmxnet3 virtio_net; do modprobe $m; done\n\tinit_misc", 1)
s = s.replace(b, "function do_bootcomplete()\n{\n\tsetprop service.adb.tcp.port 5555\n\tsetprop ctl.restart adbd\n\tsettings put global policy_control immersive.full=*\n", 1)
open(p, "w", encoding="utf-8").write(s)
PY
debugfs -w -R "rm /etc/init.sh" "$IMG" >/dev/null 2>&1
debugfs -w -R "write $WORK/init.sh /etc/init.sh" "$IMG" >/dev/null 2>&1
debugfs -w -R "set_inode_field /etc/init.sh mode 0100755" "$IMG" >/dev/null 2>&1
debugfs -w -R "set_inode_field /etc/init.sh uid 0" "$IMG" >/dev/null 2>&1
debugfs -w -R "set_inode_field /etc/init.sh gid 0" "$IMG" >/dev/null 2>&1

log "Checking the modified ext4 image..."
if ! e2fsck -f -y "$IMG" >/dev/null 2>&1; then
  die "e2fsck reported unrecoverable errors in system.img"
fi
debugfs -R "stat $PRIV_APK" "$IMG" 2>/dev/null | grep -q "Mode:  0644" || die "installed APK has wrong permissions"

# ---------------------------------------------------------------------------
# 4. Repack system.sfs (same format as the original: squashfs, gzip, 128K blocks)
# ---------------------------------------------------------------------------
log "Repacking system.sfs ..."
rm -f "$WORK/extracted/system.sfs"
mksquashfs "$WORK/sfs/root" "$WORK/extracted/system.sfs" -comp gzip -b 131072 -noappend -no-progress -quiet >/dev/null

# ---------------------------------------------------------------------------
# 5. Replace boot menus and splash art
# ---------------------------------------------------------------------------
log "Installing boot menus and splash..."
cp "$ROOT_DIR/iso/boot-isolinux.cfg" "$WORK/extracted/isolinux/isolinux.cfg"
cp "$ROOT_DIR/iso/boot-grub.cfg"     "$WORK/extracted/boot/grub/grub.cfg"
cp "$ROOT_DIR/iso/boot-android.cfg"  "$WORK/extracted/efi/boot/android.cfg"
cp "$ROOT_DIR/iso/splash.png"        "$WORK/extracted/isolinux/android-x86.png"
cp "$ROOT_DIR/iso/splash.png"        "$WORK/extracted/boot/grub/theme/android-x86.png"
printf 'Golden Gate Desktop\n' > "$WORK/extracted/.disk/info"

# ---------------------------------------------------------------------------
# 6. Build the final ISO. xorriso keeps the original El Torito BIOS + UEFI boot
#    setup ("replay") and only swaps the changed files.
# ---------------------------------------------------------------------------
log "Building ISO (this is the slow part)..."
rm -f "$OUT"
xorriso -indev "$BASE_ISO" -outdev "$OUT" \
  -volid "GOLDENGATE_DESKTOP" \
  -boot_image any replay \
  -map "$WORK/extracted/system.sfs"                  /system.sfs \
  -map "$WORK/extracted/isolinux/isolinux.cfg"       /isolinux/isolinux.cfg \
  -map "$WORK/extracted/isolinux/android-x86.png"    /isolinux/android-x86.png \
  -map "$WORK/extracted/boot/grub/grub.cfg"          /boot/grub/grub.cfg \
  -map "$WORK/extracted/efi/boot/android.cfg"        /efi/boot/android.cfg \
  -map "$WORK/extracted/boot/grub/theme/android-x86.png" /boot/grub/theme/android-x86.png \
  -map "$WORK/extracted/.disk/info"                  /.disk/info \
  -commit 2>&1 | grep -E "^xorriso : (FAILURE|WARNING)|written|Writing to" | tail -5 || true

[ -s "$OUT" ] || die "ISO was not created: $OUT"
log "Verifying boot records in the new ISO..."
xorriso -indev "$OUT" -report_el_torito plain 2>/dev/null | grep -q "BIOS" || die "BIOS boot record missing"
xorriso -indev "$OUT" -report_el_torito plain 2>/dev/null | grep -q "UEFI" || die "UEFI boot record missing"
xorriso -indev "$OUT" -ls /isolinux/isolinux.bin >/dev/null 2>&1 || die "isolinux.bin missing"

SIZE="$(stat -c %s "$OUT" 2>/dev/null || stat -f %z "$OUT")"
SHA="$(sha256sum "$OUT" | cut -d' ' -f1)"
echo "$SHA  $(basename "$OUT")" > "$OUT.sha256"
log "Done: $OUT"
log "Size: $SIZE bytes ($(( SIZE / 1024 / 1024 )) MB)"
log "SHA-256: $SHA"
log "Checksum file: $OUT.sha256"
if [ -n "${GITHUB_OUTPUT:-}" ]; then
  {
    echo "iso_path=$OUT"
    echo "iso_name=$(basename "$OUT")"
    echo "iso_sha256=$SHA"
    echo "iso_size=$SIZE"
  } >> "$GITHUB_OUTPUT"
fi
