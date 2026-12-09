package io.github.devileyes.opticaldemo

/** Presentation-only, finite sequence of original isolated static artwork.
 * No game rules, device controls, scene analysis or result application.
 * Timing is a REVIEW montage independent of the existing five-second input clock.
 */
class CentralVfxTimeline {
    enum class Art { CORE, MEDIUM, SPHERE, POINT, BLOOM, RINGS_B, RINGS_A, FADE_RINGS }
    data class Layer(val art: Art, val scale: Float, val alpha: Float)
    private data class Key(val ms: Long, val layer: Layer)
    companion object {
        const val DURATION_MS = 3000L
        const val MAX_SCALE = 1.50f
        private val keys = listOf(
            Key(0L, Layer(Art.CORE, .65f, 0f)),
            Key(180L, Layer(Art.CORE, 1f, 1f)),
            Key(480L, Layer(Art.MEDIUM, 1f, 1f)),
            Key(850L, Layer(Art.SPHERE, 1f, 1f)),
            Key(1030L, Layer(Art.SPHERE, .95f, 1f)),
            Key(1320L, Layer(Art.MEDIUM, .8f, 1f)),
            Key(1510L, Layer(Art.CORE, .5f, 1f)),
            Key(1600L, Layer(Art.POINT, .36f, .9f)),
            // The broad final is a single smooth decorative dissolve.
            // REVIEW timing, not a change to the input clock.
            Key(1900L, Layer(Art.BLOOM, 1.15f, .72f)),
            Key(2200L, Layer(Art.RINGS_B, 1.27f, .72f)),
            Key(2500L, Layer(Art.RINGS_A, 1.42f, .66f)),
            Key(2750L, Layer(Art.FADE_RINGS, MAX_SCALE, .48f)),
            Key(DURATION_MS, Layer(Art.FADE_RINGS, MAX_SCALE, 0f))
        )
    }

    private var resultHandled = true
    private var startedAt: Long? = null
    private var pausedElapsed: Long? = null

    /** New input supersedes any previous purely decorative playback. */
    fun beginAttempt() {
        clearPlayback()
        resultHandled = false
    }

    /** Called once from the already-existing result event, never from drawing. */
    fun finishAttempt(success: Boolean, now: Long) {
        if (resultHandled) return
        resultHandled = true
        clearPlayback()
        if (success) startedAt = now
    }

    private fun clearPlayback() {
        startedAt = null
        pausedElapsed = null
    }

    fun pause(now: Long) {
        val start = startedAt ?: return
        if (pausedElapsed != null) return
        val elapsed = (now - start).coerceAtLeast(0L)
        if (elapsed >= DURATION_MS) clearPlayback()
        else pausedElapsed = elapsed
    }

    fun resume(now: Long) {
        val elapsed = pausedElapsed ?: return
        startedAt = now - elapsed
        pausedElapsed = null
    }

    fun sample(now: Long): List<Layer> {
        val start = startedAt ?: return emptyList()
        if (pausedElapsed != null) return emptyList()
        val elapsed = (now - start).coerceAtLeast(0L)
        if (elapsed >= DURATION_MS) {
            clearPlayback()
            return emptyList()
        }
        val index = keys.indexOfFirst { it.ms > elapsed }.coerceAtLeast(1)
        val a = keys[index - 1]
        val b = keys[index]
        val t = (elapsed - a.ms).toFloat() / (b.ms - a.ms)
        val f = t * t * (3f - 2f * t)
        if (a.layer.art == b.layer.art) {
            return listOf(Layer(a.layer.art,
                a.layer.scale + (b.layer.scale - a.layer.scale) * f,
                a.layer.alpha + (b.layer.alpha - a.layer.alpha) * f))
        }
        return listOf(
            a.layer.copy(alpha = a.layer.alpha * (1f - f)),
            b.layer.copy(alpha = b.layer.alpha * f)
        )
    }
}
