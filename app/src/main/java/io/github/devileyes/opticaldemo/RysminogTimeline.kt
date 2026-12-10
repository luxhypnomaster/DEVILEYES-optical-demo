package io.github.devileyes.opticaldemo

import java.util.Locale
import io.github.devileyes.opticaldemo.game.ScenePhase
import io.github.devileyes.opticaldemo.game.SceneSnapshot

/** WP-04 manifest timing, visual playback only. */
object RysminogTimeline {
    /** Provisional art scale, derived only from the fictional encounter value. */
    fun sceneScale(distanceMilli: Int): Float =
        .45f + .35f * (1f - distanceMilli.coerceIn(0, 100000) / 100000f)

    fun sceneFrame(scene: SceneSnapshot): String? = when (scene.phase) {
        ScenePhase.WAITING, ScenePhase.EXILED, ScenePhase.DEFEATED -> null
        ScenePhase.SPAWN -> framePath(scene.elapsedMs.coerceIn(0L, 2999L))
        ScenePhase.CRAWL -> framePath(3000L + scene.elapsedMs)
        ScenePhase.WATER_SPIT -> clipFrame("02_water_spit", scene.elapsedMs, 30, false)
        ScenePhase.MELEE_ATTACK -> clipFrame("12_melee_attack", scene.elapsedMs, 30, false)
        ScenePhase.EXILE_EXIT -> framePath(2999L - scene.elapsedMs.coerceIn(0L, 2999L))
        ScenePhase.HIT -> clipFrame("03_hit", scene.elapsedMs, 30, false)
        ScenePhase.SHIELD_HIT -> clipFrame("10_shield_hit", scene.elapsedMs, 30, false)
        ScenePhase.SHIELD_BREAK -> clipFrame("11_shield_break", scene.elapsedMs, 30, false)
        ScenePhase.DEMATERIALIZATION -> clipFrame("04_dematerialization", scene.elapsedMs, 30, false)
        ScenePhase.ESSENCE_TRANSITION -> clipFrame("05_essence_transition", scene.elapsedMs, 30, false)
        ScenePhase.ESSENCE_IDLE -> clipFrame("06_essence_idle", scene.elapsedMs, 58, true)
        ScenePhase.ESSENCE_ABSORPTION -> clipFrame("07_essence_absorption", scene.elapsedMs, 30, false)
    }
    fun clipName(path: String): String = path.substringBeforeLast('/').substringAfterLast('/')

    enum class ClipTransition { CONTINUE, HOLD_PREVIOUS, CLEAR }

    /** Keep the displayed frame until the replacement is decoded. Clear on an
     * intentional hidden phase or an unavailable destination, never show stale
     * artwork through a waiting/exiled interval.
     */
    fun transition(previous: String?, next: String?): ClipTransition = when {
        previous == null && next == null -> ClipTransition.CONTINUE
        next == null -> ClipTransition.CLEAR
        previous != null && clipName(previous) == clipName(next) -> ClipTransition.CONTINUE
        else -> ClipTransition.HOLD_PREVIOUS
    }

    /** Missing optional artwork never stops the scene clock. No synthetic replacement images. */
    fun availableFrame(scene: SceneSnapshot, clips: Set<String>): String? {
        val requested = sceneFrame(scene)
        if (requested != null && clipName(requested) in clips) return requested
        if (scene.phase in setOf(ScenePhase.HIT, ScenePhase.SHIELD_HIT, ScenePhase.SHIELD_BREAK,
                ScenePhase.WATER_SPIT, ScenePhase.MELEE_ATTACK)) {
            val idle = framePath(3000L + scene.elapsedMs)
            if (clipName(idle) in clips) return idle
        }
        return null
    }

    private fun clipFrame(clip: String, elapsedMs: Long, count: Int, loop: Boolean): String {
        val tick = elapsedMs.coerceAtLeast(0L) / 100L
        val index = if (loop) tick % count else tick.coerceAtMost((count - 1).toLong())
        return "wp04/frames/$clip/" + String.format(Locale.ROOT, "%03d.png", index)
    }
    fun framePath(elapsedMs: Long): String {
        val t = elapsedMs.coerceAtLeast(0L)
        val spawn = t < 3000L
        val index = if (spawn) t / 100L else ((t - 3000L) % 3000L) / 100L
        val clip = if (spawn) "09_spawn" else "01_crawl"
        return "wp04/frames/$clip/" + String.format(Locale.ROOT, "%03d.png", index)
    }
}
