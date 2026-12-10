package io.github.devileyes.opticaldemo

import java.util.Locale

/** Finite, screen-only artwork. No game rules, device controls or external inputs. */
class CentralVfxTimeline {
    data class Layer(val key: String, val scale: Float, val alpha: Float)
    private data class Phase(val start: Long, val end: Long, val id: Int, val scale: Float)
    companion object {
        const val CORE_MS = 2792L
        const val AUTHORED_DURATION_MS = 3792L
        const val PLAYBACK_SPEED = 3L
        const val DURATION_MS = AUTHORED_DURATION_MS / PLAYBACK_SPEED
        const val MAX_SCALE = 1.50f
        const val CORE_COUNT = 67
        const val DEFAULT_OPACITY = 50
        const val PART_COUNT = 9
        private const val CROSSFADE_MS = 70L
        private val finalPhases = listOf(
            Phase(2792L, 2912L, 32, 1.15f),
            Phase(2912L, 3072L, 42, 1.27f),
            Phase(3072L, 3292L, 30, 1.42f),
            Phase(3292L, 3592L, 19, MAX_SCALE)
        )
        fun coreKey(index: Int): String {
            require(index in 0 until CORE_COUNT)
            return "core_clip/" + String.format(Locale.ROOT, "%03d.png", index)
        }
        fun finalKey(id: Int): String = "final_vfx/vfx_ref_" + id + ".png"
        val expectedKeys: Set<String> = (0 until CORE_COUNT).map(::coreKey).toSet() +
            finalPhases.map { finalKey(it.id) }
        fun partPath(opacity: Int, index: Int): String {
            require(opacity == 50 || opacity == 30)
            require(index in 0 until PART_COUNT)
            return "pk034/variant_" + opacity + "/part" +
                String.format(Locale.ROOT, "%02d.bin", index)
        }
        // Exact rounded frame boundaries from the 24 fps source manifest.
        fun coreStart(index: Int): Long {
            require(index in 0..CORE_COUNT)
            return (1000L * index + 12L) / 24L
        }
        private fun smooth(t: Float): Float = t * t * (3f - 2f * t)
    }

    private var resultHandled = true
    private var startedAt: Long? = null
    private var pausedElapsed: Long? = null

    /** Input opens a new result gate but never interrupts decorative playback. */
    fun beginAttempt() {
        resultHandled = false
    }

    /** Called once from the existing result event; never applies game effects. */
    fun finishAttempt(success: Boolean, now: Long) {
        if (resultHandled) return
        resultHandled = true
        if (!success || pausedElapsed != null) return
        // Normal successful results are at least five seconds apart. If a
        // duplicate/overlapping event nevertheless arrives, preserve the
        // currently playing clip instead of restarting or stacking it.
        val start = startedAt
        if (start != null && (now - start).coerceAtLeast(0L) < DURATION_MS) return
        startedAt = now
    }

    /** Explicit session boundary, not a new gesture or formula. */
    fun resetSession() {
        clearPlayback()
        resultHandled = true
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
        val playbackElapsed = (now - start).coerceAtLeast(0L)
        if (playbackElapsed >= DURATION_MS) {
            clearPlayback()
            return emptyList()
        }
        // Keep the entire authored sequence and envelopes. Only the decorative
        // clock is accelerated; no frame selection is deliberately removed.
        val elapsed = playbackElapsed * PLAYBACK_SPEED
        if (elapsed < CORE_MS) {
            val index = (0 until CORE_COUNT).last { coreStart(it) <= elapsed }
            // One fixed diameter for the entire authored clip: no per-frame bbox scaling.
            val fade = smooth((elapsed / 100f).coerceIn(0f, 1f))
            return listOf(Layer(coreKey(index), 1f, fade))
        }
        val index = finalPhases.indexOfFirst { elapsed in it.start until it.end }
        if (index < 0) {
            val last = finalPhases.last()
            val fade = 1f - smooth(((elapsed - last.end) / 200f).coerceIn(0f, 1f))
            return listOf(Layer(finalKey(last.id), last.scale, fade))
        }
        val phase = finalPhases[index]
        val current = Layer(finalKey(phase.id), phase.scale, 1f)
        val t = ((elapsed - phase.start).toFloat() / CROSSFADE_MS).coerceIn(0f, 1f)
        if (t >= 1f) return listOf(current)
        val previous = if (index == 0) Layer(coreKey(CORE_COUNT - 1), 1f, 1f)
            else finalPhases[index - 1].let { Layer(finalKey(it.id), it.scale, 1f) }
        val f = smooth(t)
        // The last core frame only dissolves; it never grows or restarts.
        return listOf(previous.copy(alpha = 1f - f), current.copy(alpha = f))
    }
}
