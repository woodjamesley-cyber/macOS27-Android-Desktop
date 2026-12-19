# Golden Gate Desktop in a virtual machine (bootable ISO)

`GoldenGateDesktop-x86_64.iso` is a bootable 64-bit x86 ISO that starts a computer (or a virtual
machine) directly into Golden Gate Desktop. No Android installation, no Google account and no
setup wizard are needed.

The ISO is built from [Android-x86 9.0-r2](https://www.android-x86.org/) (Android 9, API 28) with
Golden Gate Desktop preinstalled as the only Home app. The stock Android launchers, the
Android-x86 analytics app, unused stock Android phone, contacts, calendar, camera, gallery,
clock, printing and test apps, and the Google apps/services (Play Store, Google Play
services, Gmail, etc.; only Chrome and the WebView engine stay) are removed, the boot menu
and splash screen are replaced, and ADB over TCP is enabled for debugging. The desktop's own
apps are inside GoldenGate Desktop, so removing the stock apps does not remove desktop
features.

* Download: `GoldenGateDesktop-x86_64.iso` from the [latest release](https://github.com/woodjamesley-cyber/macOS27-Android-Desktop/releases/latest) (about 922 MB)
* Checksum: compare with `SHA256SUMS.txt` on the release page (`sha256sum -c SHA256SUMS.txt`)

## What you need

| | Minimum | Recommended |
|---|---|---|
| CPU | x86-64 with virtualization (VT-x / AMD-V) | 4 virtual CPUs |
| Memory | 2 GB | 4 GB |
| Display | 1024 × 768 | 1280 × 800 or larger |
| Disk | none (live session runs from the ISO and RAM) | 8 GB virtual disk for a persistent install |

The ISO has both BIOS and UEFI boot records. It was built and boot-tested with QEMU (BIOS, KVM).

## Quick start with QEMU

Linux and macOS with QEMU installed:

```bash
scripts/run-vm.sh --iso GoldenGateDesktop-x86_64.iso
```

The script uses KVM when `/dev/kvm` is available and falls back to software emulation (TCG)
otherwise. Options: `--memory 4096`, `--cpus 4`, `--display gtk|sdl|vnc|none`, `--adb-port 5555`
(0 disables ADB forwarding), `--disk disk.qcow2`, `--tcg`.

Or start QEMU directly:

```bash
qemu-system-x86_64 -enable-kvm -cpu host -smp 4 -m 4096 \
  -cdrom GoldenGateDesktop-x86_64.iso -boot d \
  -vga std -device qemu-xhci -device usb-tablet -device usb-kbd \
  -netdev user,id=n1,hostfwd=tcp:127.0.0.1:5555-10.0.2.15:5555 -device e1000,netdev=n1
```

On Windows, use the same arguments with `qemu-system-x86_64.exe` (replace `-enable-kvm -cpu host`
with `-accel whpx -cpu max` for Windows Hypervisor Platform, or `-accel tcg -cpu max`).

## VirtualBox

1. **New**: Type **Linux**, Version **Other Linux (64-bit)**, 4096 MB RAM, 4 CPUs.
2. **Hard disk**: "Do Not Add a Virtual Hard Disk" for a live session, or create an 8 GB disk for
   a persistent install.
3. **Settings → Storage**: attach `GoldenGateDesktop-x86_64.iso` to the optical drive.
4. **Settings → Display**: Video memory 128 MB, Graphics Controller **VMSVGA**.
5. **Settings → Network**: Adapter 1 attached to **NAT** (or Bridged). For ADB, open
   **Advanced → Port Forwarding** and add: Host port `5555`, Guest port `5555` (leave Guest IP empty).
6. **Settings → System**: leave **Enable EFI** off (BIOS works) or turn it on for UEFI.
7. Start the VM and pick **Golden Gate Desktop** in the boot menu (it is selected automatically
   after 6 seconds).

## VMware Workstation / Player / Fusion

1. **New Virtual Machine → Installer disc image file (iso)**: choose `GoldenGateDesktop-x86_64.iso`.
2. Guest operating system: **Linux**, Version **Other Linux 4.x or later kernel 64-bit**.
3. Memory 4096 MB, 4 processors, 8 GB disk (or "Do not use a disk" is not offered; an unused disk
   is harmless for a live session).
4. **Customize Hardware → Display**: enable "Accelerate 3D graphics" if you want smoother drawing.
5. **Network**: NAT or Bridged.
6. Power on the VM.

## Hyper-V (Windows 10/11 Pro, Enterprise or Education)

1. **New → Virtual Machine**: Generation 2 (UEFI) or Generation 1 (BIOS).
2. Memory 4096 MB (disable Dynamic Memory or set minimum 2048 MB), 4 virtual processors.
3. **Connect a virtual hard disk later** (live session) or create an 8 GB disk.
4. **Installation Options**: boot from `GoldenGateDesktop-x86_64.iso`.
5. After creation: **Settings → Security**: uncheck **Enable Secure Boot** (the ISO's boot loader
   is not signed).
6. **Settings → Network Adapter**: connect to **Default Switch**.
7. Start the VM and connect to it.

## First boot

1. The boot menu shows **Golden Gate Desktop (Live)** (default, starts after 6 seconds),
   **Safe graphics mode (VESA)** and **Install to a virtual disk (persistent)**. The UEFI menu
   prefixes each entry with "Golden Gate Desktop - ".
2. A short splash screen appears, then Android boots. On KVM this takes about 30–60 seconds; on
   software emulation (TCG, for example in GoldenGateVM on a phone) it can take several minutes.
   First boot skips verification and compilation of its trusted built-in apps
   (`pm.dexopt.first-boot=assume-verified`), background dexopt is disabled
   (`pm.dexopt.disable_bg_dexopt=true`) and the boot animation is disabled, so Android does not
   spend a long time in `dex2oat` or drawing the boot animation. The screen can stay black for a
   while before the desktop appears. On QEMU TCG (4 vCPUs, 2048 MB RAM, QEMU 8.2 on a Linux
   x86_64 host) the current ISO reaches the Setup Assistant in about 2.6–2.8 minutes and the
   desktop in about 2.8–3.0 minutes; about 25–30 seconds of that was saved by removing the
   unused stock apps. A physical phone was not tested.
3. The **Setup Assistant** opens on the desktop. Choose **Continue** to set appearance, account
   and passcode, or **Skip for now** at the bottom of the card to go straight to the desktop.
4. Use the mouse and keyboard as on a tablet: click, drag, right-click, scroll, and keyboard
   shortcuts with Ctrl (or ⌘ on a Mac keyboard). The Dock is at the bottom; open apps from it or
   from the app launcher.

If the screen stays black or garbled, choose **Safe graphics mode (VESA)** in the boot menu (it
uses a basic VESA mode). In VirtualBox, also try changing the Graphics Controller between VMSVGA
and VBoxVGA.

## ADB and debugging

ADB over TCP is enabled on port 5555 with no RSA prompt (the image is a developer build).

* QEMU with `scripts/run-vm.sh`: `adb connect 127.0.0.1:5555`
* VirtualBox NAT with the port-forwarding rule above: `adb connect 127.0.0.1:5555`
* Bridged networking: `adb connect <VM IP address>:5555` (find it in the guest with
  `adb shell ip addr` after connecting, or in the VM's network settings)

## Persistent install (optional)

The live session keeps files and settings in RAM only; every boot starts fresh. To keep your
files, apps and settings:

1. Create a blank disk: `qemu-img create -f qcow2 disk.qcow2 8G` (or attach a new VDI/VMDK in
   VirtualBox/VMware/Hyper-V).
2. Boot the ISO with the disk attached (`scripts/run-vm.sh --disk disk.qcow2`).
3. In the boot menu choose **Install to a virtual disk (persistent)** and follow the Android-x86
   installer: select the disk, create a partition, format it as ext4, install.
4. Reboot from the disk (remove or disconnect the ISO).

The installer is Android-x86's own installer and is not exercised by CI; the live session is the
tested path.

## What works and what is different in a VM

* The full desktop runs: Setup Assistant, menu bar, Dock, Finder, Safari (WebView), Terminal,
  Calculator, Calendar, Clock, Notes, Photos, Files, Music, System Settings, Spotlight, Mission
  Control, Control Center, Notification Center, lock screen.
* **Rendering**: Android 9 (API 28) is below the Android 12/13 thresholds for live blur and the
  AGSL refraction shader, so the desktop uses the pre-blurred "Efficient" glass style. With QEMU's
  standard VGA adapter there is no GPU acceleration; animations are drawn on the CPU. Enable 3D
  acceleration in VirtualBox/VMware for smoother results.
* **Network**: the VM gets a wired Ethernet connection through the emulated network card (DHCP).
  There is no real Wi-Fi adapter; the Wi-Fi buttons in Control Center open Android's network panel.
* **No Google account or Play Store**: the Google apps and services (Play Store, Google Play
  services, Google account apps, Gmail, etc.) are removed so they do not post notifications or
  run background services over the desktop. Only Chrome, the WebView engine and two small
  required Google support libraries stay in the image; none is needed by the desktop. Safari
  uses the built-in Android System WebView.
* **No boot animation**: the ISO skips Android's boot animation to save CPU when graphics are
  emulated. The screen can stay black for a while between the splash and the desktop.
* **Slow under software emulation**: first boot skips verification/compilation of the system apps,
  background dexopt is disabled and later app installs use verify-only, so `dex2oat` does not
  stall boot. Without KVM (for example in GoldenGateVM on a phone) boot still takes several
  minutes and the UI is slow; most of the remaining time is the app's first frame drawn by
  software GL under TCG, which does not fit on a smaller screen or with precompiled app code.
* **Display size**: the guest uses the resolution provided by the VM's video adapter (1024 × 768
  with QEMU's `-vga std`). Change the VM's video mode or use the VESA boot entries for other sizes.
* **Sound**: QEMU needs an audio device (for example `-audiodev pa,id=snd0 -device intel-hda
  -device hda-duplex,audiodev=snd0`) to play the desktop's synthesized sounds.
* **ADB is open** on port 5555 without authentication. Use the ISO in a trusted network only.

## How the ISO is built and tested

* `scripts/build-iso.sh` downloads Android-x86 9.0-r2 (checksum verified), unpacks `system.sfs`,
  removes the stock Home apps, the analytics app, unused stock phone/contacts/calendar/camera/
  gallery/clock/printing/test apps and the Google apps/services, installs the release APK as
  `/system/priv-app/GoldenGateDesktop/GoldenGateDesktop.apk`, patches `build.prop` and
  `init.sh` (network drivers, ADB over TCP, immersive mode), replaces the boot menus and splash,
  and repacks the ISO with `xorriso` while keeping the BIOS and UEFI boot records.
* `scripts/verify-vm.sh` boots the ISO headless in QEMU, connects with ADB, and checks that
  Android boots, Golden Gate Desktop is the Home app and the resumed activity, the Setup
  Assistant can be skipped, the desktop UI is present, tapping Safari in the Dock opens it, the
  app stays alive and the crash log has no crash from the app. It saves screenshots
  (`01-setup-assistant.png`, `02-desktop.png`, `03-safari-open.png`).
* CI job **iso** runs both scripts on every push to `main` and uploads the screenshots
  (`iso-vm-screenshots`) and the ISO (`GoldenGateDesktop-iso`); the release job attaches the ISO
  and its SHA-256 to the GitHub Release.

Automatically tested: QEMU with KVM, BIOS boot, 1024 × 768, e1000 user-mode network.
Not tested automatically: UEFI boot (the UEFI boot record is present in the ISO), VirtualBox,
VMware, Hyper-V, software emulation (TCG), persistent install to a virtual disk.
