#!/usr/bin/env python3
"""Build the QEMU runtime that is bundled inside GoldenGateVM.apk.

Downloads the Termux x86_64 packages for qemu-system-x86-64-headless and qemu-img
(https://termux.dev), extracts them, keeps only the files needed to run x86/x86_64
virtual machines, makes the binaries relocatable (RPATH) and writes:

    vmapp/src/main/assets/qemu-runtime.zip

Usage: python3 scripts/fetch-qemu-runtime.py [--cache DIR] [--out FILE]
Needs: python3, dpkg-deb, readelf, patchelf (pip install patchelf).
"""
import argparse, gzip, os, re, shutil, subprocess, sys, urllib.request, zipfile

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BASE = "https://packages.termux.dev/apt/termux-main/"
ROOTS = ["qemu-system-x86-64-headless", "qemu-utils"]
SKIP = {"python", "resolv-conf"}
BIONIC = {"libc.so", "libm.so", "libdl.so", "liblog.so", "libandroid.so", "libc++_shared.so"}
QFILES = [
    "bios-256k.bin", "bios.bin", "bios-microvm.bin", "kvmvapic.bin", "linuxboot_dma.bin",
    "multiboot_dma.bin", "qemu_vga.ndrv", "edk2-x86_64-code.fd", "edk2-x86_64-secure-code.fd",
    "edk2-i386-vars.fd", "edk2-licenses.txt",
    "vgabios-stdvga.bin", "vgabios-virtio.bin", "vgabios-bochs-display.bin", "vgabios-cirrus.bin",
    "vgabios-qxl.bin", "vgabios-vmware.bin", "vgabios-ati.bin", "vgabios.bin", "vgabios-ramfb.bin",
    "efi-e1000.rom", "efi-e1000e.rom", "efi-virtio.rom", "efi-vmxnet3.rom", "efi-rtl8139.rom",
    "efi-pcnet.rom", "efi-eeprom.rom", "efi-eepro100.rom", "efi-ne2k_pci.rom",
    "pxe-e1000.rom", "pxe-e1000e.rom", "pxe-virtio.rom", "pxe-rtl8139.rom", "pxe-pcnet.rom",
    "pxe-eepro100.rom", "pxe-ne2k_pci.rom",
]
# Optional variations across QEMU releases; missing files are skipped.
QFILES = [f for f in QFILES if f != "efi-eeprom.rom"]


def find_patchelf():
    for c in (shutil.which("patchelf"), os.path.expanduser("~/.local/bin/patchelf")):
        if c and os.path.exists(c):
            return c
    sys.exit("patchelf not found (install it with: pip install patchelf)")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--cache", default=os.path.join(REPO, "build", "qemu-runtime"))
    ap.add_argument("--out", default=os.path.join(REPO, "vmapp", "src", "main", "assets", "qemu-runtime.zip"))
    args = ap.parse_args()
    cache = os.path.abspath(args.cache)
    debs, root = os.path.join(cache, "debs"), os.path.join(cache, "rootfs")
    os.makedirs(debs, exist_ok=True)
    patchelf = find_patchelf()

    idx = os.path.join(debs, "Packages.gz")
    if not os.path.exists(idx):
        print("[qemu-runtime] Downloading Termux package index...")
        urllib.request.urlretrieve(BASE + "dists/stable/main/binary-x86_64/Packages.gz", idx + ".part")
        os.rename(idx + ".part", idx)
    txt = gzip.open(idx, "rt", encoding="utf-8", errors="replace").read()
    pkgs = {}
    for block in txt.split("\n\n"):
        d, key = {}, None
        for line in block.splitlines():
            if line[:1] in (" ", "\t") and key:
                d[key] += "\n" + line
            elif ": " in line:
                k, v = line.split(": ", 1)
                d[k] = v
                key = k
        if "Package" in d:
            pkgs[d["Package"]] = d

    def deps_of(name):
        out = []
        for part in pkgs[name].get("Depends", "").split(","):
            part = part.strip()
            if not part:
                continue
            for a in part.split("|"):
                a = re.sub(r"\(.*?\)", "", a).strip()
                if a in SKIP:
                    continue
                if a in pkgs:
                    out.append(a)
                    break
                print("[qemu-runtime] warning: missing dependency", a, "of", name)
        return out

    want, stack = set(), list(ROOTS)
    while stack:
        n = stack.pop()
        if n in want or n in SKIP:
            continue
        if n not in pkgs:
            sys.exit("unknown Termux package: %s" % n)
        want.add(n)
        stack.extend(deps_of(n))
    total = 0
    for n in sorted(want):
        p = pkgs[n]
        fn = p["Filename"]
        out = os.path.join(debs, os.path.basename(fn))
        total += int(p.get("Size", "0"))
        if not os.path.exists(out):
            print("[qemu-runtime] fetching", n, p.get("Version", ""))
            urllib.request.urlretrieve(BASE + fn, out + ".part")
            os.rename(out + ".part", out)
        subprocess.run(["dpkg-deb", "-x", out, root], check=True)
    print("[qemu-runtime] %d packages, %.1f MB downloaded" % (len(want), total / 1e6))

    usr = os.path.join(root, "data/data/com.termux/files/usr")
    stage = os.path.join(cache, "stage/qemu/usr")
    if os.path.exists(os.path.join(cache, "stage")):
        shutil.rmtree(os.path.join(cache, "stage"))
    for d in ("bin", "lib", "share/qemu/keymaps"):
        os.makedirs(os.path.join(stage, d), exist_ok=True)

    avail = {}
    for n in os.listdir(os.path.join(usr, "lib")):
        p = os.path.join(usr, "lib", n)
        if os.path.isfile(p) or os.path.islink(p):
            avail[n] = p

    need, todo, missing = set(), [os.path.join(usr, "bin", b) for b in ("qemu-system-x86_64", "qemu-img")], set()
    while todo:
        f = todo.pop()
        out = subprocess.run(["readelf", "-d", f], capture_output=True, text=True).stdout
        for m in re.finditer(r"NEEDED.*?\[([^\]]+)\]", out):
            so = m.group(1)
            if so in need:
                continue
            if so in BIONIC and so not in avail:
                continue
            need.add(so)
            if so in avail:
                todo.append(avail[so])
            else:
                missing.add(so)
    if missing:
        sys.exit("missing shared libraries: %s" % sorted(missing))
    libsize = 0
    for so in sorted(need):
        if so not in avail:
            continue
        src = os.path.realpath(avail[so])
        dst = os.path.join(stage, "lib", so)
        shutil.copyfile(src, dst)
        os.chmod(dst, 0o755)
        libsize += os.path.getsize(dst)
        subprocess.run([patchelf, "--set-rpath", "$ORIGIN", dst], check=True)

    binsize = 0
    for b in ("qemu-system-x86_64", "qemu-img"):
        dst = os.path.join(stage, "bin", b)
        shutil.copyfile(os.path.join(usr, "bin", b), dst)
        os.chmod(dst, 0o755)
        binsize += os.path.getsize(dst)
        subprocess.run([patchelf, "--set-rpath", "$ORIGIN/../lib", dst], check=True)

    for f in QFILES:
        src = os.path.join(usr, "share/qemu", f)
        if os.path.exists(src):
            shutil.copyfile(src, os.path.join(stage, "share/qemu", f))
    shutil.copyfile(os.path.join(usr, "share/qemu/edk2-i386-vars.fd"),
                    os.path.join(stage, "share/qemu/edk2-x86_64-vars.fd"))
    km = os.path.join(usr, "share/qemu/keymaps")
    for f in os.listdir(km):
        shutil.copyfile(os.path.join(km, f), os.path.join(stage, "share/qemu/keymaps", f))

    os.makedirs(os.path.dirname(args.out), exist_ok=True)
    tmp = args.out + ".part"
    nfiles = 0
    with zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        base = os.path.join(cache, "stage")
        for dirpath, _, files in os.walk(base):
            for f in sorted(files):
                full = os.path.join(dirpath, f)
                rel = os.path.relpath(full, base)
                zi = zipfile.ZipInfo(rel, date_time=(2026, 1, 1, 0, 0, 0))
                zi.external_attr = 0o644 << 16
                zi.compress_type = zipfile.ZIP_DEFLATED
                with open(full, "rb") as fh:
                    z.writestr(zi, fh.read(), compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
                nfiles += 1
    os.replace(tmp, args.out)
    print("[qemu-runtime] runtime: qemu-system-x86_64 %.1f MB + %d libs %.1f MB" % (binsize / 1e6, len(need), libsize / 1e6))
    print("[qemu-runtime] wrote %s (%d files, %.1f MB)" % (args.out, nfiles, os.path.getsize(args.out) / 1e6))


if __name__ == "__main__":
    main()
