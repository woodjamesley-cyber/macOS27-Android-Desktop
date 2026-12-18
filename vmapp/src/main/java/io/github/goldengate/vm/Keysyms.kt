package io.github.goldengate.vm

/** X11 keysyms used by the RFB (VNC) protocol. Pure Kotlin so it can be unit-tested. */
object Keysyms {
    const val BACKSPACE = 0xFF08
    const val TAB = 0xFF09
    const val RETURN = 0xFF0D
    const val ESCAPE = 0xFF1B
    const val DELETE = 0xFFFF
    const val HOME = 0xFF50
    const val LEFT = 0xFF51
    const val UP = 0xFF52
    const val RIGHT = 0xFF53
    const val DOWN = 0xFF54
    const val PAGE_UP = 0xFF55
    const val PAGE_DOWN = 0xFF56
    const val END = 0xFF57
    const val INSERT = 0xFF63
    const val PAUSE = 0xFF13
    const val CAPS_LOCK = 0xFFE5
    const val SUPER_L = 0xFFEB
    const val SUPER_R = 0xFFEC
    const val SHIFT_L = 0xFFE1
    const val CONTROL_L = 0xFFE3
    const val ALT_L = 0xFFE9
    const val ALT_R = 0xFFEA

    /** Keysym for a typed character, or null if the character has no simple keysym. */
    fun forChar(c: Char): Int? = when {
        c == '\n' || c == '\r' -> RETURN
        c == '\t' -> TAB
        c == '\b' -> BACKSPACE
        c.code in 0x20..0x7E -> c.code          // ASCII: keysym == code point
        c.code in 0xA0..0xFF -> c.code          // Latin-1
        else -> null
    }

    /** Function key F1..F12. */
    fun fKey(n: Int): Int = 0xFFBE + (n - 1).coerceIn(0, 11)
}
