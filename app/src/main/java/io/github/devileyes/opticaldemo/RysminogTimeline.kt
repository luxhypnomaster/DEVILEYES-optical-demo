package io.github.devileyes.opticaldemo

import java.util.Locale
import io.github.devileyes.opticaldemo.game.ScenePhase
import io.github.devileyes.opticaldemo.game.SceneSnapshot

/** WP-04 manifest timing, visual playback only. */
object RysminogTimeline {
    fun sceneFrame(scene: SceneSnapshot): String? = when (scene.phase) {
        ScenePhase.WAITING, ScenePhase.EXILED, ScenePhase.DEFEATED -> null
        ScenePhase.SPAWN -> framePath(scene.elapsedMs.coerceIn(0L, 2999L))
        ScenePhase.CRAWL -> framePath(3000L + scene.elapsedMs)
        ScenePhase.EXILE_EXIT -> framePath(2999L - scene.elapsedMs.coerceIn(0L, 2999L))
    }
    fun framePath(elapsedMs: Long): String {
        val t = elapsedMs.coerceAtLeast(0L)
        val spawn = t < 3000L
        val index = if (spawn) t / 100L else ((t - 3000L) % 3000L) / 100L
        val clip = if (spawn) "09_spawn" else "01_crawl"
        return "wp04/frames/$clip/" + String.format(Locale.ROOT, "%03d.png", index)
    }
}
