package io.github.devileyes.opticaldemo

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Character page only. CRYSTAL-STD-01 qualitative rainbow / lilac-purple palette.
 * Exact RGB values are implementation choices; original alpha and tonal detail
 * remain unchanged. No effect on the virtual puzzle or stored resources.
 */
object DevelopmentIconPalette {
    fun recolor(id: String, argb: Int, x: Int, y: Int, width: Int, height: Int): Int {
        if (id != "prana" && id != "ether") return argb
        val alpha = argb ushr 24
        if (alpha == 0) return argb
        val r = argb ushr 16 and 255
        val g = argb ushr 8 and 255
        val b = argb and 255
        val value = max(r, max(g,b)) / 255.0
        val originalSaturation = if (value == 0.0) 0.0 else
            (max(r,max(g,b)) - min(r,min(g,b))) / (255.0 * value)
        val hue = if (id == "ether") 282.0 else
            ((x.toDouble() / max(1,width-1)) * 300.0 +
                (y.toDouble() / max(1,height-1)) * 60.0) % 360.0
        val saturation = if (id == "ether") 0.70 else
            (0.50 + originalSaturation * 0.35).coerceAtMost(0.85)
        val c = value * saturation
        val h = hue / 60.0
        val z = c * (1 - kotlin.math.abs(h % 2 - 1))
        val (rr,gg,bb) = when (h.toInt()) {
            0 -> Triple(c,z,0.0)
            1 -> Triple(z,c,0.0)
            2 -> Triple(0.0,c,z)
            3 -> Triple(0.0,z,c)
            4 -> Triple(z,0.0,c)
            else -> Triple(c,0.0,z)
        }
        val m = value - c
        fun channel(n: Double) = ((n + m) * 255).roundToInt().coerceIn(0,255)
        return (alpha shl 24) or (channel(rr) shl 16) or (channel(gg) shl 8) or channel(bb)
    }
}
