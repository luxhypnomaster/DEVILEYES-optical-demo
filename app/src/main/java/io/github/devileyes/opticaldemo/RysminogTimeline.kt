package io.github.devileyes.opticaldemo

import java.util.Locale

/** WP-04 manifest timing, visual playback only. */
object RysminogTimeline {
    fun framePath(elapsedMs: Long): String {
        val t = elapsedMs.coerceAtLeast(0L)
        val spawn = t < 3000L
        val index = if (spawn) t / 100L else ((t - 3000L) % 3000L) / 100L
        val clip = if (spawn) "09_spawn" else "01_crawl"
        return "wp04/frames/$clip/" + String.format(Locale.ROOT, "%03d.png", index)
    }
}
