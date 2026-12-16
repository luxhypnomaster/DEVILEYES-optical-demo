package io.github.devileyes.opticaldemo.game

import io.github.devileyes.opticaldemo.RysminogTimeline
import org.junit.Assert.*
import org.junit.Test

class VirtualEncounterTest {
    private fun ready() = VirtualSession().apply { advance(10000L, false) }
    private fun removeShield(s: VirtualSession) {
        repeat(2) { s.apply(SpellId.EVIL_EYE) }
        assertEquals(0, s.world.selected!!.resources.shield.current)
    }

    @Test fun autonomousVirtualActionCommitsOnceAndPreparationDoesNotRegenerate() {
        val s = ready()
        s.advance(4999L, false)
        assertEquals(20, s.world.player.health.current)
        assertEquals(200, s.world.selected!!.resources.manaHalf.current)
        s.advance(1L, false)
        assertEquals(18, s.world.player.health.current)
        assertEquals(186, s.world.selected!!.resources.manaHalf.current)
        assertEquals(1L, s.playerDamageEvents)
        assertEquals(ScenePhase.WATER_SPIT, s.scene.phase)
        assertTrue(RysminogTimeline.sceneFrame(s.scene)!!.endsWith("02_water_spit/000.png"))
        repeat(10) { s.scene; RysminogTimeline.sceneFrame(s.scene) }
        assertEquals(1L, s.playerDamageEvents)
        s.advance(3000L, false)
        assertEquals(ScenePhase.CRAWL, s.scene.phase)
        assertEquals(186, s.world.selected!!.resources.manaHalf.current)
        s.advance(2000L, false)
        assertEquals(16, s.world.player.health.current)
        assertEquals(172, s.world.selected!!.resources.manaHalf.current)
        assertEquals(2L, s.playerDamageEvents)
    }

    @Test fun curseSlowsActionProgressAndShieldProtectsFictionalHealth() {
        val s = ready()
        removeShield(s)
        s.apply(SpellId.CURSE)
        s.apply(SpellId.MIRROR)
        s.advance(9999L, false)
        assertEquals(5, s.world.player.shield.current)
        assertEquals(20, s.world.player.health.current)
        s.advance(1L, false)
        assertEquals(3, s.world.player.shield.current)
        assertEquals(20, s.world.player.health.current)
        assertEquals(186, s.world.selected!!.resources.manaHalf.current)
    }

    @Test fun lowManaChangesOnlyVirtualDistanceAndContactIgnoresShield() {
        val s = ready()
        removeShield(s)
        s.apply(SpellId.LEECH)
        s.advance(20000L, false)
        assertEquals(64, s.world.selected!!.resources.manaHalf.current)
        repeat(2) { s.apply(SpellId.HEALING) }
        s.apply(SpellId.LEECH)
        s.advance(10000L, false)
        assertTrue(s.world.selected!!.resources.manaHalf.current < 14)
        val before = s.distanceMilli
        assertTrue(before in 1 until 100000)
        s.advance(1000L, false)
        assertEquals(before - 7000, s.distanceMilli)
        val arrival = (s.distanceMilli.toLong() + 6L) / 7L
        s.advance(arrival, false)
        assertEquals(0, s.distanceMilli)
        s.apply(SpellId.MIRROR)
        val hp = s.world.player.health.current
        val shield = s.world.player.shield.current
        s.advance(1999L, false)
        assertEquals(hp, s.world.player.health.current)
        s.advance(1L, false)
        assertEquals(hp - 1, s.world.player.health.current)
        assertEquals(shield, s.world.player.shield.current)
        assertEquals(ScenePhase.MELEE_ATTACK, s.scene.phase)
        assertTrue(RysminogTimeline.sceneFrame(s.scene)!!.endsWith("12_melee_attack/000.png"))
        // With the effect expiring, ordinary regeneration eventually restores
        // enough fictional mana. Movement/contact then stop at the current distance.
        s.advance(12000L, false)
        assertEquals(0, s.distanceMilli)
        assertTrue(s.world.selected!!.resources.manaHalf.current >= 14)
        val beforeRecoveryAction = s.playerDamageEvents
        s.advance(500L, false)
        assertEquals(beforeRecoveryAction, s.playerDamageEvents)
    }

    @Test fun exileClearsPendingActionAndResetsDistanceButNotCreatureHealth() {
        val s = ready()
        removeShield(s)
        s.apply(SpellId.SCYTHE)
        s.apply(SpellId.LEECH)
        s.advance(20000L, false)
        repeat(2) { s.apply(SpellId.HEALING) }
        s.apply(SpellId.LEECH)
        s.advance(10000L, false)
        assertTrue(s.distanceMilli < 100000)
        val hp = s.world.selected!!.resources.health.current
        val playerHp = s.world.player.health.current
        s.apply(SpellId.EXORCISM)
        s.advance(29999L, false)
        assertEquals(ScenePhase.EXILED, s.scene.phase)
        assertEquals(playerHp, s.world.player.health.current)
        s.advance(1L, false)
        assertEquals(100000, s.distanceMilli)
        assertEquals(ScenePhase.SPAWN, s.scene.phase)
        assertEquals(hp, s.world.selected!!.resources.health.current)
        assertEquals(200, s.world.selected!!.resources.manaHalf.current)
        assertEquals(10, s.world.selected!!.resources.shield.current)
    }

    @Test fun defeatIsTerminalAndFreshSessionStartsAtBase() {
        val s = ready()
        s.advance(70000L, false)
        assertTrue(s.playerDefeated)
        assertEquals(0, s.world.player.health.current)
        assertEquals(10L, s.playerDamageEvents)
        assertEquals(60000L, s.activeMs)
        val world = s.world
        s.advance(10000L, false)
        s.apply(SpellId.HEALING)
        assertFalse(s.tryAbsorb())
        assertEquals(world, s.world)
        assertEquals(60000L, s.activeMs)
        val fresh = VirtualSession()
        assertFalse(fresh.playerDefeated)
        assertEquals(GameWorld(), fresh.world)
        assertEquals(0L, fresh.activeMs)
        assertEquals(100000, fresh.distanceMilli)
    }

    @Test fun pauseAndPartitioningDoNotChangeActionResults() {
        val a = ready()
        val b = ready()
        for (s in listOf(a,b)) {
            removeShield(s)
            s.apply(SpellId.LEECH)
            s.apply(SpellId.CURSE)
        }
        a.advance(27000L, false)
        repeat(270) { b.advance(100L, false) }
        assertEquals(a.world, b.world)
        assertEquals(a.scene, b.scene)
        assertEquals(a.distanceMilli, b.distanceMilli)
        assertEquals(a.playerDamageEvents, b.playerDamageEvents)
        b.pause()
        val snapshot = b.scene
        val before = b.world
        b.advance(90000L, false)
        assertEquals(snapshot, b.scene)
        assertEquals(before, b.world)
        b.resume()
        a.advance(1000L, false)
        b.advance(1000L, false)
        assertEquals(a.world, b.world)
        assertEquals(a.scene, b.scene)
    }
}
