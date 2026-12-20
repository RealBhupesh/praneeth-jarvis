package app.visionjar.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A vector mark kept independent of the launcher mask and of device density. */
@Composable
fun VisionMark(modifier: Modifier = Modifier) {
    Canvas(modifier.aspectRatio(1f)) {
        val r = size.minDimension
        fun shard(vararg points: Pair<Float, Float>, color: Color) {
            val path = Path()
            points.forEachIndexed { i, (x, y) ->
                if (i == 0) path.moveTo(x * r, y * r) else path.lineTo(x * r, y * r)
            }
            path.close()
            drawPath(path, color)
        }
        drawCircle(Brush.radialGradient(listOf(Cyan.copy(.22f), Color.Transparent)))
        shard(.02f to .14f, .23f to .14f, .5f to .62f, .77f to .14f, .98f to .14f,
            .5f to .96f, color = Cyan)
        shard(.34f to .14f, .66f to .14f, .5f to .43f, color = Ice)
    }
}

@Composable
fun Wordmark(large: Boolean = false) {
    Text("VISIONJAR", color = Ice, fontFamily = Display,
        fontSize = if (large) 39.sp else 22.sp, letterSpacing = if (large) 5.sp else 2.sp)
}

/** Light fades out before the text, leaving the centre readable even at zero progress. */
@Composable
fun HudRing(
    progress: Float, modifier: Modifier = Modifier, color: Color = Cyan, detailed: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val level by animateFloatAsState(progress.coerceIn(0f, 1f), tween(650), label = "Completion")
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            if (detailed) reactor(level, color) else smallGauge(level, color)
        }
        content()
    }
}

private fun DrawScope.smallGauge(level: Float, color: Color) {
    val r = size.minDimension / 2
    val w = r * .115f
    drawCircle(color.copy(.17f), r - w, style = Stroke(w))
    if (level > 0f) drawArc(color, -90f, 360f * level, false, Offset(w, w),
        Size((r - w) * 2, (r - w) * 2), style = Stroke(w, cap = StrokeCap.Round))
}

private fun DrawScope.reactor(level: Float, color: Color) {
    val r = size.minDimension / 2
    fun point(scale: Float, degrees: Float): Offset {
        val radians = degrees * PI / 180
        return center + Offset(cos(radians).toFloat(), sin(radians).toFloat()) * (r * scale)
    }
    fun arc(scale: Float, from: Float, sweep: Float, weight: Float, ink: Color, round: Boolean = false) {
        val span = r * scale
        drawArc(ink, from, sweep, false, center - Offset(span, span), Size(span * 2, span * 2),
            style = Stroke(weight * r, cap = if (round) StrokeCap.Round else StrokeCap.Butt))
    }
    drawCircle(Brush.radialGradient(
        0f to Color(0xFF06111E), .48f to Color(0xFF09182A), .7f to color.copy(.22f),
        .82f to color.copy(.08f), 1f to Color.Transparent, radius = r,
    ))
    // Outer azimuth scale and open bezel.
    repeat(120) { i ->
        val major = i % 10 == 0
        val angle = i * 3f
        drawLine(color.copy(if (major) .93f else .39f), point(.899f, angle),
            point(if (major) .968f else .933f, angle), if (major) r * .017f else r * .008f)
    }
    repeat(4) { i ->
        val start = i * 90f
        arc(.988f, start + 11, 34f, .008f, color.copy(.55f))
        arc(.988f, start + 45, 23f, .008f, color.copy(.14f))
        arc(.872f, start + 3, 84f, .011f, color.copy(.48f))
        arc(.866f, start + 12, 16f, .021f, color.copy(.73f))
        arc(.866f, start + 62, 16f, .021f, color.copy(.73f))
        arc(.637f, start + 9, 72f, .009f, color.copy(.58f))
        arc(.594f, start + 27, 36f, .006f, color.copy(.30f))
    }
    // Luminous segmented track. The actual length of the arc represents the score.
    val sweep = 360 * level
    arc(.766f, 0f, 360f, .077f, Color(0xFF11293D))
    if (sweep > 0f) {
        arc(.766f, -90f, sweep, .20f, color.copy(.06f))
        arc(.766f, -90f, sweep, .142f, color.copy(.16f))
        arc(.766f, -90f, sweep, .08f, color)
        arc(.79f, -90f, sweep, .014f, Ice.copy(.8f))
    }
    repeat(48) { i ->
        val angle = 7.5f * i
        drawLine(Night, point(.723f, angle), point(.81f, angle + 1.5f), .011f * r)
    }
    arc(.698f, 0f, 360f, .009f, color.copy(.36f))
    val tip = point(.766f, sweep - 90)
    drawCircle(Brush.radialGradient(listOf(Ice.copy(.95f), color.copy(.46f), Color.Transparent),
        center = tip, radius = r * .155f), radius = r * .155f, center = tip)
    drawCircle(Ice, r * .032f, tip)
}

/** Fine lines behind the main instrument. They have no hit targets or interactive meaning. */
fun Modifier.gridGlow() = drawBehind {
    val w = size.width
    val h = size.height
    drawRect(Brush.radialGradient(listOf(Cyan.copy(.125f), Blue.copy(.05f), Color.Transparent), center, h * .85f))
    val step = 18.dp.toPx()
    for (i in 0..(w / step).toInt()) {
        val x = center.x + (i - (w / step).toInt() / 2) * step
        drawLine(Cyan.copy(.044f), Offset(x, 0f), Offset(x, h))
    }
    for (i in 0..(h / step).toInt()) {
        val y = center.y + (i - (h / step).toInt() / 2) * step
        drawLine(Cyan.copy(.044f), Offset(0f, y), Offset(w, y))
    }
    for (direction in listOf(-1f, 1f)) {
        val a = center + Offset(direction * h * .48f, 0f)
        val b = a + Offset(direction * 8.dp.toPx(), 0f)
        val c = b + Offset(direction * 7.dp.toPx(), -7.dp.toPx())
        drawLine(Cyan.copy(.58f), a, b, 1.dp.toPx())
        drawLine(Cyan.copy(.58f), b, c, 1.dp.toPx())
        drawLine(Cyan.copy(.42f), c, Offset(center.x + direction * w * .46f, c.y), 1.dp.toPx())
        drawCircle(Cyan, 1.8.dp.toPx(), a)
    }
}
