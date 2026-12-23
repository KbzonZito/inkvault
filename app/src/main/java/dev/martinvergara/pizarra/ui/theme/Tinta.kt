package dev.martinvergara.pizarra.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.settings.Corners
import dev.martinvergara.pizarra.settings.Paper
import dev.martinvergara.pizarra.settings.Pattern
import dev.martinvergara.pizarra.settings.Titles

/** What Material's theme has no place for: the paper, its pattern and the corners of sheets. */
@Immutable
data class TintaLook(
    val paper: Paper = Paper.White,
    val pattern: Pattern = Pattern.Dots,
    val corners: Corners = Corners.Soft,
    val dark: Boolean = false,
) {
    /** Drawings and papers. */
    val sheet = RoundedCornerShape(corners.sheet)
    /** Buttons, chips and segments. */
    val control = RoundedCornerShape(corners.control)
}

val LocalTinta = staticCompositionLocalOf { TintaLook() }

val Corners.sheet: Dp get() = when (this) { Corners.Straight -> 0.dp; Corners.Soft -> 6.dp; Corners.Round -> 18.dp }
val Corners.control: Dp get() = when (this) { Corners.Straight -> 4.dp; Corners.Soft -> 14.dp; Corners.Round -> 23.dp }

fun Corners.shapes() = when (this) {
    Corners.Straight -> Shapes(RoundedCornerShape(2.dp), RoundedCornerShape(4.dp), RoundedCornerShape(4.dp), RoundedCornerShape(6.dp), RoundedCornerShape(8.dp))
    Corners.Soft -> Shapes(RoundedCornerShape(6.dp), RoundedCornerShape(10.dp), RoundedCornerShape(14.dp), RoundedCornerShape(20.dp), RoundedCornerShape(28.dp))
    Corners.Round -> Shapes(RoundedCornerShape(8.dp), RoundedCornerShape(14.dp), RoundedCornerShape(20.dp), RoundedCornerShape(28.dp), RoundedCornerShape(32.dp))
}

@OptIn(ExperimentalTextApi::class)
private fun hanken(weight: Int) = Font(R.font.hanken_grotesk, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

val Hanken = FontFamily(hanken(400), hanken(500), hanken(600), hanken(700))
val Handwriting = FontFamily(Font(R.font.excalifont))

fun tintaTypography(titles: Titles): Typography {
    val base = Typography()
    fun TextStyle.ui(weight: FontWeight? = null) = copy(fontFamily = Hanken, fontWeight = weight ?: fontWeight, letterSpacing = 0.em)
    val title = if (titles == Titles.Hand) TextStyle(fontFamily = Handwriting, fontSize = 42.sp, lineHeight = 48.sp)
    else TextStyle(fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-0.035).em)
    return Typography(
        displayLarge = title, displayMedium = title, displaySmall = title.copy(fontSize = 32.sp, lineHeight = 38.sp),
        headlineLarge = title.copy(fontSize = 32.sp, lineHeight = 38.sp),
        headlineMedium = title.copy(fontSize = 28.sp, lineHeight = 34.sp),
        headlineSmall = title.copy(fontSize = 24.sp, lineHeight = 30.sp),
        titleLarge = base.titleLarge.ui(FontWeight.SemiBold), titleMedium = base.titleMedium.ui(FontWeight.SemiBold), titleSmall = base.titleSmall.ui(FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.ui(), bodyMedium = base.bodyMedium.ui(), bodySmall = base.bodySmall.ui(),
        labelLarge = base.labelLarge.ui(FontWeight.Medium), labelMedium = base.labelMedium.ui(FontWeight.Medium), labelSmall = base.labelSmall.ui(FontWeight.Medium),
    )
}

/** The paper's print behind a sheet, spaced [step]. */
fun Modifier.paperPattern(pattern: Pattern, paper: Paper, step: Dp = 20.dp): Modifier =
    if (pattern == Pattern.Plain) this else drawBehind { drawPattern(pattern, Color(paper.line), Color(paper.dot), step.toPx()) }

fun DrawScope.drawPattern(pattern: Pattern, line: Color, dot: Color, step: Float) {
    val stroke = 1.dp.toPx()
    when (pattern) {
        Pattern.Plain -> {}
        Pattern.Dots -> {
            val r = (step / 16f).coerceIn(0.7f.dp.toPx(), 1.2f.dp.toPx())
            var y = step / 2
            while (y < size.height) {
                var x = step / 2
                while (x < size.width) { drawCircle(dot, r, Offset(x, y)); x += step }
                y += step
            }
        }
        Pattern.Grid, Pattern.Lines -> {
            var y = step
            while (y < size.height) { drawLine(line, Offset(0f, y), Offset(size.width, y), stroke); y += step }
            if (pattern == Pattern.Grid) {
                var x = step
                while (x < size.width) { drawLine(line, Offset(x, 0f), Offset(x, size.height), stroke); x += step }
            }
        }
    }
}
