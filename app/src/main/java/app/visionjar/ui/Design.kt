package app.visionjar.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.visionjar.R

val Night = Color(0xFF030810)
val Panel = Color(0xFF0C1B2C)
val Line = Color(0xFF203B52)
val Ice = Color(0xFFEDF9FF)
val Muted = Color(0xFFA1B8CF)
val Cyan = Color(0xFF45E9FF)
val Aqua = Color(0xFF54F1BE)
val Lilac = Color(0xFFCDA8FF)
val Blue = Color(0xFF72B7FF)
val Amber = Color(0xFFFFC174)
val Coral = Color(0xFFFF948D)
val Display = FontFamily(Font(R.font.rajdhani_semibold))
val Corners = RoundedCornerShape(18.dp)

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
    onClick: (() -> Unit)? = null, padding: Int = 16, spacing: Int = 10, content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().clip(Corners)
            .background(Brush.linearGradient(listOf(if (glow) accent.copy(0.12f) else Panel, Color(0xFF081422))))
            .border(1.dp, Brush.linearGradient(listOf(if (glow) accent.copy(0.62f) else Line, Line.copy(0.55f), accent.copy(0.26f))), Corners)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(padding.dp),
        verticalArrangement = Arrangement.spacedBy(spacing.dp),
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
        Text(text, fontWeight = FontWeight.Bold, fontSize = 15.sp, textAlign = TextAlign.Center,
            style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading))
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
