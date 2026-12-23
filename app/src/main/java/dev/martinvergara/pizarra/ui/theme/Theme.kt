package dev.martinvergara.pizarra.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import dev.martinvergara.pizarra.render.Contrast
import dev.martinvergara.pizarra.settings.AppSettings
import dev.martinvergara.pizarra.settings.CanvasTheme
import dev.martinvergara.pizarra.settings.Ink
import dev.martinvergara.pizarra.settings.Paper
import dev.martinvergara.pizarra.settings.ThemeMode

val supportsDynamicColor: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun AppSettings.isDark(): Boolean = when (themeMode) {
    ThemeMode.System -> isSystemInDarkTheme()
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
}

/** Whether drawings show on night paper. */
@Composable
fun AppSettings.isCanvasDark(): Boolean = when (canvasTheme) {
    CanvasTheme.FollowApp -> isDark()
    CanvasTheme.Light -> false
    CanvasTheme.Dark -> true
}

/** The interface color on [paper], always readable on it. */
@Composable
fun inkColor(ink: Ink, paper: Paper): Color {
    if (ink == Ink.System && supportsDynamicColor) {
        val context = LocalContext.current
        val configuration = LocalConfiguration.current
        return remember(context, configuration, paper) {
            val wallpaper = (if (paper.night) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).primary.toArgb()
            Color(Contrast.ensure(wallpaper, listOf(paper.background, paper.sheet, paper.bar), 4.5, paper.text))
        }
    }
    return Color(if (paper.night) ink.night else ink.day)
}

/** Paper and one ink as a Material color scheme, so dialogs, sheets and fields match. */
fun tintaScheme(paper: Paper, ink: Color): ColorScheme {
    fun mix(a: Int, b: Int, k: Double) = Color(Contrast.mix(a, b, k))
    val text = Color(paper.text)
    val muted = Color(paper.muted)
    val sheet = Color(paper.sheet)
    val tint = mix(paper.sheet, ink.toArgb(), 0.14)
    val base = if (paper.night) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = ink, onPrimary = Color(paper.onInk), primaryContainer = tint, onPrimaryContainer = text,
        inversePrimary = Color(paper.sheet),
        secondary = ink, onSecondary = Color(paper.onInk), secondaryContainer = tint, onSecondaryContainer = text,
        tertiary = ink, onTertiary = Color(paper.onInk), tertiaryContainer = tint, onTertiaryContainer = text,
        background = Color(paper.background), onBackground = text,
        surface = Color(paper.background), onSurface = text,
        surfaceVariant = Color(paper.line), onSurfaceVariant = muted, surfaceTint = ink,
        inverseSurface = text, inverseOnSurface = Color(paper.background),
        outline = muted, outlineVariant = Color(paper.line),
        surfaceBright = sheet, surfaceDim = Color(paper.background),
        surfaceContainerLowest = sheet, surfaceContainerLow = sheet, surfaceContainer = sheet,
        surfaceContainerHigh = Color(paper.bar), surfaceContainerHighest = mix(paper.bar, paper.text, 0.08),
    )
}

@Composable
fun InkvaultTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = settings.isDark()
    val paper = settings.paper(dark)
    val look = remember(paper, settings.pattern, settings.corners, dark) { TintaLook(paper, settings.pattern, settings.corners, dark) }
    val ink = inkColor(settings.ink, paper)
    val scheme = remember(paper, ink) { tintaScheme(paper, ink) }
    CompositionLocalProvider(LocalTinta provides look) {
        MaterialTheme(
            colorScheme = animateColorScheme(scheme),
            shapes = remember(settings.corners) { settings.corners.shapes() },
            typography = remember(settings.titles) { tintaTypography(settings.titles) },
            content = content,
        )
    }
}

/** Fades between color schemes when the theme or accent changes instead of snapping. */
@Composable
private fun animateColorScheme(target: ColorScheme): ColorScheme {
    @Composable
    fun Color.animated(): Color = animateColorAsState(this, tween(450), label = "scheme").value
    return target.copy(
        primary = target.primary.animated(),
        onPrimary = target.onPrimary.animated(),
        primaryContainer = target.primaryContainer.animated(),
        onPrimaryContainer = target.onPrimaryContainer.animated(),
        inversePrimary = target.inversePrimary.animated(),
        secondary = target.secondary.animated(),
        onSecondary = target.onSecondary.animated(),
        secondaryContainer = target.secondaryContainer.animated(),
        onSecondaryContainer = target.onSecondaryContainer.animated(),
        tertiary = target.tertiary.animated(),
        onTertiary = target.onTertiary.animated(),
        tertiaryContainer = target.tertiaryContainer.animated(),
        onTertiaryContainer = target.onTertiaryContainer.animated(),
        background = target.background.animated(),
        onBackground = target.onBackground.animated(),
        surface = target.surface.animated(),
        onSurface = target.onSurface.animated(),
        surfaceVariant = target.surfaceVariant.animated(),
        onSurfaceVariant = target.onSurfaceVariant.animated(),
        surfaceTint = target.surfaceTint.animated(),
        inverseSurface = target.inverseSurface.animated(),
        inverseOnSurface = target.inverseOnSurface.animated(),
        outline = target.outline.animated(),
        outlineVariant = target.outlineVariant.animated(),
        surfaceBright = target.surfaceBright.animated(),
        surfaceDim = target.surfaceDim.animated(),
        surfaceContainer = target.surfaceContainer.animated(),
        surfaceContainerHigh = target.surfaceContainerHigh.animated(),
        surfaceContainerHighest = target.surfaceContainerHighest.animated(),
        surfaceContainerLow = target.surfaceContainerLow.animated(),
        surfaceContainerLowest = target.surfaceContainerLowest.animated(),
    )
}
