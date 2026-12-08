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
}
