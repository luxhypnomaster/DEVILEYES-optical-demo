package io.github.devileyes.opticaldemo

import kotlin.math.max
import kotlin.math.min
import java.util.Locale

/** Pure screen-art composition, using only existing animation time and view sizes. */
object PlasmaPortraitTimeline {
    const val JOIN_MS = 1200L
    const val END_MS = 3000L
    const val COVER_MS = 1700L
    const val FIRST_FRAME = 12
    const val LAST_FRAME = 29
    data class Placement(val left: Float, val top: Float, val width: Float,
                         val height: Float, val brightness: Float)
    fun frameIndex(elapsedMs: Long): Int? =
        if (elapsedMs in JOIN_MS until END_MS) (elapsedMs / 100L).toInt() else null
    fun framePath(index: Int): String {
        require(index in FIRST_FRAME..LAST_FRAME)
        return "wp04/plasma_final/" + String.format(Locale.ROOT, "%03d.png", index)
    }
    fun placement(elapsedMs: Long, viewportW: Float, viewportH: Float,
                  objectLeft: Float, objectTop: Float, objectW: Float, objectH: Float,
                  objectScaleFactor: Float = .45f): Placement? {
        if (frameIndex(elapsedMs) == null || viewportW <= 0f || viewportH <= 0f ||
            objectW <= 0f || objectH <= 0f) return null
        // Match the measured bright core of authored adjacent art frames.
        val fit = min(objectW / 640f, objectH / 360f)
        val oldScale = fit * objectScaleFactor.coerceIn(.45f, .8f)
        val initialScale = oldScale * 1.128f
        val coreX = objectLeft + objectW / 2f + (314.06f - 320f) * oldScale
        val coreY = objectTop + objectH / 2f + 45f * fit * .45f + (185.02f - 225f) * oldScale
        val initialLeft = coreX - 184.27f * initialScale
        val initialTop = coreY - 338.73f * initialScale
        // Uniform cover, clipped only by the actual decorative viewport.
        val coverScale = max(viewportW / 360f, viewportH / 640f)
        val t = ((elapsedMs - JOIN_MS).toFloat() / (COVER_MS - JOIN_MS)).coerceIn(0f, 1f)
        val f = t * t * (3f - 2f * t)
        val scale = initialScale + (coverScale - initialScale) * f
        val left = initialLeft + ((viewportW - 360f * coverScale) / 2f - initialLeft) * f
        val top = initialTop + ((viewportH - 640f * coverScale) / 2f - initialTop) * f
        return Placement(left, top, 360f * scale, 640f * scale, 1.08f - .08f * f)
    }
}

/** Latch availability at the start of one visual episode. Never switch mid-clip. */
class PlasmaPortraitChoice {
    private var inSequence = false
    private var usePortrait = false
    fun select(absorbing: Boolean, ready: Boolean): Boolean {
        if (!absorbing) {
            inSequence = false
            usePortrait = false
        } else if (!inSequence) {
            inSequence = true
            usePortrait = ready
        }
        return usePortrait
    }
}
