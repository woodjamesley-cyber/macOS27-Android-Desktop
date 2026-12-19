# Golden Gate VM — run any x86/x86_64 operating system on Android

`GoldenGateVM.apk` is an Android app that contains a complete PC virtual machine. It bundles the
QEMU emulator for 64-bit ARM (ARM64) and x86_64 devices and runs it inside the app's private
folder, so it works on a normal, non-rooted Android device, including Android 16.

You can boot:

* **Windows** (Windows 7, 8, 10, 11 — see the notes below), **Linux** (Ubuntu, Debian, Fedora,
  Alpine, Tiny Core, …), **BSD**, **DOS**, **Android-x86**, and other x86/x86_64 systems;
* the project's own **`GoldenGateDesktop-x86_64.iso`** — Golden Gate Desktop running inside a
  virtual machine inside your Android device.

The app is original code (MIT). The emulator engine is QEMU 11 (GPL-2.0), built from the Termux
x86_64 and aarch64 packages and bundled as `assets/qemu-runtime-x86_64.zip` and
`assets/qemu-runtime-arm64.zip` (about 27 MB each compressed). On first start the app unpacks
only the engine that matches the device CPU (about 80 MB). The engine binaries and libraries
are 16 KB page aligned, so they also run on Android 16 devices with 16 KB memory pages.

## Requirements

* Android 8.0 (API 26) or newer, on a 64-bit ARM (`arm64-v8a`) or `x86_64` device. 32-bit
  devices are not supported. The app targets Android 9 (API 28) on purpose: Android 10–16 only
  lets apps that target API 28 or lower execute binaries from their private folder, which is
  how QEMU is started without root.
* Free storage: about 80 MB for the engine, plus the size of your OS files and disks.
* RAM: 1 GB or more free for the guest (2 GB recommended for desktop systems). The app requests a
  large heap and runs QEMU as a separate process.
* An **x86 or x86_64** OS file: an ISO, a raw disk image (`.img`), or a qcow2/vmdk/vdi/vhdx disk.
  ARM images (Raspberry Pi, Apple Silicon, ARM Windows) are **not** supported — the virtual PC is
  an x86 PC.

## Install

Download `GoldenGateVM.apk` from the [latest release](https://github.com/woodjamesley-cyber/macOS27-Android-Desktop/releases/latest)
and open it (allow "Install unknown apps" when asked), or run `adb install GoldenGateVM.apk`.

## Quick start

1. Open **Golden Gate VM**. On first start it unpacks the QEMU engine (a few seconds).
2. Tap **+ New virtual machine**.
3. **OS file**: tap **Browse files** to pick an ISO/image from the device, or **Copy from device…**
   to copy a file from Android's file picker into the app's private folder (useful for large
   files or SD cards).
4. **Hard disk**: choose *No disk (live)* to run from the CD only, *New disk (qcow2)* to create a
   grow-on-demand virtual disk (needed to install Windows/Linux), or *Use existing image* to
   attach an existing disk.
5. **Hardware**: memory (256–4096 MB), CPUs (1–8), machine type (`q35` for modern systems, `pc`
   i440fx for old systems like Windows XP/98/DOS), firmware (**BIOS** SeaBIOS or **UEFI** EDK2),
   network (user-mode NAT with an Intel e1000 card) and boot order.
6. Tap **Save & Start ▶**.

New machines get default hardware from the device: **2048 MB RAM and 4 CPUs** on an 8 GB phone
with 8 cores, **1536 MB and 3 CPUs** on a 6 GB / 6-core device, and **1024 MB and 2 CPUs** on
smaller devices. You can change both in the editor.

To run Golden Gate Desktop itself: copy `GoldenGateDesktop-x86_64.iso` to the device, create a
machine with **1536–2048 MB** RAM, **4** CPUs (if the device has enough cores) and BIOS, then
start it. The first boot in software emulation is slow: it can take several minutes (often
5–15 minutes on a phone), and the screen can stay black for a while. Keep the app open; a
message on the VM screen shows while the guest has not drawn a picture yet. The ISO's first boot
skips time-consuming app verification and compilation for its trusted system apps
(`pm.dexopt.first-boot=assume-verified`; later installs use verify-only), disables background
dexopt (`pm.dexopt.disable_bg_dexopt=true`), skips the boot animation and has the Google
apps/services removed, so Android does not spend many minutes in `dex2oat` or trip its watchdog.

Manual test: under QEMU TCG (4 vCPUs, 2048 MB RAM, QEMU 8.2 on a Linux x86_64 host) the
current ISO reached the Setup Assistant in about 2.6–2.8 minutes and the desktop in about
2.8–3.0 minutes, and stayed up without watchdog restarts. Removing the unused stock Android
phone, contacts, calendar, camera, gallery, clock, printing and test apps saved about
25–30 seconds in this test. The remaining first-frame time is drawing by software GL under
TCG; a smaller screen and precompiled app code did not shorten it. This was not a physical
phone.

## Using the virtual machine

The VM screen has three parts:

* **Top bar** — back button, VM name, status (green dot + resolution when the display is
  connected, or the error text if QEMU stopped), and a running timer.
* **Display** — the guest screen, scaled to fit. Touch and mouse input are sent to the guest.
* **Bottom bar** — `⌨ Keyboard`, `Keys`, `Touch`/`Trackpad`, `⟳ Restart`, `■ Stop`.

**Touch mode** (default): tap = left click, drag = left-button drag, two-finger tap = right
click, two-finger drag = scroll wheel.

**Trackpad mode**: dragging moves a relative pointer, tap = left click, two-finger tap = right
click, two-finger drag = scroll wheel.

**Keyboard**: tap `⌨ Keyboard` to open the Android soft keyboard; typed characters are sent to
the guest as key presses. Hardware keyboards work too (letters, arrows, Tab, Esc, F-keys,
Ctrl/Alt/Shift/Win). Tap `Keys` for an on-screen row of special keys: Esc, Tab, Ctrl, Alt, Win,
arrows, Home/End, PgUp/PgDn, Del, Enter and F1–F12. Ctrl/Alt are sticky for the next key.

**Restart** stops and starts the VM again. **Stop** (or the back button) ends QEMU; virtual disks
stay saved in the app folder.

## Automation (adb / other apps)

`MainActivity` accepts intent extras, so you can create and start a VM from `adb` or another app:

```bash
adb shell am start -n io.github.goldengate.vm/io.github.goldengate.vm.MainActivity \
  --es iso_path /sdcard/Download/GoldenGateDesktop-x86_64.iso \
  --es vm_name "Golden Gate Desktop" \
  --ei ram_mb 2048 --ei cpus 4 --ez auto_start true
```

| Extra | Type | Meaning |
|---|---|---|
| `iso_path` | string | OS file: ISO or bootable image (optional if a disk has an OS) |
| `vm_name` | string | Display name; also builds the VM id (`auto-<slug>`) |
| `vm_id` | string | Reuse an existing VM id (updates its settings) |
| `ram_mb` | int | Memory in MB (128–8192; default from device RAM: 1024–2048) |
| `cpus` | int | CPU cores (1–8; default from device cores: 2–4) |
| `machine` | string | `q35` (default) or `pc` |
| `firmware` | string | `bios` (default) or `uefi` |
| `network` | bool | `true` (default) = user-mode NAT + e1000, `false` = no network |
| `boot` | string | `auto` (default), `cd`, `disk` |
| `disk_gb` | int | Create a qcow2 disk of this size (GB) if it does not exist; `0` = no disk |
| `extra_args` | string | Extra QEMU arguments, split like a shell command line |
| `auto_start` | bool | `true` (default) starts the VM; `false` opens the editor |

The activity is `singleTop`: a new intent sent to the running app switches to that VM/editor.

## How it works

* **Engine** — `scripts/fetch-qemu-runtime.py` downloads the Termux packages
  `qemu-system-x86-64-headless` and `qemu-utils` for x86_64 and aarch64, resolves their library
  dependencies, patches the ELF RPATHs with `patchelf` so the binaries are relocatable, checks
  the ELF machine type and 16 KB page alignment, and writes
  `vmapp/src/main/assets/qemu-runtime-x86_64.zip` and
  `vmapp/src/main/assets/qemu-runtime-arm64.zip`. On first start the app picks the engine for
  the device CPU (`arm64-v8a` or `x86_64`), unpacks it to `files/qemu-arm64/` or
  `files/qemu-x86_64/`, and executes `bin/qemu-system-x86_64` directly (no root, no proot).
  Before starting QEMU the app checks that the unpacked binary really matches the device CPU.
* **QEMU command line** — `-machine q35|pc -m RAM -smp N -accel tcg,thread=multi -cpu max
  -vga std -display vnc=127.0.0.1:<port> -device usb-ehci -device usb-tablet -device usb-kbd
  -rtc base=localtime -boot order=… [-cdrom ISO] [-drive file=DISK,format=…,if=ide,index=0]
  [-netdev user,id=n1 -device e1000,netdev=n1] [-drive if=pflash … for UEFI] -serial file:…
  -D qemu.log <extra_args>`.
* **Display** — QEMU's built-in VNC server listens on `127.0.0.1` only. The app implements an
  RFB 3.8 client (no auth, Raw encoding, 32-bit RGB) and draws the framebuffer directly in a
  Compose `Canvas`; touches and keys are sent back over RFB (`PointerEvent`, `KeyEvent`).
* **Storage** — each VM lives in `files/vms/<id>/` (`config.json`, `disk.qcow2`, `efivars.fd`,
  `console.log`, `qemu.log`, `qemu-stderr.log`). Files copied with "Copy from device…" go to
  `files/images/`.

## Limitations (honest list)

* **Software emulation only.** Android apps cannot use KVM, so QEMU runs in TCG mode (pure CPU
  translation). It is usable for light desktop systems and installation, but it is much slower
  than a real PC: a desktop OS can take 5–15 minutes to start on a phone and its UI is laggy.
  Up to 4 vCPUs and 1536–2048 MB RAM help (more vCPUs do not help much on TCG, and more RAM
  needs a device with enough free memory). The screen can stay black for several minutes while
  the guest boots; the app shows a note until the guest draws its display.
* **x86/x86_64 only.** ARM, ARM64, RISC-V and PowerPC OS files cannot run.
* **No GPU acceleration.** The guest sees a standard VGA card (`-vga std`); animations are drawn
  on the CPU. 3D acceleration is not available.
* **Windows 11** needs a CPU with TPM 2.0 and Secure Boot by default. This virtual machine has
  neither. Use a Windows 11 ISO with the usual bypass (for example add
  `-machine q35` plus a `autounattend.xml`, or use a tool such as Rufus to create a bypass ISO),
  or run Windows 10 / Linux instead. Windows 7/8/10 need 32 GB or more disk space and 2 GB RAM.
* **UEFI** uses EDK2 (`edk2-x86_64-code.fd` + a per-VM `efivars.fd`). Secure Boot is not
  enabled. BIOS (SeaBIOS) is the default and works for most systems.
* **No audio, USB passthrough, shared folders, clipboard sharing or snapshots.** Input is a USB
  tablet + USB keyboard; storage is IDE + CD-ROM; network is user-mode NAT (the guest can reach
  the internet, but the device cannot connect to the guest).
* **Android 10–16 and exec restrictions.** The app targets API 28 so that executing QEMU from
  its private folder stays allowed on Android 10–16. Some device vendors with stricter SELinux
  policies may still block it; if QEMU cannot start, the app shows QEMU's error text plus a hint
  when the CPU type or page size is the problem. On a 32-bit device the app shows a clear
  message instead of starting a VM. VMs saved by app version 26 or older with the old defaults
  (1024 MB, 2 CPUs) are upgraded to the device defaults automatically.
* **Tested configuration.** Verified on Android 9 (x86_64) inside the GoldenGateDesktop ISO VM:
  the app unpacked the engine, started QEMU, displayed the guest over VNC, and booted
  `GoldenGateDesktop-x86_64.iso` to the Android boot logo. A manual TCG test (QEMU 8.2,
  `-accel tcg,thread=multi`, 4 vCPUs, 2048 MB, Linux x86_64 host) booted the rebuilt ISO to the
  desktop Setup Assistant in about 2.6–2.8 minutes, showed the desktop in about 2.8–3.0
  minutes after tapping **Skip for now**, and stayed up with no watchdog restart. This was not
  a physical ARM phone.
  A CI smoke test on an Android 9 x86_64 emulator checks that the APK installs and QEMU starts.
  The ARM64 engine is built from
  the Termux aarch64 packages by the same script and checked for ELF type and 16 KB alignment
  at build time. As a smoke test, the unpacked ARM64 `qemu-system-x86_64` and `qemu-img` were
  started on Linux with `qemu-aarch64` user-mode emulation and Android 9 ARM64 system libraries:
  `--version` worked, and a VM with a VNC display started and accepted a connection. The ARM64
  engine was **not** run on a physical ARM phone or a full Android 16 ARM64 system in CI. Other OS files (Windows,
  Linux distributions, BSD, DOS) were **not** booted in this environment; they use the same QEMU
  command line and should work, but treat that as untested.
* **First start** unpacks about 80 MB, which takes a few seconds; the APK itself is about 60 MB
  because it contains engines for both ARM64 and x86_64 devices.

## License and source

* The app code in `vmapp/` is MIT (see `LICENSE`).
* The bundled engine is **QEMU** (GPL-2.0) from the Termux packages for x86_64 and aarch64
  (`qemu-system-x86-64-headless`, `qemu-utils` and their dependencies). QEMU source:
  <https://www.qemu.org/> and <https://github.com/termux/termux-packages>. The exact packages
  and the script that builds the runtime are in `scripts/fetch-qemu-runtime.py`; the runtime
  includes `share/qemu/edk2-licenses.txt` for the EDK2 firmware and the license files of the
  bundled libraries. Because the app distributes GPL-2.0 binaries, anyone redistributing the APK
  must comply with the GPL-2.0 (source availability, notices).
