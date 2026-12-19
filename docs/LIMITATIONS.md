# Known limitations (honest list)

Android sandboxes ordinary apps, so some macOS behaviours can only be approximated. Where the
platform blocks direct control, the app uses the closest legitimate alternative.

## Platform restrictions

| Feature | What happens | Why |
|---|---|---|
| Wi‑Fi toggle | Opens Android's Wi‑Fi / Internet panel; status is read live | Apps can't toggle Wi‑Fi on Android 10+ |
| Bluetooth toggle | Opens Bluetooth settings; on/off state shown when permission is granted | Apps can't toggle Bluetooth on Android 13+ |
| Brightness slider | Changes brightness of **this app's window** only | Changing system brightness needs `WRITE_SETTINGS`, which we deliberately don't request |
| Volume slider | Controls the real media volume | — |
| Night Shift | A warm color overlay drawn over the desktop | No public API for the system night-light |
| Focus / Do Not Disturb | Silences this app's banners only (history still kept) | System DND needs notification-policy access |
| Lock / Sleep / Restart / Shut Down | In-app Liquid Glass lock screen (optional passcode), dimmed "sleep" screen, restart = reload desktop, shut down = quit app | Apps can't power-manage the device |
| Default Home app | The desktop declares a HOME activity, so it can be chosen as the launcher (Settings ▸ General ▸ Home App, or the Setup Assistant). Android shows its own confirmation and One UI Home can be restored in Android Settings | Only the user/OS can change the default Home app |
| Files | Private sandbox "home" folder plus any folders you grant through the Storage Access Framework | Scoped storage; we never request broad storage permission |
| Safari | Tabs and tab overview, private windows, bookmarks, Reading List, history, reader mode, find on page and downloads into `~/Downloads`, all rendered with Android `WebView` | Not Apple's WebKit engine; no browser extensions and no tracker blocker (Android System WebView provides no such API) |
| Trackpad gestures | Three/four-finger gestures are not available; use the Dock, hot keys, or controller buttons | Android doesn't deliver them to apps |
| Display | Runs full-screen inside one Android activity; it can be set as the Home app but does not replace Android's system UI | — |

## Rendering

* Live blur requires Android 12+ (API 31). Refraction/dispersion requires Android 13+ (API 33).
  Android 8–11 uses a pre-blurred wallpaper sample ("Efficient" quality).
* Glass inside a window samples the **wallpaper** layer, not other windows behind it, to avoid
  recursive rendering. Shell glass (menu bar, Dock, menus, notifications, Control Center) samples
  the full desktop including windows.
* The genie minimize effect is an approximation (scale + squeeze), not a mesh warp.
* Performance depends on GPU; Settings → Performance lets you drop to Balanced or Efficient.

## Apps — what's intentionally limited

* **Music** plays original, procedurally generated tracks plus audio files you import; there is no
  streaming service.
* **Calendar** stores events locally; it does not sync with Google Calendar or system calendars.
* **Clock** timers and stopwatches run while the app is alive; there are no system alarms.
* **Terminal** is a built-in, sandboxed shell with 24 commands (`help pwd whoami uname date clear
  exit history echo ps calc cd ls cat head wc mkdir touch rm mv cp find open notify`), quoting,
  `>`/`>>` redirection, history and Tab completion. It is not a Linux
  shell and cannot run Android binaries or leave the app's home folder.
* **Photos** shows images in the app's Pictures folder, images you import with the photo picker,
  and images in granted SAF folders.
* **System Information** reports what Android exposes in six sections: Hardware, Graphics (live
  OpenGL renderer query), Memory, Storage, Software and Input Devices.

## Virtual machine ISO

* The ISO runs Android-x86 9.0-r2 (Android 9, API 28). That is below the Android 12/13 thresholds
  for live blur and the AGSL refraction shader, so the desktop uses the pre-blurred "Efficient"
  glass style.
* QEMU's standard VGA adapter has no GPU acceleration; animations are drawn on the CPU. VirtualBox
  and VMware can enable 3D acceleration.
* The VM has a wired Ethernet connection (emulated network card, DHCP) and no Wi-Fi hardware. The
  Wi-Fi buttons open Android's network panel.
* The Google apps and services (Play Store, Google Play services, Google account apps, Gmail,
  etc.) are removed from the ISO so they do not post notifications or run background services
  over the desktop. Only Chrome, the WebView engine and two small required Google support
  libraries stay; none is needed by the desktop. Safari uses the built-in Android System
  WebView. Unused stock Android phone, contacts, calendar, camera, gallery, clock, printing
  and test apps are also removed so they do not start extra processes or boot broadcasts
  under slow software emulation; the desktop's own apps are in GoldenGate Desktop.
* The ISO skips Android's boot animation (it spends a lot of CPU when graphics are emulated), so
  the screen can stay black for a while between the splash and the desktop.
* First boot skips verification/compilation of the system apps (`pm.dexopt.first-boot=assume-verified`)
  and the background dexopt job is disabled (`pm.dexopt.disable_bg_dexopt=true`) so slow software
  emulation does not spend several minutes in `dex2oat` or trip Android's watchdog during startup;
  later app installs use verify-only.
* The live session keeps data in RAM only; every boot starts fresh. A persistent install needs a
  virtual disk and the Android-x86 installer (not exercised by CI).
* ADB over TCP is open on port 5555 without authentication (developer image).
* Automatically tested: QEMU with KVM, BIOS boot, 1024 × 768, e1000 user-mode network. Not tested
  automatically: UEFI boot (the boot record is present), VirtualBox, VMware, Hyper-V, persistent
  install. Software emulation (TCG) was tested manually on a Linux x86_64 host and is much
  slower than KVM; on a phone (GoldenGateVM) expect several minutes to reach the desktop.

## Virtual machine app (GoldenGateVM.apk)

* **Software emulation only (QEMU TCG).** Android apps cannot use KVM, so the guest CPU is
  translated in software. Desktop systems take minutes (often 5–15 on a phone) to boot and run
  slowly. New machines default to 2–4 vCPUs and 1024–2048 MB RAM based on the device; the
  ISO skips verification/compilation of its trusted system apps on first boot (later app
  installs use verify-only), skips the boot animation and has the Google apps removed, so
  boot uses much less CPU under TCG.
* **x86/x86_64 guests only.** ARM, ARM64, RISC-V and PowerPC OS files are not supported. The
  guest has a standard VGA card (no 3D acceleration), IDE disk + CD-ROM, USB tablet/keyboard,
  user-mode NAT network (e1000) and no audio, USB passthrough, shared folders or clipboard.
* **Windows 11** needs TPM 2.0 and Secure Boot, which this virtual machine does not provide; use
  a bypass ISO or Windows 10/Linux. UEFI uses EDK2 without Secure Boot.
* **Android 10–16 exec rules.** The app targets API 28 so QEMU can run from its private folder on
  Android 10–16; some vendor ROMs with stricter SELinux policies may still block it (the app
  shows QEMU's error text). Only 64-bit ARM and x86_64 devices are supported; 32-bit devices get
  a clear message. The engine binaries are 16 KB page aligned for Android 16 devices with 16 KB
  memory pages.
* **Tested:** Android 9 x86_64 (inside the GoldenGateDesktop ISO VM): engine unpack, QEMU start,
  VNC display, and booting `GoldenGateDesktop-x86_64.iso` to the Android boot logo. The rebuilt
  ISO was also tested under software emulation (QEMU 8.2 TCG, 4 vCPUs, 2048 MB, Linux x86_64
  host): it reached the Setup Assistant in about 2.6–2.8 minutes and the desktop in about
  2.8–3.0 minutes, and stayed up with no watchdog restart. The ARM64 phone case (Android 16) was
  not tested here. CI runs a smoke test on an Android 9 x86_64 emulator (install, QEMU
  starts, no crash). The ARM64 engine
  is built from the Termux aarch64 packages, checked for ELF type and 16 KB alignment at build
  time, and smoke-tested under `qemu-aarch64` user-mode emulation with Android 9 ARM64 system
  libraries (QEMU starts and opens a VNC display), but it was not run on an ARM phone in CI.
  Windows, Linux distributions, BSD and DOS images were not booted in this environment; they
  use the same QEMU command line but are untested.
* **License:** the app is MIT; the bundled QEMU engine is GPL-2.0 (Termux packages). See
  [VM_APP.md](VM_APP.md#license-and-source).

## Testing coverage

* 30 JVM unit tests cover the window manager, notification center, calculator engine and state
  machine, terminal shell (including sandbox escapes), and URL normalization.
* Instrumented Compose/UiAutomator tests run on an API 34 emulator in CI (tablet profile: full
  suite; phone profile: screenshot tour) and include a smoke test of the minified release APK.
* The CI emulators use a software GPU (SwiftShader), so the refraction shader's exact look on
  real GPUs is verified only by the rendering code path, not by pixel comparison.
* Robolectric versions of the UI tests exist for fast local debugging (`./gradlew testDebugUnitTest -Probo`)
  but are not part of CI, because Robolectric's environment makes some of them flaky.
* Not tested automatically: physical game controllers, physical mice/keyboards, foldable hinge
  postures, Android 8–11 fallback rendering on real hardware.
* The VM ISO is built and boot-tested in CI with QEMU/KVM (BIOS) only; see
  [VM_ISO.md](VM_ISO.md) for what is and is not covered.
