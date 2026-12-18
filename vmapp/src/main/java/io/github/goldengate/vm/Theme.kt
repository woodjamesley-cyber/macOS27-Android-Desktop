package io.github.goldengate.vm

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object Palette {
    val Bg0 = Color(0xFF070B16)
    val Bg1 = Color(0xFF0F1830)
    val Card = Color(0xFF141D38)
    val CardHi = Color(0xFF1C294E)
    val Stroke = Color(0xFF2A3966)
    val Gold = Color(0xFFF5B942)
    val GoldDeep = Color(0xFFC9851B)
    val Teal = Color(0xFF4FD1C5)
    val Text = Color(0xFFF3F6FF)
    val Dim = Color(0xFF9AA8C7)
    val Danger = Color(0xFFFF6B6B)
    val Good = Color(0xFF58D68D)
    val BgBrush = Brush.verticalGradient(listOf(Bg0, Bg1, Bg0))
}

@Composable
fun GgButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
    compact: Boolean = false,
    selected: Boolean = false,
) {
    val bg = when {
        !enabled -> Palette.Card
        danger -> Color(0xFF4A1D27)
        primary -> Palette.Gold
        selected -> Color(0xFF2B3C6E)
        else -> Palette.CardHi
    }
    val fg = when {
        !enabled -> Palette.Dim.copy(alpha = 0.5f)
        danger -> Color(0xFFFFB3B3)
        primary -> Color(0xFF1A1204)
        selected -> Palette.Gold
        else -> Palette.Text
    }
    val borderColor = when {
        primary && enabled -> Palette.Gold
        selected -> Palette.Gold
        danger -> Color(0xFF7A3440)
        else -> Palette.Stroke
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(if (compact) 10.dp else 14.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(if (compact) 10.dp else 14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (compact) 12.dp else 18.dp, vertical = if (compact) 8.dp else 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.text.BasicText(
            text = text,
            style = TextStyle(
                color = fg,
                fontSize = if (compact) 13.sp else 15.sp,
                fontWeight = if (primary || selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
fun GgText(text: String, size: Int = 15, color: Color = Palette.Text, bold: Boolean = false, modifier: Modifier = Modifier) {
    androidx.compose.foundation.text.BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontSize = size.sp,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        ),
    )
}

@Composable
fun CardBox(
    modifier: Modifier = Modifier,
    color: Color = Palette.Card,
    padding: Dp = 16.dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(color)
            .border(1.dp, Palette.Stroke, RoundedCornerShape(18.dp))
            .padding(padding),
    ) { content() }
}

@Composable
fun Label(text: String) {
    GgText(text.uppercase(), size = 11, color = Palette.Dim, bold = true)
}

@Composable
fun GgInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0C1428))
            .border(1.dp, Palette.Stroke, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        if (value.isEmpty() && placeholder.isNotEmpty()) {
            GgText(placeholder, size = 15, color = Palette.Dim.copy(alpha = 0.6f))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            textStyle = TextStyle(color = Palette.Text, fontSize = 15.sp),
            cursorBrush = SolidColor(Palette.Gold),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun Stepper(
    value: String,
    onDec: () -> Unit,
    onInc: () -> Unit,
    modifier: Modifier = Modifier,
    canDec: Boolean = true,
    canInc: Boolean = true,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GgButton("−", onDec, compact = true, enabled = canDec)
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF0C1428))
                .border(1.dp, Palette.Stroke, RoundedCornerShape(10.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) { GgText(value, size = 14, bold = true) }
        GgButton("+", onInc, compact = true, enabled = canInc)
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    GgButton(text, onClick, modifier = modifier, compact = true, selected = selected)
}

@Composable
fun SectionTitle(text: String) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.padding(end = 8.dp).background(Palette.Gold, RoundedCornerShape(2.dp)).padding(horizontal = 2.dp, vertical = 7.dp)) { }
        GgText(text, size = 16, bold = true)
    }
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "%.0f KB".format(bytes / (1L shl 10).toDouble())
    else -> "$bytes B"
}

fun formatClock(seconds: Long): String {
    val m = seconds / 60
    val s = seconds % 60
    return "%02d:%02d".format(m, s)
}

@Composable
fun EmptyPad(padding: PaddingValues = PaddingValues(0.dp)) { Box(Modifier.padding(padding)) }
