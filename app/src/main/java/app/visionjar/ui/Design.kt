package app.visionjar.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.visionjar.R

val Night = Color(0xFF070C12)
val Panel = Color(0xFF101C28)
val Line = Color(0xFF223546)
val Ice = Color(0xFFEDF9FF)
val Muted = Color(0xFF98AEC1)
val Cyan = Color(0xFF58EEFF)
val Aqua = Color(0xFF58EABE)
val Lilac = Color(0xFFC4ACFF)
val Blue = Color(0xFF82BEFF)
val Amber = Color(0xFFFFC174)
val Coral = Color(0xFFFF948D)
val Display = FontFamily(Font(R.font.rajdhani_semibold))
val Corners = RoundedCornerShape(20.dp)

val Palette = darkColorScheme(
    primary = Cyan, onPrimary = Night, secondary = Blue, tertiary = Lilac,
    background = Night, onBackground = Ice, surface = Panel, onSurface = Ice,
    surfaceVariant = Line, onSurfaceVariant = Muted, outline = Line, outlineVariant = Line,
    surfaceContainer = Panel, surfaceContainerHigh = Color(0xFF142231),
    primaryContainer = Color(0xFF11434F), onPrimaryContainer = Cyan,
    secondaryContainer = Color(0xFF173644), onSecondaryContainer = Cyan,
    error = Coral,
)

@Composable
fun Heading(text: String, size: Int = 23, color: Color = Ice, modifier: Modifier = Modifier) {
    Text(text, modifier, color = color, fontFamily = Display, fontSize = size.sp,
        lineHeight = (size + 3).sp, letterSpacing = 0.4.sp)
}

@Composable
fun Label(text: String, color: Color = Muted, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
        lineHeight = 15.sp, letterSpacing = 1.1.sp)
}

@Composable
fun Body(text: String, color: Color = Muted, modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE) {
    Text(text, modifier, color = color, fontSize = 14.sp, lineHeight = 20.sp,
        maxLines = lines, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier, color: Color = Ice, lines: Int = Int.MAX_VALUE) {
    Text(text, modifier, color = color, fontSize = 16.sp, lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold, maxLines = lines, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Glass(
    modifier: Modifier = Modifier, accent: Color = Cyan, glow: Boolean = false,
    onClick: (() -> Unit)? = null, padding: Int = 16, content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().clip(Corners)
            .background(Brush.linearGradient(listOf(if (glow) accent.copy(0.12f) else Panel, Color(0xFF0C151F))))
            .border(1.dp, Brush.linearGradient(listOf(if (glow) accent.copy(0.46f) else Line, Line.copy(0.55f), accent.copy(0.15f))), Corners)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(padding.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
fun ActionIcon(icon: ImageVector, label: String, tint: Color = Ice, filled: Boolean = false, onClick: () -> Unit) {
    IconButton(onClick, modifier = Modifier.size(48.dp)) {
        Box(Modifier.size(40.dp).then(if (filled) Modifier.background(tint.copy(0.09f), CircleShape)
            .border(1.dp, tint.copy(0.18f), CircleShape) else Modifier), contentAlignment = Alignment.Center) {
            Icon(icon, label, Modifier.size(22.dp), tint)
        }
    }
}

@Composable
fun BadgeIcon(icon: ImageVector, color: Color, size: Int = 42) {
    Box(Modifier.size(size.dp).background(color.copy(0.10f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size((size * 0.53f).dp), color)
    }
}

@Composable
fun Primary(
    text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true,
    color: Color = Cyan, onClick: () -> Unit,
) {
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled,
        shape = RoundedCornerShape(15.dp), colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Night)) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
fun Link(text: String, color: Color = Cyan, onClick: () -> Unit) {
    TextButton(onClick, contentPadding = PaddingValues(horizontal = 5.dp)) {
        Text(text, color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun OptionRow(icon: ImageVector, title: String, detail: String = "", color: Color = Cyan, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        BadgeIcon(icon, color)
        Column(Modifier.weight(1f)) {
            Title(title)
            if (detail.isNotEmpty()) Body(detail)
        }
        Icon(Glyph.Right, null, Modifier.size(16.dp), Muted)
    }
}

@Composable
fun Section(name: String, action: String? = null, click: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically) {
        Heading(name, 21, modifier = Modifier.weight(1f))
        if (action != null) Link(action, onClick = click)
    }
}

@Composable
fun HudRing(
    progress: Float, modifier: Modifier = Modifier, color: Color = Cyan, detailed: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val level by animateFloatAsState(progress.coerceIn(0f, 1f), tween(650), label = "Completion")
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2
            val track = if (detailed) radius * .84f else radius * .91f
            val weight = if (detailed) radius * .075f else radius * .125f
            val origin = center - Offset(track, track)
            val extent = Size(track * 2, track * 2)
            if (detailed) {
                drawCircle(Brush.radialGradient(listOf(color.copy(.04f), color.copy(.10f), Color.Transparent), radius = radius))
                for (index in 0 until 72) rotate(index * 5f) {
                    val major = index % 6 == 0
                    drawLine(if (major) color else color.copy(.36f),
                        Offset(radius, 1f), Offset(radius, radius * (if (major) .082f else .042f)), if (major) 2.dp.toPx() else 1.dp.toPx())
                }
                drawCircle(color.copy(.22f), track - weight * 1.5f, style = Stroke(1.dp.toPx()))
            }
            drawCircle(color.copy(.14f), track, style = Stroke(weight))
            if (level > 0f) {
                drawArc(color.copy(.13f), -90f, level * 360f, false, origin, extent, style = Stroke(weight * 2, cap = StrokeCap.Round))
                drawArc(Brush.sweepGradient(listOf(color, Blue, color, color)), -90f, level * 360f,
                    false, origin, extent, style = Stroke(weight, cap = StrokeCap.Round))
            } else drawCircle(color, weight * .55f, center - Offset(0f, track))
        }
        content()
    }
}
