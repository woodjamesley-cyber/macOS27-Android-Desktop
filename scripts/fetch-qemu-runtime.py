#!/usr/bin/env python3
"""Build the QEMU runtimes that are bundled inside GoldenGateVM.apk.

Downloads the Termux packages for qemu-system-x86-64-headless and qemu-img
(https://termux.dev) for the x86_64 and aarch64 host architectures, extracts
them, keeps only the files needed to run x86/x86_64 virtual machines, makes
the binaries relocatable (RPATH), checks 16 KB page alignment and writes:

    vmapp/src/main/assets/qemu-runtime-x86_64.zip   (x86_64 Android devices)
    vmapp/src/main/assets/qemu-runtime-arm64.zip    (arm64 Android devices)

Usage: python3 scripts/fetch-qemu-runtime.py [--arch all|x86_64|aarch64]
                                             [--cache DIR] [--out-dir DIR]
Needs: python3, dpkg-deb, readelf, patchelf (>= 0.18; pip install patchelf).
"""
import argparse, gzip, os, re, shutil, subprocess, sys, urllib.request, zipfile

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BASE = "https://packages.termux.dev/apt/termux-main/"
ROOTS = ["qemu-system-x86-64-headless", "qemu-utils"]
SKIP = {"python", "resolv-conf"}
BIONIC = {"libc.so", "libm.so", "libdl.so", "liblog.so", "libandroid.so", "libc++_shared.so"}
PAGE_ALIGN = 0x4000  # 16 KB: required on Android 16 devices with 16 KB memory pages
# Termux architecture -> app runtime name (asset qemu-runtime-<name>.zip)
ARCHES = [("x86_64", "x86_64"), ("aarch64", "arm64")]
ELF_MACHINE = {"x86_64": "X86-64", "aarch64": "AArch64"}
QFILES = [
    "bios-256k.bin", "bios.bin", "bios-microvm.bin", "kvmvapic.bin", "linuxboot_dma.bin",
    "multiboot_dma.bin", "qemu_vga.ndrv", "edk2-x86_64-code.fd", "edk2-x86_64-secure-code.fd",
    "edk2-i386-vars.fd", "edk2-licenses.txt",
    "vgabios-stdvga.bin", "vgabios-virtio.bin", "vgabios-bochs-display.bin", "vgabios-cirrus.bin",
    "vgabios-qxl.bin", "vgabios-vmware.bin", "vgabios-ati.bin", "vgabios.bin", "vgabios-ramfb.bin",
    "efi-e1000.rom", "efi-e1000e.rom", "efi-virtio.rom", "efi-vmxnet3.rom", "efi-rtl8139.rom",
    "efi-pcnet.rom", "efi-eepro100.rom", "efi-ne2k_pci.rom",
    "pxe-e1000.rom", "pxe-e1000e.rom", "pxe-virtio.rom", "pxe-rtl8139.rom", "pxe-pcnet.rom",
    "pxe-eepro100.rom", "pxe-ne2k_pci.rom",
]
REQUIRED_QFILES = ["bios-256k.bin", "bios.bin", "edk2-x86_64-code.fd", "edk2-i386-vars.fd", "vgabios-stdvga.bin"]


def find_patchelf():
    for c in (shutil.which("patchelf"), os.path.expanduser("~/.local/bin/patchelf")):
        if c and os.path.exists(c):
            return c
    sys.exit("patchelf not found (install it with: pip install patchelf)")


def read_packages(path):
    txt = gzip.open(path, "rt", encoding="utf-8", errors="replace").read()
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
    return pkgs


def elf_check(path, arch):
    """Return (machine, [LOAD alignments]) of an ELF file."""
    h = subprocess.run(["readelf", "-hW", path], capture_output=True, text=True, check=True).stdout
    machine = ""
    for line in h.splitlines():
        if "Machine:" in line:
            machine = line.split("Machine:", 1)[1].strip()
    segs = subprocess.run(["readelf", "-lW", path], capture_output=True, text=True, check=True).stdout
    aligns = []
    for line in segs.splitlines():
        parts = line.split()
        if parts and parts[0] == "LOAD":
            aligns.append(int(parts[-1], 16))
    if ELF_MACHINE[arch] not in machine:
        sys.exit("%s is not a %s ELF (%s)" % (path, arch, machine))
    if not aligns or min(aligns) < PAGE_ALIGN:
        sys.exit("%s is not 16 KB page aligned: %s" % (path, [hex(a) for a in aligns]))
    return machine, aligns


def deps_of(pkgs, name):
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


def build_runtime(arch, abi_name, cache_root, out_dir, patchelf):
    cache = os.path.join(cache_root, arch)
    debs, root = os.path.join(cache, "debs"), os.path.join(cache, "rootfs")
    os.makedirs(debs, exist_ok=True)

    idx = os.path.join(debs, "Packages.gz")
    if not os.path.exists(idx):
        print("[qemu-runtime:%s] Downloading Termux package index..." % arch)
        urllib.request.urlretrieve(BASE + "dists/stable/main/binary-%s/Packages.gz" % arch, idx + ".part")
        os.rename(idx + ".part", idx)
    pkgs = read_packages(idx)

    want, stack = set(), list(ROOTS)
    while stack:
        n = stack.pop()
        if n in want or n in SKIP:
            continue
        if n not in pkgs:
            sys.exit("unknown Termux package for %s: %s" % (arch, n))
        want.add(n)
        stack.extend(deps_of(pkgs, n))
    total = 0
    for n in sorted(want):
        p = pkgs[n]
        fn = p["Filename"]
        out = os.path.join(debs, os.path.basename(fn))
        total += int(p.get("Size", "0"))
        if not os.path.exists(out):
            print("[qemu-runtime:%s] fetching %s %s" % (arch, n, p.get("Version", "")))
            urllib.request.urlretrieve(BASE + fn, out + ".part")
            os.rename(out + ".part", out)
        subprocess.run(["dpkg-deb", "-x", out, root], check=True)
    print("[qemu-runtime:%s] %d packages, %.1f MB" % (arch, len(want), total / 1e6))

    usr = os.path.join(root, "data/data/com.termux/files/usr")
    stage = os.path.join(cache, "stage")
    if os.path.exists(stage):
        shutil.rmtree(stage)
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
        sys.exit("missing shared libraries for %s: %s" % (arch, sorted(missing)))

    libsize = 0
    for so in sorted(need):
        if so not in avail:
            continue
        src = os.path.realpath(avail[so])
        dst = os.path.join(stage, "lib", so)
        shutil.copyfile(src, dst)
        os.chmod(dst, 0o755)
        libsize += os.path.getsize(dst)
        subprocess.run([patchelf, "--page-size", "16384", "--set-rpath", "$ORIGIN", dst], check=True)
        elf_check(dst, arch)

    binsize = 0
    for b in ("qemu-system-x86_64", "qemu-img"):
        dst = os.path.join(stage, "bin", b)
        shutil.copyfile(os.path.join(usr, "bin", b), dst)
        os.chmod(dst, 0o755)
        binsize += os.path.getsize(dst)
        subprocess.run([patchelf, "--page-size", "16384", "--set-rpath", "$ORIGIN/../lib", dst], check=True)
        elf_check(dst, arch)

    shared = os.path.join(usr, "share/qemu")
    for f in QFILES:
        src = os.path.join(shared, f)
        if os.path.exists(src):
            shutil.copyfile(src, os.path.join(stage, "share/qemu", f))
        elif f in REQUIRED_QFILES:
            sys.exit("missing QEMU firmware file for %s: %s" % (arch, f))
    shutil.copyfile(os.path.join(shared, "edk2-i386-vars.fd"),
                    os.path.join(stage, "share/qemu/edk2-x86_64-vars.fd"))
    km = os.path.join(shared, "keymaps")
    for f in os.listdir(km):
        shutil.copyfile(os.path.join(km, f), os.path.join(stage, "share/qemu/keymaps", f))

    os.makedirs(out_dir, exist_ok=True)
    out = os.path.join(out_dir, "qemu-runtime-%s.zip" % abi_name)
    tmp = out + ".part"
    nfiles = 0
    with zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for dirpath, _, files in os.walk(stage):
            for f in sorted(files):
                full = os.path.join(dirpath, f)
                rel = os.path.relpath(full, stage)
                zi = zipfile.ZipInfo(rel, date_time=(2026, 1, 1, 0, 0, 0))
                zi.external_attr = 0o644 << 16
                zi.compress_type = zipfile.ZIP_DEFLATED
                with open(full, "rb") as fh:
                    z.writestr(zi, fh.read(), compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
                nfiles += 1
    os.replace(tmp, out)
    print("[qemu-runtime:%s] qemu-system-x86_64 %.1f MB + %d libs %.1f MB" % (arch, binsize / 1e6, len(need), libsize / 1e6))
    print("[qemu-runtime:%s] wrote %s (%d files, %.1f MB)" % (arch, out, nfiles, os.path.getsize(out) / 1e6))
    return os.path.getsize(out)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--arch", choices=["all", "x86_64", "aarch64"], default="all")
    ap.add_argument("--cache", default=os.path.join(REPO, "build", "qemu-runtime"))
    ap.add_argument("--out-dir", default=os.path.join(REPO, "vmapp", "src", "main", "assets"))
    args = ap.parse_args()
    patchelf = find_patchelf()
    cache_root = os.path.abspath(args.cache)
    out_dir = os.path.abspath(args.out_dir)
    todo = ARCHES if args.arch == "all" else [a for a in ARCHES if a[0] == args.arch]
    total = 0
    for arch, abi_name in todo:
        total += build_runtime(arch, abi_name, cache_root, out_dir, patchelf)
    print("[qemu-runtime] total assets: %.1f MB" % (total / 1e6))


if __name__ == "__main__":
    main()
