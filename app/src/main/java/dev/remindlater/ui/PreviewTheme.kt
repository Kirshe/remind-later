package dev.remindlater.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.remindlater.R
import dev.remindlater.data.Place

@Immutable
internal data class PreviewColors(
    val canvas: Color, val surface: Color, val subtle: Color, val sheet: Color,
    val ink: Color, val muted: Color, val line: Color, val strongLine: Color,
    val primary: Color, val onPrimary: Color, val tint: Color, val onTint: Color,
    val amber: Color, val amberBackground: Color, val amberBorder: Color, val amberInk: Color,
    val danger: Color, val dangerTint: Color, val success: Color, val backdrop: Color,
    val snack: Color, val onSnack: Color, val snackAction: Color,
)

private val Light = PreviewColors(
    canvas = Color(0xFFF5F4F0), surface = Color.White, subtle = Color(0xFFEEEDE8), sheet = Color.White,
    ink = Color(0xFF171D1A), muted = Color(0xFF5A655F), line = Color(0x17171D1A), strongLine = Color(0x2E171D1A),
    primary = Color(0xFF1F5E48), onPrimary = Color.White, tint = Color(0xFFE4EFE9), onTint = Color(0xFF154534),
    amber = Color(0xFFB86E14), amberBackground = Color(0xFFFDF3E3), amberBorder = Color(0x4DB86E14), amberInk = Color(0xFF5A3609),
    danger = Color(0xFFB4342D), dangerTint = Color(0xFFFBEAE9), success = Color(0xFF25855A), backdrop = Color(0x7A111714),
    snack = Color(0xFF1A221E), onSnack = Color(0xFFF3F7F4), snackAction = Color(0xFF8EE0BE),
)
private val Dark = PreviewColors(
    canvas = Color(0xFF111613), surface = Color(0xFF19201C), subtle = Color(0xFF212A25), sheet = Color(0xFF1D2521),
    ink = Color(0xFFEEF3F0), muted = Color(0xFF93A199), line = Color(0x14EEF3F0), strongLine = Color(0x2EEEF3F0),
    primary = Color(0xFF7BC4A5), onPrimary = Color(0xFF0C1913), tint = Color(0x267BC4A5), onTint = Color(0xFFA8E0C7),
    amber = Color(0xFFF2B866), amberBackground = Color(0xFF2A2114), amberBorder = Color(0x52F2B866), amberInk = Color(0xFFF7D6A1),
    danger = Color(0xFFF08078), dangerTint = Color(0x24F08078), success = Color(0xFF5FD19D), backdrop = Color(0xA8000000),
    snack = Color(0xFFEEF3F0), onSnack = Color(0xFF121815), snackAction = Color(0xFF1A5B44),
)
internal val LocalPreviewColors = staticCompositionLocalOf { Light }

private fun PreviewColors.material(dark: Boolean): ColorScheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
    primary = primary, onPrimary = onPrimary, primaryContainer = tint, onPrimaryContainer = onTint,
    background = canvas, onBackground = ink, surface = surface, onSurface = ink,
    surfaceVariant = subtle, onSurfaceVariant = muted, surfaceContainer = sheet, outline = strongLine,
    outlineVariant = line, error = danger, errorContainer = dangerTint, onErrorContainer = danger, scrim = backdrop,
)
private val LightScheme = Light.material(false)
private val DarkScheme = Dark.material(true)

@OptIn(ExperimentalTextApi::class)
private val Jakarta = FontFamily((400..800 step 50).map { weight ->
    Font(R.font.plus_jakarta_sans, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
})

private fun type(size: Int, weight: Int, line: Int) = TextStyle(
    fontFamily = Jakarta, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp,
)

private val PreviewType = Typography(
    headlineSmall = type(24, 800, 29).copy(letterSpacing = (-0.72).sp),
    titleLarge = type(18, 750, 24).copy(letterSpacing = (-0.36).sp),
    titleMedium = type(14, 650, 19), titleSmall = type(13, 700, 18),
    bodyLarge = type(14, 500, 20), bodyMedium = type(13, 500, 19), bodySmall = type(12, 500, 17),
    labelLarge = type(13, 650, 18), labelMedium = type(12, 600, 16),
    labelSmall = type(11, 700, 15).copy(letterSpacing = 0.8.sp),
)

@Composable
internal fun PreviewTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(LocalPreviewColors provides if (dark) Dark else Light) {
        MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, typography = PreviewType, content = content)
    }
}

internal enum class PlaceKind(val value: String, val label: String, val icon: ImageVector) {
    Home("HOME", "Home", PreviewIcons.Home), Work("WORK", "Work", PreviewIcons.Work),
    Market("MARKET", "Market", PreviewIcons.Market), Other("OTHER", "Other", PreviewIcons.Pin),
}

internal val Place.kindInfo get() = PlaceKind.entries.firstOrNull { it.value == kind } ?: PlaceKind.Other

internal object PreviewIcons {
    private fun icon(name: String, path: String, width: Float = 1.9f) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
            pathData = PathParser().parsePathString(path).toNodes(), stroke = SolidColor(Color.Black),
            strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        ).build()

    val Close = icon("Close", "M6 6l12 12M18 6L6 18")
    val Plus = icon("Plus", "M12 5v14M5 12h14", 2.3f)
    val Check = icon("Check", "M5 12.5l4.5 4.5L19 7.5", 2.6f)
    val Bell = icon("Bell", "M18 8a6 6 0 1 0-12 0c0 7-3 8-3 8h18s-3-1-3-8M10 19a2 2 0 0 0 4 0")
    val Pin = icon("Pin", "M20 10c0 5-8 11-8 11S4 15 4 10a8 8 0 1 1 16 0ZM14.5 10a2.5 2.5 0 1 0-5 0 2.5 2.5 0 1 0 5 0")
    val Home = icon("Home", "M3 10.5 12 3l9 7.5M5.5 9.5V20h13V9.5")
    val Work = icon("Work", "M5 7h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2ZM9 7V5a2 2 0 0 1 2-2h2a2 2 0 0 1 2 2v2M3 13h18")
    val Market = icon("Market", "M6 8h12l1 12H5L6 8ZM9 8V6a3 3 0 0 1 6 0v2")
    val Wifi = icon("Wi-Fi", "M5 12.5a10 10 0 0 1 14 0M8.5 16a5.5 5.5 0 0 1 7 0M12 19.5h.01")
    val Locate = icon("Locate", "M19 12a7 7 0 1 0-14 0 7 7 0 1 0 14 0M14 12a2 2 0 1 0-4 0 2 2 0 1 0 4 0M12 2v3m0 14v3M2 12h3m14 0h3")
    val Chevron = icon("Chevron", "M9 6l6 6-6 6")
    val Trash = icon("Trash", "M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3")
    val Alert = icon("Alert", "M12 4 3 19h18L12 4ZM12 10v4m0 3h.01")
    val Repeat = icon("Repeat", "M17 2l4 4-4 4M3 11V9a3 3 0 0 1 3-3h15M7 22l-4-4 4-4M21 13v2a3 3 0 0 1-3 3H3")
}

@Composable
internal fun PreviewChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean? = null,
    dashed: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = LocalPreviewColors.current
    val active = selected == true
    val ink = (if (active) colors.onTint else colors.muted).let { if (enabled) it else it.copy(alpha = .55f) }
    val border = when {
        active -> Modifier.border(BorderStroke(1.25.dp, colors.primary), CircleShape)
        dashed -> Modifier.drawWithCache {
            val stroke = 1.dp.toPx()
            val inset = stroke / 2
            val style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
            onDrawBehind {
                drawRoundRect(colors.strongLine, Offset(inset, inset), Size(size.width - stroke, size.height - stroke), CornerRadius(size.height / 2), style = style)
            }
        }
        else -> Modifier.border(BorderStroke(1.dp, colors.line), CircleShape)
    }
    val action = if (selected == null) Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    else Modifier.selectable(selected, enabled = enabled, role = Role.Button, onClick = onClick)
    Row(
        modifier.heightIn(min = 34.dp).clip(CircleShape).background(
            if (active) colors.tint else if (dashed) Color.Transparent else colors.surface,
        ).then(border).then(action).padding(horizontal = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(it, null, Modifier.size(14.dp), tint = ink) }
        Text(text, color = ink, style = MaterialTheme.typography.labelMedium)
    }
}
