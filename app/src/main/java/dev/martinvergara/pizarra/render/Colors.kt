package dev.martinvergara.pizarra.render

import android.graphics.ColorMatrix
import kotlin.math.roundToInt

/** CSS colors as Excalidraw stores them (#rgb, #rrggbb, #rrggbbaa, rgb(), names) to ARGB ints. */
object Colors {
    private val named = mapOf(
        "black" to 0xFF000000.toInt(), "white" to 0xFFFFFFFF.toInt(), "red" to 0xFFFF0000.toInt(),
        "green" to 0xFF008000.toInt(), "blue" to 0xFF0000FF.toInt(), "yellow" to 0xFFFFFF00.toInt(),
        "orange" to 0xFFFFA500.toInt(), "gray" to 0xFF808080.toInt(), "grey" to 0xFF808080.toInt(),
        "purple" to 0xFF800080.toInt(), "pink" to 0xFFFFC0CB.toInt(), "brown" to 0xFFA52A2A.toInt(),
        "cyan" to 0xFF00FFFF.toInt(), "magenta" to 0xFFFF00FF.toInt(), "transparent" to 0,
    )

    fun parse(css: String?, fallback: Int = 0xFF1E1E1E.toInt()): Int {
        if (css == null) return fallback
        val s = css.trim().lowercase()
        named[s]?.let { return it }
        if (s.startsWith("#")) {
            val h = s.substring(1)
            return try {
                when (h.length) {
                    3 -> argb(255, dup(h[0]), dup(h[1]), dup(h[2]))
                    4 -> argb(dup(h[3]), dup(h[0]), dup(h[1]), dup(h[2]))
                    6 -> (0xFF000000 or h.toLong(16)).toInt()
                    8 -> {
                        val v = h.toLong(16)
                        argb((v and 0xFF).toInt(), ((v shr 24) and 0xFF).toInt(), ((v shr 16) and 0xFF).toInt(), ((v shr 8) and 0xFF).toInt())
                    }
                    else -> fallback
                }
            } catch (_: NumberFormatException) {
                fallback
            }
        }
        if (s.startsWith("rgb")) {
            val parts = s.substringAfter('(').substringBefore(')').split(',', ' ', '/').filter { it.isNotBlank() }
            if (parts.size >= 3) {
                val r = parts[0].toFloatOrNull() ?: return fallback
                val g = parts[1].toFloatOrNull() ?: return fallback
                val b = parts[2].toFloatOrNull() ?: return fallback
                val a = parts.getOrNull(3)?.let { if (it.endsWith("%")) it.dropLast(1).toFloatOrNull()?.div(100) else it.toFloatOrNull() } ?: 1f
                return argb((a * 255).roundToInt(), r.roundToInt(), g.roundToInt(), b.roundToInt())
            }
        }
        return fallback
    }

    fun toCss(argb: Int): String {
        val a = (argb ushr 24) and 0xFF
        val rgb = String.format("#%06x", argb and 0xFFFFFF)
        return if (a == 255) rgb else rgb + String.format("%02x", a)
    }

    private fun dup(c: Char) = "$c$c".toInt(16)

    fun argb(a: Int, r: Int, g: Int, b: Int) =
        (a.coerceIn(0, 255) shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    /** Excalidraw's dark theme: `filter: invert(93%) hue-rotate(180deg)` over the canvas. */
    val darkMatrix: ColorMatrix by lazy {
        val a = 0.93f
        val k = 1 - 2 * a
        val invert = ColorMatrix(
            floatArrayOf(
                k, 0f, 0f, 0f, a * 255,
                0f, k, 0f, 0f, a * 255,
                0f, 0f, k, 0f, a * 255,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        val hue = ColorMatrix(
            floatArrayOf(
                -0.574f, 1.430f, 0.144f, 0f, 0f,
                0.426f, 0.430f, 0.144f, 0f, 0f,
                0.426f, 1.430f, -0.856f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        ColorMatrix().apply { setConcat(hue, invert) }
    }

    fun darken(argb: Int): Int {
        val m = darkMatrix.array
        val a = (argb ushr 24) and 0xFF
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        fun ch(row: Int) = (m[row * 5] * r + m[row * 5 + 1] * g + m[row * 5 + 2] * b + m[row * 5 + 4]).roundToInt()
        return argb(a, ch(0), ch(1), ch(2))
    }
}
