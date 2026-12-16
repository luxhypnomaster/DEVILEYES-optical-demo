package io.github.devileyes.opticaldemo.game

import io.github.devileyes.opticaldemo.RysminogTimeline
import org.junit.Assert.*
import org.junit.Test

class EpisodeLifecycleTest {
    private fun ready(): VirtualSession = VirtualSession().apply {
        advance(10000L, false)
    }
    private fun finishEntity(s: VirtualSession) {
        repeat(2) { s.apply(SpellId.EVIL_EYE) }
        repeat(2) { s.apply(SpellId.SACRIFICE) }
    }
    @Test fun defeatTransitionsAndCollectsExactlyOnce() {
        val s = ready()
        finishEntity(s)
        assertEquals(ScenePhase.DEMATERIALIZATION, s.scene.phase)
        assertFalse(s.tryAbsorb())
        s.advance(2999L, true)
        assertEquals(ScenePhase.DEMATERIALIZATION, s.scene.phase)
        s.advance(1L, true)
        assertEquals(ScenePhase.ESSENCE_TRANSITION, s.scene.phase)
        s.advance(3000L, true)
        assertEquals(ScenePhase.ESSENCE_IDLE, s.scene.phase)
        s.setPlayerMana(Pool(20, 56))
        assertTrue(s.tryAbsorb())
        assertEquals(30, s.world.player.manaHalf.current)
        assertFalse(s.tryAbsorb())
        s.advance(2999L, true)
        assertEquals(ScenePhase.ESSENCE_ABSORPTION, s.scene.phase)
        s.advance(1L, true)
        assertEquals(2, s.episode)
        assertEquals(ScenePhase.SPAWN, s.scene.phase)
        assertEquals("virtual-002", s.world.selectedId)
        assertEquals(1, s.world.creatures.size)
        assertEquals(30, s.world.player.manaHalf.current)
        assertEquals(20, s.world.selected!!.resources.health.current)
    }
    @Test fun pauseFreezesAllModelTimeAndRejectsCollection() {
        val s = ready()
        s.apply(SpellId.FLOW)
        finishEntity(s)
        s.advance(6000L, true)
        s.setPlayerMana(Pool(52, 56))
        val world = s.world
        val scene = s.scene
        val effects = s.playerEffects
        val now = s.activeMs
        s.pause()
        s.advance(90000L, false)
        assertEquals(now, s.activeMs)
        assertEquals(world, s.world)
        assertEquals(scene, s.scene)
        assertEquals(effects, s.playerEffects)
        assertFalse(s.tryAbsorb())
        s.resume()
        assertTrue(s.tryAbsorb())
        assertEquals(56, s.world.player.manaHalf.current)
        s.advance(3000L, true)
        assertEquals(2, s.episode)
    }
    @Test fun secondEpisodeCanFinishWithoutDuplicateReward() {
        val s = ready()
        repeat(2) {
            finishEntity(s)
            s.advance(6000L, true)
            s.setPlayerMana(Pool(0, 56))
            assertTrue(s.tryAbsorb())
            assertFalse(s.tryAbsorb())
            s.advance(3000L, true)
            assertEquals(10, s.world.player.manaHalf.current)
        }
        assertEquals(3, s.episode)
    }
    @Test fun eventPathsFollowExistingWp04Manifest() {
        val s = ready()
        s.apply(SpellId.EVIL_EYE)
        assertEquals(ScenePhase.SHIELD_HIT, s.scene.phase)
        assertTrue(RysminogTimeline.sceneFrame(s.scene)!!.endsWith("10_shield_hit/000.png"))
        s.advance(3000L, true)
        assertEquals(ScenePhase.CRAWL, s.scene.phase)
        assertTrue(RysminogTimeline.sceneFrame(SceneSnapshot(ScenePhase.ESSENCE_IDLE, 5800L))!!.endsWith("06_essence_idle/000.png"))
        assertTrue(RysminogTimeline.sceneFrame(SceneSnapshot(ScenePhase.ESSENCE_ABSORPTION, 2999L))!!.endsWith("07_essence_absorption/029.png"))
    }

    @Test fun pauseImmediatelyBeforeFirstPortalPreservesRemainingMillisecond() {
        val s = VirtualSession()
        s.advance(6999L, false)
        s.pause()
        s.advance(60000L, false)
        assertEquals(ScenePhase.WAITING, s.scene.phase)
        assertEquals(6999L, s.activeMs)
        s.resume()
        s.advance(1L, false)
        assertEquals(ScenePhase.SPAWN, s.scene.phase)
        assertEquals(0L, s.scene.elapsedMs)
    }
    @Test fun pauseDuringAbsorptionAndCastPreservesBothDeadlines() {
        val s = ready()
        finishEntity(s)
        s.advance(6000L, true)
        s.setPlayerMana(Pool(0, 56))
        assertTrue(s.tryAbsorb())
        val clock = PuzzleClock()
        clock.start(1000L)
        s.advance(2999L, true)
        clock.pause(3999L)
        s.pause()
        val snapshot = s.scene
        s.advance(90000L, true)
        assertEquals(snapshot, s.scene)
        assertEquals(1, s.episode)
        assertFalse(s.tryAbsorb())
        assertFalse(clock.finishIfDue(93999L))
        s.resume()
        clock.resume(93999L)
        s.advance(1L, true)
        assertEquals(2, s.episode)
        assertEquals(10, s.world.player.manaHalf.current)
        assertFalse(clock.finishIfDue(95999L))
        assertTrue(clock.finishIfDue(96000L))
        assertFalse(clock.finishIfDue(96001L))
    }

    @Test fun pausedModelDoesNotAcceptCatalogTransactionOrAdvanceScene() {
        val s = ready()
        val before = s.world
        val scene = s.scene
        s.pause()
        s.apply(SpellId.MIRROR)
        s.advance(20000L, false)
        assertEquals(before, s.world)
        assertEquals(scene, s.scene)
        s.resume()
        s.apply(SpellId.MIRROR)
        assertEquals(5, s.world.player.shield.current)
    }
    @Test fun largeAndSmallTimeStepsProduceSameNextEpisode() {
        val a = ready()
        val b = ready()
        for (s in listOf(a, b)) {
            finishEntity(s)
            s.advance(6000L, true)
            assertTrue(s.tryAbsorb())
        }
        a.advance(4500L, true)
        repeat(45) { b.advance(100L, true) }
        assertEquals(a.episode, b.episode)
        assertEquals(a.activeMs, b.activeMs)
        assertEquals(a.scene, b.scene)
        assertEquals(a.world, b.world)
    }
    @Test fun shieldBreakHasIndependentFiniteVisualClip() {
        val s = ready()
        s.apply(SpellId.EVIL_EYE)
        assertEquals(ScenePhase.SHIELD_HIT, s.scene.phase)
        s.advance(3000L, true)
        s.apply(SpellId.EVIL_EYE)
        assertEquals(0, s.world.selected!!.resources.shield.current)
        assertEquals(ScenePhase.SHIELD_BREAK, s.scene.phase)
        assertEquals("wp04/frames/11_shield_break/000.png", RysminogTimeline.sceneFrame(s.scene))
        s.advance(100L, true)
        assertEquals("wp04/frames/11_shield_break/001.png", RysminogTimeline.sceneFrame(s.scene))
        s.pause()
        val snapshot = s.scene
        s.advance(50000L, true)
        assertEquals(snapshot, s.scene)
        s.resume()
        s.advance(2899L, true)
        assertEquals("wp04/frames/11_shield_break/029.png", RysminogTimeline.sceneFrame(s.scene))
        s.advance(1L, true)
        // Existing shield-break clip ends; the independent action clip
        // may already be visible without replaying the shield break.
        assertEquals(ScenePhase.WATER_SPIT, s.scene.phase)
        s.apply(SpellId.EVIL_EYE)
        assertEquals(ScenePhase.HIT, s.scene.phase)
    }

}
