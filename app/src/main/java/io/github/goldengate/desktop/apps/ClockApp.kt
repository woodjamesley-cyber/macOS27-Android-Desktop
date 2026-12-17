package io.github.goldengate.desktop.apps

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.goldengate.desktop.core.AppIds
import io.github.goldengate.desktop.core.DeskWindow
import io.github.goldengate.desktop.core.entries
import io.github.goldengate.desktop.core.menu
import io.github.goldengate.desktop.glass.Desk
import io.github.goldengate.desktop.shell.WindowScaffold
import io.github.goldengate.desktop.ui.DeskSwitch
import io.github.goldengate.desktop.ui.DeskText
import io.github.goldengate.desktop.ui.Glyph
import io.github.goldengate.desktop.ui.GlyphIcon
import io.github.goldengate.desktop.ui.HSeparator
import io.github.goldengate.desktop.ui.LocalDesktop
import io.github.goldengate.desktop.ui.PushButton
import io.github.goldengate.desktop.ui.SegmentedControl
import io.github.goldengate.desktop.ui.SidebarHeader
import io.github.goldengate.desktop.ui.SidebarItem
import io.github.goldengate.desktop.ui.ToolbarButton
import io.github.goldengate.desktop.ui.desktopGestures
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

private val cityZones = listOf(
    "Cupertino" to "America/Los_Angeles", "New York" to "America/New_York", "London" to "Europe/London",
    "Paris" to "Europe/Paris", "Berlin" to "Europe/Berlin", "Dubai" to "Asia/Dubai", "Mumbai" to "Asia/Kolkata",
    "Singapore" to "Asia/Singapore", "Tokyo" to "Asia/Tokyo", "Sydney" to "Australia/Sydney",
    "São Paulo" to "America/Sao_Paulo", "Mexico City" to "America/Mexico_City", "Honolulu" to "Pacific/Honolulu",
    "Reykjavík" to "Atlantic/Reykjavik", "Cairo" to "Africa/Cairo", "Seoul" to "Asia/Seoul",
)

private data class Alarm(val hour: Int, val minute: Int, val enabled: Boolean)

private fun parseAlarms(raw: String?): List<Alarm> = raw.orEmpty().split(',').mapNotNull { part ->
    val p = part.split(':')
    val h = p.getOrNull(0)?.toIntOrNull()
    val m = p.getOrNull(1)?.toIntOrNull()
    if (h != null && m != null) Alarm(h.coerceIn(0, 23), m.coerceIn(0, 59), p.getOrNull(2) == "1") else null
}

private fun encodeAlarms(list: List<Alarm>): String =
    list.joinToString(",") { "${it.hour}:${it.minute}:${if (it.enabled) 1 else 0}" }

private fun formatAlarm(a: Alarm, h24: Boolean): String =
    if (h24) String.format(Locale.US, "%02d:%02d", a.hour, a.minute)
    else String.format(Locale.US, "%d:%02d %s", (a.hour + 11) % 12 + 1, a.minute, if (a.hour < 12) "AM" else "PM")

fun formatStopwatch(ms: Long): String {
    val cs = (ms / 10) % 100; val s = (ms / 1000) % 60; val m = ms / 60_000
    return String.format(Locale.US, "%02d:%02d.%02d", m, s, cs)
}

fun formatTimer(ms: Long): String {
    val total = (ms + 999) / 1000
    val h = total / 3600; val m = (total / 60) % 60; val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%02d:%02d", m, s)
}

@Composable
fun ClockApp(win: DeskWindow) {
    val desk = LocalDesktop.current
    val arg = rememberWindowArgument(win)
    var tab by remember { mutableIntStateOf(0) }
    LaunchedEffect(arg) {
        when (arg) {
            "stopwatch" -> tab = 2
            "timer" -> tab = 3
            "alarm", "alarms" -> tab = 1
        }
    }
    val prefs = remember { desk.app.getSharedPreferences("clock", Context.MODE_PRIVATE) }
    val cities = remember { mutableStateListOf<String>().apply { addAll((prefs.getString("cities", null) ?: "Cupertino,New York,London,Tokyo").split(',').filter { n -> cityZones.any { it.first == n } }) } }
    fun saveCities() = prefs.edit().putString("cities", cities.joinToString(",")).apply()
    var alarms by remember { mutableStateOf(parseAlarms(prefs.getString("alarms", null))) }
    fun updateAlarms(list: List<Alarm>) {
        alarms = list
        prefs.edit().putString("alarms", encodeAlarms(list)).apply()
    }
    var addAnchor by remember { mutableStateOf(Offset.Zero) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(tab) { while (true) { now = System.currentTimeMillis(); delay(if (tab == 2) 33L else 250L) } }
    val titles = listOf("World Clock", "Alarms", "Stopwatch", "Timer")
    LaunchedEffect(tab) { win.title = titles[tab] }

    // Alarms ring once per minute while the Clock app is open.
    val lastAlarmStamp = remember { arrayOf("") }
    LaunchedEffect(now, alarms) {
        if (alarms.isEmpty()) return@LaunchedEffect
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val stamp = "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}-$minuteOfDay"
        val due = alarms.filter { it.enabled && it.hour * 60 + it.minute == minuteOfDay }
        if (due.isNotEmpty() && lastAlarmStamp[0] != stamp) {
            lastAlarmStamp[0] = stamp
            val h24 = desk.settings.clock24h
            due.forEach { desk.notify(AppIds.CLOCK, "Alarm", formatAlarm(it, h24)) }
        }
    }

    WindowMenus(win, listOf(menu("View") { titles.forEachIndexed { i, t -> item(t, checked = tab == i) { tab = i } } }))
    val narrow = win.w < 520f
    WindowScaffold(
        title = titles[tab],
        showTitle = !narrow,
        sidebarWidth = 190.dp,
        sidebar = {
            Column(Modifier.padding(top = 4.dp)) {
                SidebarHeader("Clock")
                val icons = listOf(
                    Glyph.Globe to Color(0xFF0A84FF),
                    Glyph.Alarm to Color(0xFFFF9F0A),
                    Glyph.Stopwatch to Color(0xFF5E5CE6),
                    Glyph.Timer to Color(0xFFFF9F0A),
                )
                titles.forEachIndexed { i, t ->
                    SidebarItem(
                        t, icons[i].first, icons[i].second, selected = tab == i, onClick = { tab = i },
                        modifier = Modifier.testTag("clock-tab-$i"), filledIcon = true,
                    )
                }
            }
        },
        toolbar = {
            if (narrow) SegmentedControl(titles, tab, { tab = it }, Modifier.testTag("clock-tabs"))
            if (tab == 0) {
                Spacer(Modifier.width(8.dp))
                ToolbarButton(Glyph.Plus, {
                    desk.showContextMenu(addAnchor, entries {
                        cityZones.filter { it.first !in cities }.forEach { (n, _) -> item(n) { cities.add(n); saveCities() } }
                    })
                }, Modifier.onGloballyPositioned { addAnchor = it.positionInRoot() + Offset(0f, it.size.height.toFloat()) }, description = "Add City")
            }
        },
    ) {
        when (tab) {
            0 -> WorldClocks(now, cities, onRemove = { cities.remove(it); saveCities() })
            1 -> AlarmsView(alarms, onChange = { updateAlarms(it) })
            2 -> StopwatchView(now)
            else -> TimerView(now)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorldClocks(now: Long, cities: List<String>, onRemove: (String) -> Unit) {
    val desk = LocalDesktop.current
    val c = Desk.colors
    val localOffset = TimeZone.getDefault().getOffset(now)
    FlowRow(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("world-clocks"),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        cities.forEach { name ->
            val tz = TimeZone.getTimeZone(cityZones.first { it.first == name }.second)
            val cal = Calendar.getInstance(tz).apply { timeInMillis = now }
            val h = cal.get(Calendar.HOUR_OF_DAY); val m = cal.get(Calendar.MINUTE); val s = cal.get(Calendar.SECOND)
            val diffH = (tz.getOffset(now) - localOffset) / 3_600_000f
            val night = h < 6 || h >= 19
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(130.dp).desktopGestures(key = name, onSecondary = { at ->
                    desk.showContextMenu(at, entries { item("Remove $name", destructive = true) { onRemove(name) } })
                }),
            ) {
                Canvas(Modifier.size(108.dp)) { drawClockFace(h, m, s, night) }
                Spacer(Modifier.height(6.dp))
                DeskText(name, Desk.type.bodyStrong, maxLines = 1)
                val rel = when { diffH == 0f -> "Same time"; diffH > 0 -> "+${fmtH(diffH)} hrs"; else -> "${fmtH(diffH)} hrs" }
                val dayRel = run {
                    val here = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.DAY_OF_YEAR)
                    when (cal.get(Calendar.DAY_OF_YEAR) - here) { 0 -> "Today"; 1, -364, -365 -> "Tomorrow"; else -> "Yesterday" }
                }
                DeskText("$dayRel, $rel", Desk.type.small, color = c.secondaryText, maxLines = 1)
                DeskText(
                    String.format(Locale.US, if (desk.settings.clock24h) "%02d:%02d" else "%d:%02d", if (desk.settings.clock24h) h else (if (h % 12 == 0) 12 else h % 12), m) +
                        if (desk.settings.clock24h) "" else if (h < 12) " AM" else " PM",
                    Desk.type.caption.copy(fontWeight = FontWeight.Medium), color = c.secondaryText,
                )
            }
        }
    }
}

private fun fmtH(v: Float) = if (v == v.toInt().toFloat()) v.toInt().toString() else String.format(Locale.US, "%.1f", v)

private fun DrawScope.drawClockFace(h: Int, m: Int, s: Int, night: Boolean) {
    val r = size.minDimension / 2
    val faceTop = if (night) Color(0xFF3A3A3C) else Color(0xFFFFFFFF)
    val faceBottom = if (night) Color(0xFF151517) else Color(0xFFE7E8EC)
    val ink = if (night) Color.White else Color(0xFF1C1C1E)
    drawCircle(Color.Black.copy(alpha = 0.20f), r * 0.98f, center + Offset(0f, 3.dp.toPx()))
    // Metallic bezel with a glass face inset.
    drawCircle(Brush.verticalGradient(listOf(Color(0xFFDADCE2), Color(0xFF8A8D95))), r)
    drawCircle(Brush.radialGradient(listOf(faceTop, faceBottom), center = center, radius = r * 1.05f), r * 0.93f)
    for (i in 0 until 60) {
        val major = i % 5 == 0
        rotate(i * 6f) {
            drawLine(
                ink.copy(alpha = if (major) 0.9f else 0.30f),
                Offset(center.x, center.y - r * (if (major) 0.90f else 0.92f)),
                Offset(center.x, center.y - r * (if (major) 0.80f else 0.87f)),
                strokeWidth = if (major) r * 0.045f else r * 0.016f, cap = StrokeCap.Round,
            )
        }
    }
    rotate((h % 12) * 30f + m * 0.5f) { drawLine(ink, center, Offset(center.x, center.y - r * 0.48f), strokeWidth = r * 0.075f, cap = StrokeCap.Round) }
    rotate(m * 6f + s * 0.1f) { drawLine(ink, center, Offset(center.x, center.y - r * 0.72f), strokeWidth = r * 0.052f, cap = StrokeCap.Round) }
    rotate(s * 6f) { drawLine(Color(0xFFFF9F0A), Offset(center.x, center.y + r * 0.14f), Offset(center.x, center.y - r * 0.82f), strokeWidth = r * 0.022f, cap = StrokeCap.Round) }
    drawCircle(Color(0xFFFF9F0A), r * 0.055f)
    drawCircle(ink, r * 0.03f)
}

@Composable
private fun AlarmsView(alarms: List<Alarm>, onChange: (List<Alarm>) -> Unit) {
    val desk = LocalDesktop.current
    val c = Desk.colors
    val h24 = desk.settings.clock24h
    var hour by remember { mutableIntStateOf(7) }
    var minute by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 460.dp).fillMaxWidth()) {
            if (alarms.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    GlyphIcon(Glyph.Alarm, c.tertiaryText, 40.dp)
                    Spacer(Modifier.height(8.dp))
                    DeskText("No Alarms", Desk.type.title, color = c.secondaryText)
                    DeskText("Set an alarm below. It rings while Clock is open.", Desk.type.caption, color = c.tertiaryText, modifier = Modifier.padding(top = 4.dp))
                }
            }
            alarms.forEachIndexed { i, a ->
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        DeskText(
                            formatAlarm(a, h24),
                            Desk.type.largeTitle.copy(fontSize = 31.sp, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum"),
                            color = if (a.enabled) c.text else c.tertiaryText,
                        )
                        DeskText("Alarm · Every Day", Desk.type.caption, color = c.secondaryText)
                    }
                    ToolbarButton(Glyph.Trash, { onChange(alarms.filterIndexed { j, _ -> j != i }) }, description = "Delete Alarm")
                    Spacer(Modifier.width(4.dp))
                    DeskSwitch(a.enabled, { on -> onChange(alarms.mapIndexed { j, x -> if (j == i) x.copy(enabled = on) else x }) })
                }
                HSeparator()
            }
            Spacer(Modifier.height(18.dp))
            DeskText("Add Alarm", Desk.type.bodyStrong)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                AlarmTimeField(hour, 0..23, 1) { hour = it }
                DeskText(":", Desk.type.title, modifier = Modifier.padding(horizontal = 2.dp))
                AlarmTimeField(minute, 0..55, 5) { minute = it }
                Spacer(Modifier.weight(1f))
                PushButton("Add Alarm", { onChange(alarms + Alarm(hour, minute, true)) }, Modifier.testTag("alarm-add"), primary = true)
            }
        }
    }
}

@Composable
private fun AlarmTimeField(value: Int, range: IntRange, step: Int, onChange: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        ToolbarButton(Glyph.ChevronUp, { onChange(if (value + step > range.last) range.first else value + step) }, description = "Increase")
        DeskText(
            String.format(Locale.US, "%02d", value),
            Desk.type.title.copy(fontSize = 22.sp, fontFeatureSettings = "tnum"),
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        ToolbarButton(Glyph.ChevronDown, { onChange(if (value - step < range.first) range.last else value - step) }, description = "Decrease")
    }
}

@Composable
private fun StopwatchView(now: Long) {
    val t = LocalDesktop.current.timers
    val c = Desk.colors
    val running = t.stopwatchRunning
    val green = if (c.dark) Color(0xFF30D158) else Color(0xFF1E9E45)
    val red = Color(0xFFFF453A)
    Column(Modifier.fillMaxSize().padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(8.dp))
        DeskText(
            formatStopwatch(t.stopwatchElapsed(now)),
            Desk.type.largeTitle.copy(fontSize = 62.sp, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum"),
            modifier = Modifier.testTag("stopwatch-display"),
        )
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(44.dp), verticalAlignment = Alignment.CenterVertically) {
            StopwatchButton(
                label = if (running) "Lap" else "Reset",
                enabled = running || t.stopwatchAccum > 0,
                bg = c.controlFillPressed, fg = c.text,
                onClick = { t.lapOrReset() },
            )
            StopwatchButton(
                label = if (running) "Stop" else "Start",
                enabled = true,
                bg = if (running) red.copy(alpha = if (c.dark) 0.24f else 0.15f) else green.copy(alpha = if (c.dark) 0.22f else 0.15f),
                fg = if (running) red else green,
                modifier = Modifier.testTag("stopwatch-toggle"),
                onClick = { t.toggleStopwatch() },
            )
        }
        Spacer(Modifier.height(18.dp))
        HSeparator()
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            val laps = t.laps
            val diffs = laps.mapIndexed { i, v -> v - (laps.getOrNull(i + 1) ?: 0L) }
            val best = diffs.minOrNull(); val worst = diffs.maxOrNull()
            diffs.forEachIndexed { i, d ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    DeskText(
                        "Lap ${laps.size - i}", Desk.type.body, modifier = Modifier.weight(1f),
                        color = if (diffs.size > 1 && d == best) Color(0xFF32D74B) else if (diffs.size > 1 && d == worst) Color(0xFFFF453A) else c.text,
                    )
                    DeskText(formatStopwatch(d), Desk.type.mono.copy(fontFeatureSettings = "tnum"))
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = 22.dp).height(0.5.dp).background(c.separator))
            }
        }
    }
}

@Composable
private fun StopwatchButton(
    label: String, enabled: Boolean, bg: Color, fg: Color, onClick: () -> Unit, modifier: Modifier = Modifier,
) {
    Box(
        modifier.size(76.dp).clip(CircleShape)
            .background(bg.copy(alpha = if (enabled) bg.alpha else bg.alpha * 0.45f))
            .border(1.5.dp, fg.copy(alpha = if (enabled) 0.26f else 0.10f), CircleShape)
            .desktopGestures(key = label, onTap = { if (enabled) onClick() }),
        contentAlignment = Alignment.Center,
    ) {
        DeskText(label, Desk.type.title.copy(fontWeight = FontWeight.Medium), color = if (enabled) fg else fg.copy(alpha = 0.35f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimerView(now: Long) {
    val t = LocalDesktop.current.timers
    val c = Desk.colors
    var minutes by remember { mutableIntStateOf(5) }
    var seconds by remember { mutableIntStateOf(0) }
    val active = t.timerRunning || t.timerPausedRemaining > 0
    val digits = Desk.type.largeTitle.copy(fontSize = 42.sp, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum")
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        if (active) {
            val rem = t.remaining(now)
            val frac = if (t.timerTotal > 0) rem / t.timerTotal.toFloat() else 0f
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(206.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val inset = 7.dp.toPx()
                    drawCircle(c.controlFillPressed, size.minDimension / 2 - inset, style = Stroke(7.dp.toPx()))
                    drawArc(
                        Color(0xFFFF9F0A), -90f, 360f * frac, false,
                        topLeft = Offset(inset, inset),
                        size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2),
                        style = Stroke(7.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
                DeskText(formatTimer(rem), digits, modifier = Modifier.testTag("timer-display"))
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PushButton("Cancel", { t.cancelTimer() })
                PushButton(if (t.timerRunning) "Pause" else "Resume", { if (t.timerRunning) t.pauseTimer() else t.resumeTimer() }, primary = true)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Stepper("min", minutes, 0..180) { minutes = it }
                DeskText(":", Desk.type.largeTitle, modifier = Modifier.padding(horizontal = 10.dp))
                Stepper("sec", seconds, 0..59, step = 5) { seconds = it }
            }
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 3, 5, 10, 15, 30).forEach { p -> PushButton("${p} min", { minutes = p; seconds = 0 }) }
            }
            Spacer(Modifier.height(16.dp))
            PushButton("Start", { val ms = (minutes * 60L + seconds) * 1000L; if (ms > 0) t.startTimer(ms) }, Modifier.testTag("timer-start"), primary = true, enabled = minutes + seconds > 0)
            DeskText(
                "You'll get a notification when the timer ends (while Golden Gate Desktop is running).",
                Desk.type.small.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), color = c.secondaryText,
                modifier = Modifier.padding(top = 10.dp, start = 12.dp, end = 12.dp),
            )
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, range: IntRange, step: Int = 1, onChange: (Int) -> Unit) {
    val c = Desk.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        ToolbarButton(Glyph.ChevronUp, { onChange((value + step).coerceAtMost(range.last)) }, description = "More $label")
        Box(Modifier.clip(RoundedCornerShape(12.dp)).background(c.controlFill).padding(horizontal = 16.dp, vertical = 6.dp)) {
            DeskText(
                String.format(Locale.US, "%02d", value),
                Desk.type.largeTitle.copy(fontSize = 40.sp, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum"),
            )
        }
        ToolbarButton(Glyph.ChevronDown, { onChange((value - step).coerceAtLeast(range.first)) }, description = "Less $label")
        DeskText(label, Desk.type.small, color = c.secondaryText)
    }
}
