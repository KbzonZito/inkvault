package dev.martinvergara.pizarra.render

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** WCAG contrast between opaque ARGB colors. Pure math, so unit tests can check every palette. */
object Contrast {
    fun luminance(argb: Int): Double {
        fun ch(shift: Int): Double {
            val v = ((argb shr shift) and 0xFF) / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
    }

    fun ratio(a: Int, b: Int): Double {
        val x = luminance(a)
        val y = luminance(b)
        return (max(x, y) + 0.05) / (min(x, y) + 0.05)
    }

    /** [amount] 0 gives [from], 1 gives [to]; keeps the alpha of [from]. */
    fun mix(from: Int, to: Int, amount: Double): Int {
        fun ch(shift: Int) = (((from shr shift) and 0xFF) * (1 - amount) + ((to shr shift) and 0xFF) * amount).roundToInt().coerceIn(0, 255) shl shift
        return (from and 0xFF000000.toInt()) or ch(16) or ch(8) or ch(0)
    }

    /**
     * A highlighter's color on night paper. Seen through, a dark amber turns brown: this keeps the
     * hue but as bright as it gets, and pulls amber to yellow.
     */
    fun glow(color: Int): Int {
        val c = IntArray(3) { (color shr (16 - 8 * it)) and 0xFF }
        val top = c.max()
        if (top == 0) return 0xFFFFFFFF.toInt()
        for (i in 0..2) c[i] = c[i] * 255 / top
        if (c[0] > 230 && c[1] in 130..229 && c[2] < 120) c[1] = 226
        // Never so pure that it loses its light
        val floor = c.min().coerceAtLeast(56)
        return 0xFF000000.toInt() or (maxOf(c[0], floor) shl 16) or (maxOf(c[1], floor) shl 8) or maxOf(c[2], floor)
    }

    /** Moves [color] toward [toward] just enough to reach [target] on every one of [on]. */
    fun ensure(color: Int, on: List<Int>, target: Double, toward: Int): Int {
        var out = color
        var step = 0
        while (step < 20 && on.any { ratio(out, it) < target }) {
            step++
            out = mix(color, toward, step / 20.0)
        }
        return out
    }
}
