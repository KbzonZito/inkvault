package dev.martinvergara.pizarra.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring

/**
 * The app's springs, in one place so everything moves alike. Compose skips them by itself when
 * animations are off in the system.
 */
object Motion {
    /** Things that change size or place. */
    fun <T> move(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.86f, stiffness = 420f)

    /** The leading edge of the ink drop, and its tail that catches up. */
    fun <T> lead(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.9f, stiffness = 900f)
    fun <T> trail(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.9f, stiffness = 260f)

    /** Pens rising from the bar: a little bounce. */
    fun <T> rise(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.6f, stiffness = 420f)
}
