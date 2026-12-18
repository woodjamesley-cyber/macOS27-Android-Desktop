# Golden Gate Desktop - bootable ISO files

These files replace parts of the Android-x86 9.0-r2 live/installation ISO so it boots
straight into Golden Gate Desktop:

| File | Installed as | Purpose |
| --- | --- | --- |
| `boot-isolinux.cfg` | `/isolinux/isolinux.cfg` | BIOS boot menu (default: Golden Gate Desktop live) |
| `boot-grub.cfg` | `/boot/grub/grub.cfg` | UEFI top-level GRUB config |
| `boot-android.cfg` | `/efi/boot/android.cfg` | UEFI menu entries |
| `splash.png` (`make-splash.py`) | `/isolinux/android-x86.png` and `/boot/grub/theme/android-x86.png` | Boot-menu background |

`scripts/build-iso.sh` applies them together with the app and system changes.
