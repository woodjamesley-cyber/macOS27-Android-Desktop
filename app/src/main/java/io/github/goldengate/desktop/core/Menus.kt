package io.github.goldengate.desktop.core

import androidx.compose.runtime.Immutable
import androidx.compose.ui.input.key.Key
import io.github.goldengate.desktop.ui.Glyph

/** A keyboard shortcut. "cmd" matches either the Meta (⌘) or Ctrl key on Android keyboards. */
@Immutable
data class Shortcut(
    val key: Key,
    val cmd: Boolean = true,
    val shift: Boolean = false,
    val alt: Boolean = false,
    val ctrl: Boolean = false,
    val keyLabel: String? = null,
) {
    val label: String
        get() = buildString {
            if (ctrl) append("⌃")
            if (alt) append("⌥")
            if (shift) append("⇧")
            if (cmd) append("⌘")
            append(keyLabel ?: keyName(key))
        }

    companion object {
        fun keyName(key: Key): String = when (key) {
            Key.Spacebar -> "Space"
            Key.Tab -> "⇥"
            Key.Enter -> "↩"
            Key.Escape -> "⎋"
            Key.Backspace -> "⌫"
            Key.Delete -> "⌦"
            Key.DirectionLeft -> "←"
            Key.DirectionRight -> "→"
            Key.DirectionUp -> "↑"
            Key.DirectionDown -> "↓"
            Key.Comma -> ","
            Key.Period -> "."
            Key.Slash -> "/"
            Key.Equals -> "="
            Key.Minus -> "-"
            Key.F3 -> "F3"
            Key.Grave -> "`"
            Key.LeftBracket -> "["
            Key.RightBracket -> "]"
            Key.Zero -> "0"
            Key.One -> "1"
            Key.Two -> "2"
            Key.Three -> "3"
            Key.Four -> "4"
            Key.Five -> "5"
            Key.Six -> "6"
            Key.Seven -> "7"
            Key.Eight -> "8"
            Key.Nine -> "9"
            else -> namedKey(key) ?: packedKeyName(key)
        }

        private val letters = listOf(
            Key.A to "A", Key.B to "B", Key.C to "C", Key.D to "D", Key.E to "E", Key.F to "F", Key.G to "G",
            Key.H to "H", Key.I to "I", Key.J to "J", Key.K to "K", Key.L to "L", Key.M to "M", Key.N to "N",
            Key.O to "O", Key.P to "P", Key.Q to "Q", Key.R to "R", Key.S to "S", Key.T to "T", Key.U to "U",
            Key.V to "V", Key.W to "W", Key.X to "X", Key.Y to "Y", Key.Z to "Z",
        )

        private fun namedKey(key: Key): String? = letters.firstOrNull { it.first == key }?.second

        /**
         * Some Compose versions pack Android key codes into the Key value and print them as
         * "Key code: <packed>". Decode the common letter and digit ranges instead of showing that.
         */
        private fun packedKeyName(key: Key): String {
            val raw = key.toString()
            raw.substringAfter("Key: ", "").takeIf { it != raw }?.let { return it.uppercase() }
            val code = raw.substringAfter("Key code: ", "").trim().toLongOrNull() ?: return ""
            return when (val kc = (code shr 32).toInt()) {
                in 29..54 -> ('A' + (kc - 29)).toString()
                in 7..16 -> ('0' + (kc - 7)).toString()
                else -> ""
            }
        }
    }
}

sealed class MenuEntry {
    data class Item(
        val label: String,
        val shortcut: Shortcut? = null,
        val enabled: Boolean = true,
        val checked: Boolean = false,
        val glyph: Glyph? = null,
        val destructive: Boolean = false,
        val submenu: List<MenuEntry>? = null,
        val action: () -> Unit = {},
    ) : MenuEntry()

    data object Separator : MenuEntry()
    data class Header(val text: String) : MenuEntry()
}

@Immutable
data class MenuDef(val title: String, val entries: List<MenuEntry>, val bold: Boolean = false, val glyph: Glyph? = null)

fun MenuDef.allItems(): Sequence<MenuEntry.Item> = entries.asSequence().flatMap { e ->
    when (e) {
        is MenuEntry.Item -> sequenceOf(e) + (e.submenu?.asSequence()?.filterIsInstance<MenuEntry.Item>() ?: emptySequence())
        else -> emptySequence()
    }
}

/** Builder helpers for concise menu definitions. */
class MenuBuilder {
    val entries = mutableListOf<MenuEntry>()
    fun item(
        label: String, shortcut: Shortcut? = null, enabled: Boolean = true, checked: Boolean = false,
        glyph: Glyph? = null, destructive: Boolean = false, action: () -> Unit,
    ) {
        entries += MenuEntry.Item(label, shortcut, enabled, checked, glyph, destructive, null, action)
    }
    fun submenu(label: String, block: MenuBuilder.() -> Unit) {
        entries += MenuEntry.Item(label, submenu = MenuBuilder().apply(block).entries.toList())
    }
    fun separator() { if (entries.isNotEmpty() && entries.last() !is MenuEntry.Separator) entries += MenuEntry.Separator }
    fun header(text: String) { entries += MenuEntry.Header(text) }
}

fun menu(title: String, bold: Boolean = false, block: MenuBuilder.() -> Unit) = MenuDef(title, MenuBuilder().apply(block).entries.toList(), bold)
fun entries(block: MenuBuilder.() -> Unit): List<MenuEntry> = MenuBuilder().apply(block).entries.toList()
