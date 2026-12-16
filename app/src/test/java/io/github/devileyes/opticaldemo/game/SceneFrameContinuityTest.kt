package io.github.devileyes.opticaldemo.game

import io.github.devileyes.opticaldemo.RysminogTimeline
import io.github.devileyes.opticaldemo.RysminogTimeline.ClipTransition
import org.junit.Assert.*
import org.junit.Test

class SceneFrameContinuityTest {
    private val clips = setOf("01_crawl", "03_hit", "04_dematerialization",
        "05_essence_transition", "06_essence_idle", "07_essence_absorption",
        "09_spawn", "10_shield_hit")
    private fun frame(phase: ScenePhase, elapsed: Long = 0L) =
        RysminogTimeline.availableFrame(SceneSnapshot(phase, elapsed), clips)

    @Test fun everyMappedVisiblePhaseSelectsImportedClip() {
        val expected = mapOf(
            ScenePhase.SPAWN to "09_spawn", ScenePhase.CRAWL to "01_crawl",
            ScenePhase.EXILE_EXIT to "09_spawn", ScenePhase.HIT to "03_hit",
            ScenePhase.SHIELD_HIT to "10_shield_hit",
            ScenePhase.DEMATERIALIZATION to "04_dematerialization",
            ScenePhase.ESSENCE_TRANSITION to "05_essence_transition",
            ScenePhase.ESSENCE_IDLE to "06_essence_idle",
            ScenePhase.ESSENCE_ABSORPTION to "07_essence_absorption")
        for ((phase, clip) in expected) {
            assertEquals(clip, RysminogTimeline.clipName(requireNotNull(frame(phase))))
        }
    }

    @Test fun visualEpisodeTransitionsHoldPreviousUntilReplacement() {
        val phases = listOf(ScenePhase.SPAWN, ScenePhase.CRAWL, ScenePhase.SHIELD_HIT,
            ScenePhase.HIT, ScenePhase.DEMATERIALIZATION, ScenePhase.ESSENCE_TRANSITION,
            ScenePhase.ESSENCE_IDLE, ScenePhase.ESSENCE_ABSORPTION, ScenePhase.SPAWN)
        for ((a, b) in phases.zipWithNext()) {
            assertEquals(ClipTransition.HOLD_PREVIOUS,
                RysminogTimeline.transition(frame(a), frame(b)))
        }
        assertEquals(ClipTransition.CONTINUE,
            RysminogTimeline.transition(frame(ScenePhase.CRAWL), frame(ScenePhase.CRAWL, 100)))
    }

    @Test fun intentionallyHiddenAndMissingDestinationClearPrevious() {
        val old = frame(ScenePhase.CRAWL)
        for (phase in listOf(ScenePhase.WAITING, ScenePhase.EXILED, ScenePhase.DEFEATED)) {
            assertEquals(ClipTransition.CLEAR, RysminogTimeline.transition(old, frame(phase)))
        }
        val missing = RysminogTimeline.availableFrame(
            SceneSnapshot(ScenePhase.ESSENCE_TRANSITION, 0), emptySet())
        assertEquals(ClipTransition.CLEAR, RysminogTimeline.transition(old, missing))
        assertEquals(ClipTransition.CONTINUE, RysminogTimeline.transition(null, null))
        assertEquals(ClipTransition.HOLD_PREVIOUS,
            RysminogTimeline.transition(null, frame(ScenePhase.SPAWN)))
    }
}
