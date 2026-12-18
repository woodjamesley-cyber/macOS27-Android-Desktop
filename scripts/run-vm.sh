#!/usr/bin/env bash
# Boot Golden Gate Desktop (the .iso) in a QEMU virtual machine.
#
# Usage: scripts/run-vm.sh [options]
#   --iso PATH        ISO file (default: out/GoldenGateDesktop-x86_64.iso)
#   --memory MB       guest RAM in MB (default: 4096)
#   --cpus N          virtual CPUs (default: 4)
#   --display MODE    gtk (default), sdl, vnc or none
#   --adb-port PORT   forward host TCP PORT to the VM's ADB port 5555 (default: 5555, 0 = off)
#   --tcg             do not use KVM/hardware acceleration (slower, works everywhere)
#   --disk PATH       attach a writable disk image for a persistent install
#
# The live session keeps its files in RAM. To keep apps and files between boots,
# boot the ISO, choose "Install to a virtual disk (persistent)" and install to a
# blank disk attached with --disk.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ISO="$ROOT_DIR/out/GoldenGateDesktop-x86_64.iso"
MEM=4096
CPUS=4
DISPLAY_MODE=""
ADB_PORT=5555
TCG=0
DISK=""
QEMU_BIN="${QEMU_BIN:-qemu-system-x86_64}"
EXTRA_ARGS="${QEMU_EXTRA_ARGS:-}"

while [ $# -gt 0 ]; do
  case "$1" in
    --iso) ISO="$2"; shift 2;;
    --memory) MEM="$2"; shift 2;;
    --cpus) CPUS="$2"; shift 2;;
    --display) DISPLAY_MODE="$2"; shift 2;;
    --adb-port) ADB_PORT="$2"; shift 2;;
    --disk) DISK="$2"; shift 2;;
    --tcg) TCG=1; shift;;
    -h|--help) sed -n '2,18p' "$0" | sed 's/^# \{0,1\}//'; exit 0;;
    *) echo "Unknown option: $1" >&2; exit 2;;
  esac
done

command -v "$QEMU_BIN" >/dev/null 2>&1 || { echo "qemu-system-x86_64 not found. Install QEMU first." >&2; exit 2; }
[ -f "$ISO" ] || { echo "ISO not found: $ISO" >&2; exit 2; }

if [ -z "$DISPLAY_MODE" ]; then
  if [ -n "${DISPLAY:-}" ] || [ -n "${WAYLAND_DISPLAY:-}" ]; then DISPLAY_MODE="gtk"; else DISPLAY_MODE="none"; fi
fi
if [ "$DISPLAY_MODE" = "none" ]; then
  echo "No graphical display found (DISPLAY is empty). Use --display vnc and connect a VNC viewer to localhost:5900." >&2
fi

ARGS=(-name "Golden Gate Desktop" -smp "$CPUS" -m "$MEM" -cdrom "$ISO" -boot d
      -vga std -device qemu-xhci -device usb-tablet -device usb-kbd)
if [ "$TCG" = 0 ] && [ -r /dev/kvm ] && [ -w /dev/kvm ]; then
  ARGS+=(-enable-kvm -cpu host)
else
  ARGS+=(-accel tcg,thread=multi -cpu max)
fi
if [ "$ADB_PORT" != "0" ]; then
  ARGS+=(-netdev "user,id=n1,hostfwd=tcp:127.0.0.1:$ADB_PORT-10.0.2.15:5555" -device e1000,netdev=n1)
else
  ARGS+=(-nic none)
fi
if [ -n "$DISK" ]; then
  [ -f "$DISK" ] || { echo "Disk image not found: $DISK (create one with: qemu-img create -f qcow2 disk.qcow2 8G)" >&2; exit 2; }
  ARGS+=(-drive "file=$DISK,if=ide,format=qcow2")
fi
if [ "$DISPLAY_MODE" = "vnc" ]; then
  ARGS+=(-vnc :0)
else
  ARGS+=(-display "$DISPLAY_MODE")
fi
# shellcheck disable=SC2086
exec "$QEMU_BIN" "${ARGS[@]}" ${EXTRA_ARGS}
