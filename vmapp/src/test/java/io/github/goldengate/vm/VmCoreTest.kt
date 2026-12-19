package io.github.goldengate.vm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeysymsTest {
    @Test fun asciiCharsMapToCodePoints() {
        assertEquals('a'.code, Keysyms.forChar('a'))
        assertEquals('Z'.code, Keysyms.forChar('Z'))
        assertEquals(' '.code, Keysyms.forChar(' '))
        assertEquals('~'.code, Keysyms.forChar('~'))
    }

    @Test fun controlCharsMapToSpecialKeysyms() {
        assertEquals(Keysyms.RETURN, Keysyms.forChar('\n'))
        assertEquals(Keysyms.RETURN, Keysyms.forChar('\r'))
        assertEquals(Keysyms.TAB, Keysyms.forChar('\t'))
        assertEquals(Keysyms.BACKSPACE, Keysyms.forChar('\b'))
    }

    @Test fun latin1CharsMapToCodePoints() {
        assertEquals(0xE9, Keysyms.forChar('é'))
        assertEquals(0xFC, Keysyms.forChar('ü'))
    }

    @Test fun unsupportedCharsReturnNull() {
        assertNull(Keysyms.forChar('\u4E2D'))
        assertNull(Keysyms.forChar('\u0001'))
    }

    @Test fun functionKeysAreClamped() {
        assertEquals(0xFFBE, Keysyms.fKey(1))
        assertEquals(0xFFC9, Keysyms.fKey(12))
        assertEquals(0xFFBE, Keysyms.fKey(0))
        assertEquals(0xFFC9, Keysyms.fKey(99))
    }
}

class QemuArgsTest {
    @Test fun splitArgsHandlesQuotesAndSpaces() {
        assertEquals(emptyList<String>(), QemuRuntime.splitArgs(""))
        assertEquals(listOf("-m", "1024"), QemuRuntime.splitArgs("-m 1024"))
        assertEquals(listOf("-name", "My VM"), QemuRuntime.splitArgs("-name \"My VM\""))
        assertEquals(listOf("-drive", "file=a b.qcow2"), QemuRuntime.splitArgs("-drive 'file=a b.qcow2'"))
        assertEquals(listOf("-a", "", "-b"), QemuRuntime.splitArgs("-a \"\" -b"))
        assertEquals(listOf("a", "b"), QemuRuntime.splitArgs("  a   b  "))
    }

    @Test fun diskFormatDetectsKnownExtensions() {
        assertEquals("qcow2", QemuRuntime.diskFormat("/x/disk.qcow2"))
        assertEquals("qcow2", QemuRuntime.diskFormat("/x/DISK.QCOW"))
        assertEquals("vmdk", QemuRuntime.diskFormat("/x/disk.vmdk"))
        assertEquals("vdi", QemuRuntime.diskFormat("/x/disk.vdi"))
        assertEquals("vhdx", QemuRuntime.diskFormat("/x/disk.vhdx"))
        assertEquals("raw", QemuRuntime.diskFormat("/x/disk.img"))
        assertEquals("raw", QemuRuntime.diskFormat("/x/disk"))
    }
}

class QemuAbiTest {
    @Test fun selectAbiPicksSupportedCpuInPreferenceOrder() {
        assertEquals("arm64", QemuRuntime.selectAbi(listOf("arm64-v8a", "armeabi-v7a", "armeabi")))
        assertEquals("x86_64", QemuRuntime.selectAbi(listOf("x86_64", "x86")))
        assertEquals("arm64", QemuRuntime.selectAbi(listOf("arm64-v8a", "x86_64")))
        assertEquals("x86_64", QemuRuntime.selectAbi(listOf("x86_64", "arm64-v8a")))
    }

    @Test fun selectAbiRejects32BitAndUnknownDevices() {
        assertNull(QemuRuntime.selectAbi(listOf("armeabi-v7a", "armeabi")))
        assertNull(QemuRuntime.selectAbi(listOf("x86")))
        assertNull(QemuRuntime.selectAbi(listOf("riscv64")))
        assertNull(QemuRuntime.selectAbi(emptyList()))
    }

    private fun elfHeader(machineLow: Int, machineHigh: Int, cls: Int = 2, data: Int = 1): ByteArray {
        val h = ByteArray(20)
        h[0] = 0x7f
        h[1] = 'E'.code.toByte()
        h[2] = 'L'.code.toByte()
        h[3] = 'F'.code.toByte()
        h[4] = cls.toByte()
        h[5] = data.toByte()
        h[18] = machineLow.toByte()
        h[19] = machineHigh.toByte()
        return h
    }

    @Test fun elfHeaderIdentifies64BitArmAndX86() {
        assertEquals("x86_64", QemuRuntime.elfAbiOf(elfHeader(0x3E, 0x00)))
        assertEquals("arm64", QemuRuntime.elfAbiOf(elfHeader(0xB7, 0x00)))
        assertEquals("arm64", QemuRuntime.elfAbiOf(elfHeader(0x00, 0xB7, data = 2)))
        assertNull(QemuRuntime.elfAbiOf(elfHeader(0x28, 0x00))) // 32-bit ARM
        assertNull(QemuRuntime.elfAbiOf(elfHeader(0x03, 0x00))) // 32-bit x86
        assertNull(QemuRuntime.elfAbiOf(elfHeader(0xB7, 0x00, cls = 1))) // 32-bit ELF class
        assertNull(QemuRuntime.elfAbiOf(ByteArray(10)))
        val bad = elfHeader(0x3E, 0x00); bad[0] = 0
        assertNull(QemuRuntime.elfAbiOf(bad))
    }
}

class VmConfigTest {
    @Test fun jsonRoundTripKeepsAllFields() {
        val cfg = VmConfig(
            id = "vm-1", name = "Test VM", isoPath = "/sdcard/a.iso", diskPath = "/data/disk.qcow2",
            diskGb = 8, ramMb = 2048, cpus = 4, machine = "pc", firmware = "uefi",
            network = false, boot = "disk", extraArgs = "-vga vmware", createdAt = 123456789L,
        )
        assertEquals(cfg, VmConfig.fromJson(cfg.toJson()))
    }

    @Test fun fromJsonUsesDefaultsForMissingFields() {
        val cfg = VmConfig.fromJson("{\"id\":\"x\",\"name\":\"N\"}")
        assertEquals("x", cfg.id)
        assertEquals("N", cfg.name)
        assertEquals("", cfg.isoPath)
        assertEquals(1024, cfg.ramMb)
        assertEquals(2, cfg.cpus)
        assertEquals("q35", cfg.machine)
        assertEquals("bios", cfg.firmware)
        assertEquals(true, cfg.network)
        assertEquals("auto", cfg.boot)
    }

    @Test fun summaryMentionsKeySettings() {
        val cfg = VmConfig(id = "a", name = "A", isoPath = "/x/linux.iso", ramMb = 512, cpus = 1, firmware = "uefi")
        val s = cfg.summary()
        assertEquals(true, s.contains("512 MB"))
        assertEquals(true, s.contains("1 CPU"))
        assertEquals(true, s.contains("UEFI"))
        assertEquals(true, s.contains("linux.iso"))
    }
}

class VmDefaultsTest {
    @Test fun picksMemoryAndCpusFromDeviceSize() {
        assertEquals(VmDefaults(2048, 4), VmDefaults.forDevice(8000, 8))
        assertEquals(VmDefaults(1536, 3), VmDefaults.forDevice(6000, 6))
        assertEquals(VmDefaults(1024, 2), VmDefaults.forDevice(3900, 4))
        assertEquals(VmDefaults(2048, 4), VmDefaults.forDevice(12000, 16))
        assertEquals(VmDefaults(1024, 2), VmDefaults.forDevice(4000, 1))
    }

    @Test fun legacyDefaultConfigIsUpgradedOnlyForOldDefaults() {
        val d = VmDefaults(2048, 4)
        val old = VmConfig.fromJson("{\"id\":\"x\",\"name\":\"N\"}", d)
        assertEquals(2048, old.ramMb)
        assertEquals(4, old.cpus)
        val custom = VmConfig.fromJson("{\"id\":\"x\",\"name\":\"N\",\"ramMb\":512,\"cpus\":1}", d)
        assertEquals(512, custom.ramMb)
        assertEquals(1, custom.cpus)
        val v2 = VmConfig.fromJson("{\"id\":\"x\",\"name\":\"N\",\"ramMb\":1024,\"cpus\":2,\"configVersion\":2}", d)
        assertEquals(1024, v2.ramMb)
        assertEquals(2, v2.cpus)
    }

    @Test fun frameNeedsMoreThanABlackScreenOrTinyPrompt() {
        val black = IntArray(1024 * 768) { 0xFF000000.toInt() }
        assertEquals(false, frameHasContent(black))
        for (i in 0 until 200) black[i] = 0xFFFFFFFF.toInt() // small console prompt
        assertEquals(false, frameHasContent(black))
        for (i in 0 until 16000) black[i] = 0xFFFFFFFF.toInt() // boot logo size
        assertEquals(true, frameHasContent(black))
    }
}
