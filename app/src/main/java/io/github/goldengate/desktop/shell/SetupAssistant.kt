package io.github.goldengate.desktop.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.goldengate.desktop.core.AppIds
import io.github.goldengate.desktop.core.Appearance
import io.github.goldengate.desktop.core.DockPosition
import io.github.goldengate.desktop.core.LocalAccount
import io.github.goldengate.desktop.glass.Accent
import io.github.goldengate.desktop.glass.Desk
import io.github.goldengate.desktop.glass.DeskColors
import io.github.goldengate.desktop.ui.DeskSlider
import io.github.goldengate.desktop.ui.DeskText
import io.github.goldengate.desktop.ui.DeskTextField
import io.github.goldengate.desktop.ui.Glyph
import io.github.goldengate.desktop.ui.GlyphIcon
import io.github.goldengate.desktop.ui.LocalDesktop
import io.github.goldengate.desktop.ui.PushButton
import io.github.goldengate.desktop.ui.SegmentedControl
import io.github.goldengate.desktop.ui.desktopGestures
import kotlinx.coroutines.delay

/**
 * First-run Setup Assistant, modelled on macOS Setup Assistant: a full-screen gradient canvas,
 * a large "Hello" welcome, then clean panes with a bottom bar for Back / Continue.
 * Everything it changes applies to the live desktop immediately.
 */
@Composable
fun SetupAssistant(modifier: Modifier = Modifier) {
    val desk = LocalDesktop.current
    val s = desk.settings
    val c = Desk.colors
    var step by remember { mutableIntStateOf(desk.setupStartStep.coerceIn(0, setupTitles.lastIndex)) }
    var name by remember { mutableStateOf(if (s.userName == "Guest") "" else s.userName) }
    var computer by remember { mutableStateOf(s.computerName) }
    var pin by remember { mutableStateOf(s.lockPin) }
    var email by remember { mutableStateOf(s.accountEmail) }
    var password by remember { mutableStateOf("") }
    var avatar by remember { mutableIntStateOf(s.accountAvatar) }
    var accountError by remember { mutableStateOf<String?>(null) }
    var isDefaultHome by remember { mutableStateOf(desk.bridge?.isDefaultLauncher() == true) }
    var shown by remember { mutableStateOf(false) }
    val appear by animateFloatAsState(
        if (shown) 1f else 0f,
        spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "setupAppear",
    )
    LaunchedEffect(Unit) { shown = true }

    fun validateAccount(): Boolean {
        val e = email.trim()
        when {
            e.isEmpty() && password.isEmpty() -> { accountError = null; return true }
            e.isEmpty() -> { accountError = "Enter the email address for your account, or leave both fields empty to skip."; return false }
            !LocalAccount.isValidEmail(e) -> { accountError = "That doesn't look like an email address — try name@example.com."; return false }
            password.isEmpty() && !(s.accountCreated && e.equals(s.accountEmail, true)) -> {
                accountError = "Choose a password with at least ${LocalAccount.MIN_PASSWORD_LENGTH} characters."; return false
            }
            password.isNotEmpty() && password.length < LocalAccount.MIN_PASSWORD_LENGTH -> {
                accountError = "Use at least ${LocalAccount.MIN_PASSWORD_LENGTH} characters for your password."; return false
            }
        }
        accountError = null
        return true
    }

    fun saveIdentity() {
        val trimmedEmail = email.trim().lowercase()
        val sameEmail = s.accountCreated && trimmedEmail == s.accountEmail
        val salt = if (sameEmail && s.accountSalt.isNotBlank()) s.accountSalt else LocalAccount.newSalt()
        val hash = when {
            trimmedEmail.isEmpty() -> s.accountHash
            password.isNotEmpty() -> LocalAccount.hash(password, salt)
            sameEmail -> s.accountHash
            else -> s.accountHash
        }
        desk.updateSettings {
            it.copy(
                userName = name.trim().ifBlank { "Guest" }.take(24),
                computerName = computer.trim().ifBlank { "Android Desktop" }.take(32),
                lockPin = pin.filter { ch -> ch.isDigit() }.take(8),
                accountName = if (trimmedEmail.isEmpty()) it.accountName
                else name.trim().ifBlank { trimmedEmail.substringBefore('@') }.take(48),
                accountEmail = if (trimmedEmail.isEmpty()) it.accountEmail else trimmedEmail,
                accountSalt = if (trimmedEmail.isEmpty()) it.accountSalt else salt,
                accountHash = hash,
                accountAvatar = avatar,
            )
        }
    }

    fun finish() {
        if (!validateAccount()) { step = 2; return }
        saveIdentity()
        desk.updateSettings { it.copy(setupComplete = true) }
        desk.showSetupAssistant = false
        desk.setupStartStep = 0
        desk.play(io.github.goldengate.desktop.audio.UiSound.Open)
        desk.notify(
            AppIds.HELP, "You're all set",
            "Your desktop is ready. Press ⌘Space for Spotlight, or drag the Dock's inner edge to resize it.",
        )
    }

    val backdrop = if (c.dark) {
        Brush.linearGradient(listOf(Color(0xFF060A1A), Color(0xFF131A3C), Color(0xFF2B2160)))
    } else {
        Brush.linearGradient(listOf(Color(0xFFF5F7FE), Color(0xFFDCE6FB), Color(0xFFC6D2F4)))
    }

    BoxWithConstraints(
        modifier.fillMaxSize()
            .background(backdrop)
            .desktopGestures(key = "setup-scrim", onTap = {})
            .testTag("setup-assistant"),
    ) {
        // Soft colour washes behind the content, like the Setup Assistant's wallpaper.
        Box(
            Modifier.size(520.dp).align(Alignment.TopStart).padding(top = 10.dp)
                .background(Brush.radialGradient(listOf(c.accent.copy(alpha = 0.30f), Color.Transparent)), CircleShape),
        )
        Box(
            Modifier.size(520.dp).align(Alignment.BottomEnd).padding(bottom = 10.dp)
                .background(Brush.radialGradient(listOf(Color(0x66FF9A3C), Color.Transparent)), CircleShape),
        )
        Box(
            Modifier.size(380.dp).align(Alignment.BottomStart).padding(bottom = 40.dp)
                .background(Brush.radialGradient(listOf(Color(0x556A5CFF), Color.Transparent)), CircleShape),
        )

        val narrow = maxWidth < 560.dp
        val mini = maxHeight < 520.dp
        Column(
            Modifier.fillMaxSize()
                .padding(horizontal = if (narrow) 20.dp else 48.dp, vertical = if (mini) 14.dp else 26.dp)
                .graphicsLayer { alpha = appear },
        ) {
            // ---------------- Top bar
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFFF2A65A), Color(0xFFD9567A), Color(0xFF3A2C7A)))),
                    contentAlignment = Alignment.Center,
                ) { GlyphIcon(Glyph.Emblem, Color.White, 23.dp, weight = 1.9f) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    DeskText("Setup Assistant", Desk.type.bodyStrong.copy(fontWeight = FontWeight.SemiBold))
                    DeskText(setupTitles[step], Desk.type.small, color = c.secondaryText)
                }
                DeskText("Step ${step + 1} of ${setupTitles.size}", Desk.type.small, color = c.tertiaryText)
            }

            // ---------------- Step content
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(top = if (narrow || mini) 16.dp else 36.dp, bottom = 14.dp)
                        .testTag("setup-card"),
                ) {
                    AnimatedContent(
                        targetState = step,
                        transitionSpec = {
                            val direction = if (targetState >= initialState) 1 else -1
                            (fadeIn(tween(240)) + slideInHorizontally(tween(300)) { it / 8 * direction }) togetherWith
                                (fadeOut(tween(110)) + slideOutHorizontally(tween(240)) { -it / 8 * direction })
                        },
                        label = "setup-step",
                    ) { current ->
                        Column(Modifier.fillMaxWidth()) {
                            when (current) {
                                0 -> WelcomeStep()
                                1 -> AppearanceStep(desk)
                                2 -> AccountStep(
                                    name = name, onName = { name = it.take(48) },
                                    email = email, onEmail = { email = it.trim().take(120); accountError = null },
                                    password = password, onPassword = { password = it.take(64); accountError = null },
                                    avatar = avatar, onAvatar = { avatar = it },
                                    computer = computer, onComputer = { computer = it.take(32) },
                                    signedInEmail = if (s.accountCreated) s.accountEmail else "",
                                    error = accountError,
                                )
                                else -> LockAndHomeStep(
                                    pin = pin,
                                    onPinChange = { pin = it.filter { ch -> ch.isDigit() }.take(8) },
                                    isDefaultHome = isDefaultHome,
                                    askDefaultHome = {
                                        isDefaultHome = desk.bridge?.isDefaultLauncher() == true
                                        desk.bridge?.requestDefaultLauncher { granted ->
                                            isDefaultHome = granted || desk.bridge?.isDefaultLauncher() == true
                                            if (!granted) desk.bridge?.toastFallback("Allow Golden Gate Desktop as your Home app in Android Settings")
                                        }
                                    },
                                    openHomeSettings = { desk.bridge?.openHomeSettings() },
                                )
                            }
                        }
                    }
                }
            }

            // ---------------- Bottom bar: Back · progress dots · Continue
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (step > 0) PushButton("Back", { step-- })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(setupTitles.size) { i ->
                        Box(
                            Modifier.size(if (i == step) 8.dp else 6.dp).clip(CircleShape)
                                .background(if (i == step) c.accent else c.tertiaryText.copy(alpha = 0.35f)),
                        )
                    }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    if (step < setupTitles.lastIndex) PushButton(
                        "Continue",
                        { if (step != 2 || validateAccount()) step++ },
                        primary = true,
                    ) else PushButton("Finish", { finish() }, primary = true)
                }
            }
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                DeskText(
                    "Skip for now",
                    Desk.type.small,
                    color = c.tertiaryText,
                    modifier = Modifier.desktopGestures(key = "setup-skip", onTap = { finish() }).testTag("setup-skip").padding(4.dp),
                )
            }
        }
    }
}

private val setupTitles = listOf("Welcome", "Make it yours", "Your account", "Lock screen & Home")

@Composable
private fun cardColor(c: DeskColors): Color = if (c.dark) Color.White.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.66f)

@Composable
private fun WelcomeStep() {
    val desk = LocalDesktop.current
    val c = Desk.colors
    val greetings = listOf("Hello", "Bonjour", "Hola", "こんにちは", "Hallo", "Ciao", "안녕하세요", "Olá", "Привет", "Hello")
    var gi by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        if (!desk.settings.reduceMotion) {
            while (true) {
                delay(1500)
                gi = (gi + 1) % greetings.size
            }
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(104.dp), contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = gi,
                transitionSpec = { fadeIn(tween(420)) togetherWith fadeOut(tween(280)) },
                label = "hello-greeting",
            ) { i ->
                DeskText(
                    greetings[i],
                    Desk.type.largeTitle.copy(
                        fontSize = 68.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.6).sp, textAlign = TextAlign.Center,
                    ),
                    color = c.text,
                )
            }
        }
        DeskText(
            "Welcome to Golden Gate Desktop",
            Desk.type.headline.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
            color = c.text,
        )
        DeskText(
            "A desktop for Android. Set it up in a few quick steps.",
            Desk.type.body.copy(textAlign = TextAlign.Center), color = c.secondaryText,
            modifier = Modifier.padding(top = 6.dp).widthIn(max = 480.dp),
        )
        Spacer(Modifier.height(18.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(cardColor(c)).border(0.6.dp, c.separator, RoundedCornerShape(14.dp))
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            listOf(
                Glyph.Dock to "A glass Dock on any edge — drag its inner edge to resize it.",
                Glyph.Grid to "Windows, Spaces and Mission Control, with mouse, keyboard and controller support.",
                Glyph.Globe to "Safari with tabs, private windows, a Reading List and downloads that land in Downloads.",
                Glyph.Lock to "A Liquid Glass lock screen with an optional passcode.",
            ).forEach { (glyph, text) ->
                Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(30.dp).clip(RoundedCornerShape(8.dp))
                            .background(Brush.linearGradient(listOf(c.accent, c.accent.copy(alpha = 0.72f)))),
                        contentAlignment = Alignment.Center,
                    ) { GlyphIcon(glyph, Color.White, 17.dp) }
                    Spacer(Modifier.width(12.dp))
                    DeskText(text, Desk.type.body, color = c.text, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** A tiny desktop mock-up for the Light / Dark / Auto appearance cards. */
@Composable
private fun MiniDesktop(mode: Appearance, selected: Boolean, accent: Color) {
    val shape = RoundedCornerShape(9.dp)
    val lightBg = Brush.linearGradient(listOf(Color(0xFFF9C58B), Color(0xFFF28DB2), Color(0xFF8F7BE8)))
    val darkBg = Brush.linearGradient(listOf(Color(0xFF1A1B3D), Color(0xFF3B2A6E), Color(0xFF8A3D86)))
    Box(
        Modifier.fillMaxWidth().aspectRatio(1.5f).clip(shape)
            .border(if (selected) 2.5.dp else 0.8.dp, if (selected) accent else Desk.colors.separator, shape),
    ) {
        when (mode) {
            Appearance.Light -> Box(Modifier.fillMaxSize().background(lightBg))
            Appearance.Dark -> Box(Modifier.fillMaxSize().background(darkBg))
            Appearance.Auto -> Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxSize().background(lightBg))
                Box(Modifier.weight(1f).fillMaxSize().background(darkBg))
            }
        }
        // Miniature menu bar, window and Dock.
        val barTint = if (mode == Appearance.Dark) Color.White.copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.18f)
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(5.dp).background(barTint))
        val winTint = if (mode == Appearance.Light) Color.White.copy(alpha = 0.94f) else Color(0xFF1D1D22).copy(alpha = 0.94f)
        Box(
            Modifier.align(Alignment.Center).fillMaxWidth(0.62f).fillMaxSize(0.52f).clip(RoundedCornerShape(3.dp))
                .background(winTint),
        ) {
            Row(Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
                listOf(Color(0xFFFF5F57), Color(0xFFFEBC2E), Color(0xFF28C840)).forEach { dot ->
                    Box(Modifier.size(3.dp).clip(CircleShape).background(dot))
                }
            }
        }
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).fillMaxWidth(0.42f).height(6.dp)
                .clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.55f)),
        )
        if (selected) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(4.dp).size(16.dp).clip(CircleShape).background(accent),
                contentAlignment = Alignment.Center,
            ) { GlyphIcon(Glyph.Check, Color.White, 10.dp, weight = 2.6f) }
        }
    }
}

@Composable
private fun AppearanceStep(desk: io.github.goldengate.desktop.core.DesktopController) {
    val s = desk.settings
    val c = Desk.colors
    DeskText(
        "Choose Your Look",
        Desk.type.largeTitle.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    )
    DeskText(
        "Pick light or dark appearance, an accent colour and how clear Liquid Glass should be. " +
            "Changes apply to the desktop right away.",
        Desk.type.body, color = c.secondaryText, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(Appearance.Light to "Light", Appearance.Dark to "Dark", Appearance.Auto to "Auto").forEach { (a, label) ->
            Column(
                Modifier.weight(1f)
                    .desktopGestures(key = "sa-ap-$a", onTap = { desk.updateSettings { it.copy(appearance = a) } })
                    .testTag("setup-appearance-$label"),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MiniDesktop(a, s.appearance == a, c.accent)
                DeskText(label, Desk.type.caption.copy(fontWeight = if (s.appearance == a) FontWeight.SemiBold else FontWeight.Normal), modifier = Modifier.padding(top = 5.dp))
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardColor(c))
            .border(0.6.dp, c.separator, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        DeskText("Accent Colour", Desk.type.bodyStrong.copy(fontWeight = FontWeight.SemiBold))
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            Accent.entries.forEachIndexed { i, a ->
                Box(
                    Modifier.size(24.dp).clip(CircleShape).background(if (c.dark) a.dark else a.light)
                        .border(if (s.accent == i) 2.5.dp else 0.dp, if (s.accent == i) c.text.copy(alpha = 0.75f) else Color.Transparent, CircleShape)
                        .desktopGestures(key = "sa-accent-$i", onTap = { desk.updateSettings { it.copy(accent = i) } }),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                DeskText("Liquid Glass", Desk.type.bodyStrong.copy(fontWeight = FontWeight.SemiBold))
                DeskText("Clear shows more of what's behind glass; Tinted is more opaque.", Desk.type.small, color = c.secondaryText)
            }
            Spacer(Modifier.width(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                DeskText("Clear", Desk.type.small, color = c.secondaryText)
                Spacer(Modifier.width(8.dp))
                DeskSlider(s.glassTint, { v -> desk.updateSettings { it.copy(glassTint = v) } }, Modifier.width(150.dp), height = 18.dp)
                Spacer(Modifier.width(8.dp))
                DeskText("Tinted", Desk.type.small, color = c.secondaryText)
            }
        }
        Spacer(Modifier.height(12.dp))
        DeskText("Dock", Desk.type.bodyStrong.copy(fontWeight = FontWeight.SemiBold))
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SegmentedControl(listOf("Left", "Bottom", "Right"), when (s.dockPosition) { DockPosition.Left -> 0; DockPosition.Bottom -> 1; DockPosition.Right -> 2 }, { i ->
                desk.updateSettings { it.copy(dockPosition = listOf(DockPosition.Left, DockPosition.Bottom, DockPosition.Right)[i]) }
            })
            Spacer(Modifier.width(14.dp))
            DeskText("Size", Desk.type.small, color = c.secondaryText)
            Spacer(Modifier.width(8.dp))
            DeskSlider(
                ((s.dockIconSize - 32f) / 48f).coerceIn(0f, 1f),
                { v -> desk.updateSettings { it.copy(dockIconSize = 32f + v * 48f) } },
                Modifier.weight(1f).widthIn(max = 180.dp), height = 18.dp,
            )
        }
    }
    DeskText(
        "Tip: after setup, drag the Dock's inner edge in any position to resize it, or use System Settings ▸ Desktop & Dock.",
        Desk.type.small, color = c.tertiaryText, modifier = Modifier.padding(top = 10.dp),
    )
}

@Composable
private fun AccountStep(
    name: String, onName: (String) -> Unit,
    email: String, onEmail: (String) -> Unit,
    password: String, onPassword: (String) -> Unit,
    avatar: Int, onAvatar: (Int) -> Unit,
    computer: String, onComputer: (String) -> Unit,
    signedInEmail: String,
    error: String?,
) {
    val c = Desk.colors
    val gradient = LocalAccount.gradient(avatar)
    DeskText(
        if (signedInEmail.isBlank()) "Create a Computer Account" else "Your Account",
        Desk.type.largeTitle.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    )
    DeskText(
        if (signedInEmail.isBlank())
            "Your account personalises the lock screen and menu bar. It's created on this device only — " +
                "the password is salted and hashed, and nothing is uploaded anywhere."
        else "Signed in as $signedInEmail. Change any detail below to update your account.",
        Desk.type.body, color = c.secondaryText,
        modifier = Modifier.padding(top = 4.dp, bottom = 14.dp).widthIn(max = 520.dp),
    )
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardColor(c))
            .border(0.6.dp, c.separator, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(62.dp).clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(gradient.first), Color(gradient.second))))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                DeskText(
                    LocalAccount.initials(name, email),
                    Desk.type.title.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column {
                DeskText("Picture", Desk.type.caption, color = c.secondaryText)
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LocalAccount.avatarGradients.forEachIndexed { i, pair ->
                        val selected = avatar == i
                        Box(
                            Modifier.size(20.dp).clip(CircleShape)
                                .background(Brush.linearGradient(listOf(Color(pair.first), Color(pair.second))))
                                .border(
                                    if (selected) 2.dp else 0.dp,
                                    if (selected) c.text.copy(alpha = 0.8f) else Color.Transparent,
                                    CircleShape,
                                )
                                .desktopGestures(key = "sa-avatar-$i", onTap = { onAvatar(i) })
                                .testTag("setup-avatar-$i"),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                DeskText("Full name", Desk.type.caption, color = c.secondaryText, modifier = Modifier.padding(bottom = 4.dp))
                DeskTextField(name, onName, Modifier.fillMaxWidth().testTag("setup-name"), placeholder = "Alex Rivera")
            }
            Column(Modifier.weight(1f)) {
                DeskText("Computer name", Desk.type.caption, color = c.secondaryText, modifier = Modifier.padding(bottom = 4.dp))
                DeskTextField(computer, onComputer, Modifier.fillMaxWidth().testTag("setup-computer"), placeholder = "Android Desktop")
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth()) {
            DeskText("Email", Desk.type.caption, color = c.secondaryText, modifier = Modifier.padding(bottom = 4.dp))
            DeskTextField(email, onEmail, Modifier.fillMaxWidth().testTag("setup-email"), placeholder = "you@example.com")
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth()) {
            DeskText("Password", Desk.type.caption, color = c.secondaryText, modifier = Modifier.padding(bottom = 4.dp))
            DeskTextField(
                password, onPassword, Modifier.fillMaxWidth().testTag("setup-password"),
                placeholder = if (signedInEmail.isBlank()) "At least ${LocalAccount.MIN_PASSWORD_LENGTH} characters"
                else "Leave empty to keep the current password",
                password = true,
            )
        }
        if (error != null) {
            DeskText(
                error, Desk.type.small, color = Color(0xFFFF6961),
                modifier = Modifier.padding(top = 8.dp).testTag("setup-account-error"),
            )
        }
    }
    DeskText(
        "Leave the email and password empty to use the desktop as a guest. You can create an account later in System Settings.",
        Desk.type.small, color = c.tertiaryText, modifier = Modifier.padding(top = 10.dp).widthIn(max = 520.dp),
    )
}

@Composable
private fun LockAndHomeStep(
    pin: String,
    onPinChange: (String) -> Unit,
    isDefaultHome: Boolean,
    askDefaultHome: () -> Unit,
    openHomeSettings: () -> Unit,
) {
    val c = Desk.colors
    DeskText(
        "Lock Screen & Home",
        Desk.type.largeTitle.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    )
    DeskText(
        "Optionally protect the lock screen with a 4–8 digit passcode, then choose how you start your desktop.",
        Desk.type.body, color = c.secondaryText, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp).widthIn(max = 520.dp),
    )
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cardColor(c))
            .border(0.6.dp, c.separator, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        DeskText("Passcode", Desk.type.bodyStrong.copy(fontWeight = FontWeight.SemiBold))
        DeskText("Leave it blank to unlock with a tap.", Desk.type.caption, color = c.secondaryText, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
        DeskTextField(pin, onPinChange, Modifier.widthIn(max = 240.dp).fillMaxWidth().testTag("setup-pin"), placeholder = "No passcode", glyph = Glyph.Lock)
        Spacer(Modifier.height(18.dp))
        DeskText("Home Screen", Desk.type.bodyStrong.copy(fontWeight = FontWeight.SemiBold))
        DeskText(
            if (isDefaultHome) "Golden Gate Desktop is currently your default Home app."
            else "You can use Golden Gate Desktop instead of One UI Home as your Home app (default launcher). Android will ask you to confirm.",
            Desk.type.caption, color = c.secondaryText, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp).widthIn(max = 500.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PushButton(if (isDefaultHome) "Change Home App…" else "Set as Default Home App", askDefaultHome, primary = !isDefaultHome, glyph = Glyph.House)
            PushButton("Android Home Settings…", openHomeSettings)
        }
    }
    DeskText(
        "To go back to One UI Home later, open Android Settings ▸ Apps ▸ Default apps ▸ Home app.",
        Desk.type.small, color = c.tertiaryText, modifier = Modifier.padding(top = 10.dp).widthIn(max = 500.dp),
    )
}
