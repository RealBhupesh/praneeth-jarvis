package app.visionjar.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private fun glyph(path: String) = ImageVector.Builder(
    defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).apply {
    addPath(
        pathData = PathParser().parsePathString(path).toNodes(),
        stroke = SolidColor(Color.White), strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    )
}.build()

object Glyph {
    val Home = glyph("M3 10L12 3L21 10V20H15V14H9V20H3Z")
    val Schedule = glyph("M4 5H20Q21 5 21 6V20Q21 21 20 21H4Q3 21 3 20V6Q3 5 4 5ZM3 10H21M7 3V7M17 3V7M7 14H9M14 14H16M7 17H9")
    val Tasks = glyph("M18 11V20H3V5H13M8 11L11 14L21 4")
    val Insights = glyph("M4 20V14M10 20V9M16 20V12M22 20V4M3 9L9 4L15 7L19 3")
    val Water = glyph("M12 2C9 7 5 11 5 15A7 7 0 0 0 19 15C19 11 15 7 12 2ZM9 15Q9 18 12 18")
    val Time = glyph("M12 3L14.5 9.5L21 12L14.5 14.5L12 21L9.5 14.5L3 12L9.5 9.5ZM19 2V6M17 4H21")
    val Voice = glyph("M3 10V14M7.5 6V18M12 3V21M16.5 8V16M21 10V14")
    val Mic = glyph("M9 5A3 3 0 0 1 15 5V12A3 3 0 0 1 9 12ZM5 11A7 7 0 0 0 19 11M12 18V22M9 22H15")
    val Routine = glyph("M3 11V9Q3 6 6 6H20M16 2L20 6L16 10M21 13V15Q21 18 18 18H4M8 14L4 18L8 22")
    val Clock = glyph("M12 3A9 9 0 1 0 12 21A9 9 0 1 0 12 3M12 7V12L16 14")
    val Bolt = glyph("M14 2L4 14H11L10 22L20 10H13Z")
    val Plus = glyph("M5 12H19M12 5V19")
    val Back = glyph("M20 12H4M11 5L4 12L11 19")
    val Right = glyph("M9 5L16 12L9 19")
    val Left = glyph("M15 5L8 12L15 19")
    val Down = glyph("M6 9L12 15L18 9")
    val Close = glyph("M6 6L18 18M6 18L18 6")
    val Check = glyph("M4 12L10 18L20 6")
    val Trash = glyph("M3 6H21M9 6V3H15V6M5 6L6 21H18L19 6M10 10V17M14 10V17")
    val Edit = glyph("M4 16L17 3L21 7L8 20L3 21ZM14 6L18 10")
    val Settings = glyph("M3 6H8M12 6H21M3 18H12M16 18H21M3 12H15M19 12H21M8 4H12V8H8ZM15 10H19V14H15ZM12 16H16V20H12Z")
    val Bell = glyph("M4 17H20L18 14V9A6 6 0 0 0 6 9V14ZM10 20Q12 23 14 20M12 3V2")
    val Skip = glyph("M5 4L17 12L5 20ZM19 4V20")
    val Pause = glyph("M8 5V19M16 5V19")
    val Send = glyph("M4 4L22 12L4 20L7 12ZM7 12H21")
    val Save = glyph("M4 15V20H20V15M12 3V15M7 10L12 15L17 10")
    val Restore = glyph("M4 15V20H20V15M12 15V3M7 8L12 3L17 8")
}
