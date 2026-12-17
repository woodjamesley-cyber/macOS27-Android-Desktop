package io.github.goldengate.desktop.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.goldengate.desktop.audio.UiSound
import io.github.goldengate.desktop.core.LocalAccount
import io.github.goldengate.desktop.core.Overlay
import io.github.goldengate.desktop.glass.Desk
import io.github.goldengate.desktop.glass.GlassMaterial
import io.github.goldengate.desktop.glass.GlassSurface
import io.github.goldengate.desktop.ui.DeskText
import io.github.goldengate.desktop.ui.DeskTextField
import io.github.goldengate.desktop.ui.Glyph
import io.github.goldengate.desktop.ui.GlyphIcon
import io.github.goldengate.desktop.ui.LocalDesktop
import io.github.goldengate.desktop.ui.PushButton
import io.github.goldengate.desktop.ui.desktopGestures
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * macOS-style lock screen: the desktop is dimmed and blurred behind a full-screen glass pane,
 * the date and a large clock sit at the top, and the user's avatar + password field sit near
 * the centre. A 4–8 digit passcode can be typed or tapped on a compact glass keypad.
 */
@Composable
fun LockScreen(modifier: Modifier = Modifier) {
    val desk = LocalDesktop.current
    val s = desk.settings
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var entry by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val requiresPin = s.lockPin.isNotEmpty()
    // An account exists but no passcode yet (e.g. the account was created before launch-locking).
    val needsPasscode = s.accountCreated && !requiresPin
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var setupError by remember { mutableStateOf<String?>(null) }
    val rootFocus = remember { FocusRequester() }
    val fieldFocus = remember { FocusRequester() }
    val shake = remember { Animatable(0f) }
    val avatar = LocalAccount.gradient(s.accountAvatar)
    var shown by remember { mutableStateOf(false) }
    val appear by animateFloatAsState(
        if (shown) 1f else 0f,
        spring(dampingRatio = 0.78f, stiffness = 360f),
        label = "lockAppear",
    )
    LaunchedEffect(Unit) { shown = true }

    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    // Focus the root so hardware keys work immediately without opening the soft keyboard.
    LaunchedEffect(requiresPin) { runCatching { rootFocus.requestFocus() } }
    LaunchedEffect(wrong) {
        if (wrong) {
            repeat(3) {
                shake.animateTo(11f, tween(45))
                shake.animateTo(-11f, tween(45))
            }
            shake.animateTo(0f, tween(40))
            delay(600)
            wrong = false
        } else {
            shake.snapTo(0f)
        }
    }

    fun unlock() {
        desk.play(UiSound.Open)
        wrong = false
        entry = ""
        setupError = null
        desk.overlay = Overlay.None
        desk.bridge?.onUnlocked()
    }

    fun verify(candidate: String) {
        if (candidate == s.lockPin) {
            unlock()
        } else {
            desk.play(UiSound.Error)
            wrong = true
            entry = ""
        }
    }

    fun append(digit: Char) {
        if (entry.length >= s.lockPin.length) return
        wrong = false
        val next = (entry + digit).take(s.lockPin.length)
        entry = next
        if (next.length == s.lockPin.length) verify(next)
    }

    fun submit() {
        if (s.lockPin.isEmpty()) return
        if (entry == s.lockPin) unlock()
        else if (entry.isNotEmpty()) {
            desk.play(UiSound.Error)
            wrong = true
            entry = ""
        }
    }

    BoxWithConstraints(
        modifier.fillMaxSize()
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val digit = when (e.key) {
                    Key.Zero, Key.NumPad0 -> '0'
                    Key.One, Key.NumPad1 -> '1'
                    Key.Two, Key.NumPad2 -> '2'
                    Key.Three, Key.NumPad3 -> '3'
                    Key.Four, Key.NumPad4 -> '4'
                    Key.Five, Key.NumPad5 -> '5'
                    Key.Six, Key.NumPad6 -> '6'
                    Key.Seven, Key.NumPad7 -> '7'
                    Key.Eight, Key.NumPad8 -> '8'
                    Key.Nine, Key.NumPad9 -> '9'
                    else -> null
                }
                when {
                    !requiresPin && !needsPasscode && (e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.Spacebar || e.key == Key.Escape) -> { unlock(); true }
                    digit != null && requiresPin -> { append(digit); true }
                    e.key == Key.Backspace && requiresPin -> { entry = entry.dropLast(1); true }
                    e.key == Key.Enter || e.key == Key.NumPadEnter -> if (requiresPin) { submit(); true } else false
                    else -> false
                }
            }
            .testTag("lock-screen"),
    ) {
        val compact = maxHeight < 520.dp

        // Blurred desktop behind the full-screen glass pane, darkened so white text stays crisp.
        GlassSurface(Modifier.fillMaxSize(), cornerRadius = 0.dp, material = GlassMaterial.Regular, drawRim = false) {}
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x59000000), Color(0x2E000000), Color(0x80000000)))))

        // ---------------- Date and clock (macOS puts them at the top centre)
        val timeSize = minOf(maxWidth.value * 0.165f, maxHeight.value * 0.13f).coerceIn(34f, 100f).sp
        val clockShadow = Shadow(Color(0x55000000), offset = androidx.compose.ui.geometry.Offset(0f, 2f), blurRadius = 14f)
        Column(
            Modifier.align(Alignment.TopCenter)
                .padding(top = if (compact) 22.dp else 54.dp)
                .graphicsLayer { alpha = appear; translationY = (1f - appear) * -26f },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DeskText(
                SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date(now)),
                Desk.type.title.copy(fontSize = if (compact) 15.sp else 19.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp, shadow = clockShadow),
                color = Color.White.copy(alpha = 0.94f),
            )
            DeskText(
                SimpleDateFormat(if (s.clock24h) "HH:mm" else "h:mm", Locale.getDefault()).format(Date(now)),
                Desk.type.largeTitle.copy(fontSize = timeSize, fontWeight = FontWeight.SemiBold, letterSpacing = (-2.5).sp, shadow = clockShadow),
                color = Color.White.copy(alpha = 0.97f),
                modifier = Modifier.padding(top = if (compact) 0.dp else 2.dp),
            )
        }

        // ---------------- User avatar, name and unlock controls
        Column(
            Modifier.align(Alignment.Center)
                .padding(top = if (compact) 12.dp else 64.dp)
                .widthIn(max = 440.dp).padding(horizontal = 16.dp)
                .graphicsLayer { alpha = appear; translationY = (1f - appear) * 22f },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // On very short (landscape) screens the passcode keypad needs the room, so the avatar is omitted.
            if (!(compact && requiresPin)) {
                Box(
                    Modifier.size(if (compact) 52.dp else 66.dp).clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(avatar.first), Color(avatar.second))))
                        .border(1.2.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    DeskText(
                        LocalAccount.initials(s.accountName.ifBlank { s.userName }, s.accountEmail),
                        Desk.type.headline.copy(fontSize = if (compact) 18.sp else 23.sp, fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                    )
                }
                DeskText(
                    s.accountName.ifBlank { s.userName },
                    Desk.type.title.copy(fontWeight = FontWeight.SemiBold, shadow = clockShadow),
                    color = Color.White,
                    modifier = Modifier.padding(top = 8.dp, bottom = if (requiresPin) 2.dp else 0.dp),
                )
                if (s.accountCreated && !compact) {
                    DeskText(
                        s.accountEmail, Desk.type.caption, color = Color.White.copy(alpha = 0.62f),
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }

            when {
                requiresPin -> {
                    Spacer(Modifier.height(if (compact) 10.dp else 16.dp))
                    PasswordField(
                        value = entry,
                        length = s.lockPin.length,
                        shake = shake.value,
                        focus = fieldFocus,
                        onValue = { raw ->
                            val digits = raw.filter(Char::isDigit).take(s.lockPin.length)
                            if (digits != entry) {
                                wrong = false
                                entry = digits
                                if (digits.length == s.lockPin.length) verify(digits)
                            }
                        },
                        onSubmit = { submit() },
                    )
                    DeskText(
                        if (wrong) "Wrong passcode — try again" else "Enter your passcode",
                        Desk.type.caption.copy(shadow = clockShadow),
                        color = if (wrong) Color(0xFFFFB4AB) else Color.White.copy(alpha = 0.76f),
                        modifier = Modifier.padding(top = 7.dp, bottom = 8.dp),
                    )
                    GlassSurface(
                        Modifier.graphicsLayer { translationX = shake.value }.testTag("lock-keypad"),
                        cornerRadius = 20.dp, material = GlassMaterial.Menu, elevation = 16.dp,
                    ) {
                        Column(
                            Modifier.padding(if (compact) 8.dp else 10.dp),
                            verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            listOf("123", "456", "789").forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 6.dp, Alignment.CenterHorizontally)) {
                                    row.forEach { d -> KeypadKey(d.toString(), compact = compact) { append(d) } }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 6.dp, Alignment.CenterHorizontally)) {
                                KeypadKey("", enabled = false, compact = compact) {}
                                KeypadKey("0", compact = compact) { append('0') }
                                KeypadKey("", glyph = Glyph.Close, compact = compact) { entry = entry.dropLast(1) }
                            }
                        }
                    }
                }
                needsPasscode -> {
                    Spacer(Modifier.height(10.dp))
                    PasscodeSetup(
                        name = s.accountName.ifBlank { s.userName },
                        newPin = newPin, onNewPin = { newPin = it.filter(Char::isDigit).take(8) },
                        confirmPin = confirmPin, onConfirmPin = { confirmPin = it.filter(Char::isDigit).take(8) },
                        error = setupError,
                        onSet = {
                            when {
                                newPin.length !in 4..8 -> setupError = "Use 4–8 digits."
                                newPin != confirmPin -> setupError = "The passcodes don't match."
                                else -> {
                                    desk.updateSettings { it.copy(lockPin = newPin) }
                                    unlock()
                                }
                            }
                        },
                    )
                }
                else -> {
                    Spacer(Modifier.height(if (compact) 12.dp else 18.dp))
                    GlassSurface(
                        Modifier
                            .desktopGestures(key = "unlock", onTap = { unlock() })
                            .testTag("unlock"),
                        cornerRadius = 20.dp, material = GlassMaterial.Clear, elevation = 8.dp,
                    ) {
                        Row(Modifier.padding(horizontal = 22.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            GlyphIcon(Glyph.Lock, Color.White, 14.dp)
                            Spacer(Modifier.size(8.dp))
                            DeskText("Tap to unlock", Desk.type.body.copy(fontWeight = FontWeight.Medium), color = Color.White)
                        }
                    }
                    DeskText(
                        "Touch ID or Enter Password",
                        Desk.type.caption.copy(shadow = clockShadow),
                        color = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }

        // ---------------- Footer
        if (!compact) DeskText(
            "Golden Gate Desktop · ${s.computerName}",
            Desk.type.small,
            color = Color.White.copy(alpha = 0.5f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp),
        )
    }
}

/** A glass password pill like the macOS login field, with a round arrow submit button. */
@Composable
private fun PasswordField(
    value: String,
    length: Int,
    shake: Float,
    focus: FocusRequester,
    onValue: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    Row(
        Modifier.width(if (length > 0) 236.dp else 220.dp).graphicsLayer { translationX = shake }
            .clip(RoundedCornerShape(13.dp))
            .background(Color.White.copy(alpha = 0.16f))
            .border(0.8.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(13.dp))
            .padding(start = 14.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).height(34.dp), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) DeskText("Enter Password", Desk.type.body, color = Color.White.copy(alpha = 0.6f))
            BasicTextField(
                value = value,
                onValueChange = onValue,
                singleLine = true,
                textStyle = Desk.type.body.copy(color = Color.White, letterSpacing = 2.sp, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(Color.White),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("lock-password"),
            )
        }
        Box(
            Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.24f))
                .desktopGestures(key = "lock-submit", onTap = onSubmit)
                .testTag("lock-submit"),
            contentAlignment = Alignment.Center,
        ) { GlyphIcon(Glyph.ChevronRight, Color.White, 14.dp, weight = 2.3f) }
    }
}

@Composable
private fun PasscodeSetup(
    name: String,
    newPin: String, onNewPin: (String) -> Unit,
    confirmPin: String, onConfirmPin: (String) -> Unit,
    error: String?,
    onSet: () -> Unit,
) {
    GlassSurface(
        Modifier.widthIn(max = 300.dp).testTag("lock-passcode-setup"),
        cornerRadius = 20.dp, material = GlassMaterial.Menu, elevation = 18.dp,
    ) {
        Column(
            Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DeskText("Protect your desktop", Desk.type.bodyStrong, color = Color.White)
            DeskText(
                "Choose a 4–8 digit passcode for $name.",
                Desk.type.small, color = Color.White.copy(alpha = 0.72f),
            )
            DeskTextField(
                newPin, onNewPin,
                Modifier.fillMaxWidth().testTag("passcode-new"),
                placeholder = "Passcode", glyph = Glyph.Lock, password = true,
            )
            DeskTextField(
                confirmPin, onConfirmPin,
                Modifier.fillMaxWidth().testTag("passcode-confirm"),
                placeholder = "Confirm passcode", glyph = Glyph.Lock, password = true,
            )
            error?.let { DeskText(it, Desk.type.small, color = Color(0xFFFFB4AB)) }
            PushButton("Set Passcode", onSet, primary = true)
        }
    }
}

@Composable
private fun KeypadKey(label: String, glyph: Glyph? = null, enabled: Boolean = true, compact: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(width = if (compact) 62.dp else 70.dp, height = if (compact) 36.dp else 42.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(Color.White.copy(alpha = if (enabled) 0.15f else 0.04f))
            .then(if (enabled) Modifier.desktopGestures(key = "key-$label", onTap = onClick) else Modifier)
            .testTag("lock-key-${label.ifEmpty { glyph?.name ?: "blank" }}"),
        contentAlignment = Alignment.Center,
    ) {
        if (glyph != null) GlyphIcon(glyph, Color.White.copy(alpha = 0.9f), 15.dp, weight = 2f)
        else if (label.isNotEmpty()) DeskText(label, Desk.type.title.copy(fontWeight = FontWeight.Medium), color = Color.White)
    }
}
