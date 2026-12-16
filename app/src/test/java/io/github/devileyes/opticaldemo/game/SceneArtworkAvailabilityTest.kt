package io.github.devileyes.opticaldemo.game

import io.github.devileyes.opticaldemo.RysminogTimeline
import org.junit.Assert.*
import org.junit.Test

class SceneArtworkAvailabilityTest {
    @Test fun absentClipDoesNotPreventLaterStates() {
        val clips = setOf("09_spawn", "01_crawl")
        assertNull(RysminogTimeline.availableFrame(SceneSnapshot(ScenePhase.ESSENCE_IDLE, 0), clips))
        assertEquals("wp04/frames/09_spawn/000.png",
            RysminogTimeline.availableFrame(SceneSnapshot(ScenePhase.SPAWN, 0), clips))
        assertEquals("wp04/frames/01_crawl/000.png",
            RysminogTimeline.availableFrame(SceneSnapshot(ScenePhase.CRAWL, 0), clips))
    }
    @Test fun optionalReactionUsesAvailableIdleOnly() {
        val scene = SceneSnapshot(ScenePhase.HIT, 100)
        assertNull(RysminogTimeline.availableFrame(scene, emptySet()))
        assertEquals("wp04/frames/01_crawl/001.png",
            RysminogTimeline.availableFrame(scene, setOf("01_crawl")))
        assertEquals("wp04/frames/03_hit/001.png",
            RysminogTimeline.availableFrame(scene, setOf("01_crawl", "03_hit")))
    }
    @Test fun inactiveScenesRemainEmpty() {
        val clips = setOf("09_spawn", "01_crawl", "06_essence_idle")
        listOf(ScenePhase.WAITING, ScenePhase.EXILED, ScenePhase.DEFEATED).forEach {
            assertNull(RysminogTimeline.availableFrame(SceneSnapshot(it, 0), clips))
        }
    }
    @Test fun shieldBreakUsesItsOwnClipWithoutReplayingShieldHit() {
        val scene = SceneSnapshot(ScenePhase.SHIELD_BREAK, 2999L)
        assertEquals("wp04/frames/11_shield_break/029.png",
            RysminogTimeline.availableFrame(scene, setOf("01_crawl", "10_shield_hit", "11_shield_break")))
        assertEquals("wp04/frames/01_crawl/029.png",
            RysminogTimeline.availableFrame(scene, setOf("01_crawl", "10_shield_hit")))
        assertNull(RysminogTimeline.availableFrame(scene, setOf("10_shield_hit")))
    }

}
