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
