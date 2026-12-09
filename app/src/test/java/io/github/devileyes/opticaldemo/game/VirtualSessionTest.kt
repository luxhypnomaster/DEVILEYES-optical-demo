package io.github.devileyes.opticaldemo.game

import io.github.devileyes.opticaldemo.RysminogTimeline
import org.junit.Assert.*
import org.junit.Test

class VirtualSessionTest {
    @Test fun firstPortalAndLoopUseActiveTimeOnly() {
        val session = VirtualSession()
        session.advance(6999, false)
        assertNull(session.world.selected)
        assertEquals(ScenePhase.WAITING, session.scene.phase)
        assertNull(RysminogTimeline.sceneFrame(session.scene))
        // Paused hosts do not call advance.
        assertEquals(6999L, session.activeMs)
        session.advance(1, false)
        assertEquals(ScenePhase.SPAWN, session.scene.phase)
        assertTrue(RysminogTimeline.sceneFrame(session.scene)!!.endsWith("09_spawn/000.png"))
        session.advance(3000, false)
        assertEquals(ScenePhase.CRAWL, session.scene.phase)
        assertTrue(RysminogTimeline.sceneFrame(session.scene)!!.endsWith("01_crawl/000.png"))
    }
    @Test fun playerUpgradesDoNotFillIncreasedLimits() {
        val s = VirtualSession()
        repeat(3) { s.apply(SpellId.AEGIS); s.apply(SpellId.HERO) }
        assertEquals(Pool(0, 20), s.world.player.shield)
        assertEquals(Pool(20, 30), s.world.player.health)
        s.apply(SpellId.MIRROR)
        s.apply(SpellId.HEALING)
        assertEquals(Pool(5, 20), s.world.player.shield)
        assertEquals(Pool(25, 30), s.world.player.health)
    }
    @Test fun temporaryEffectsRenewAndRegenerateDuringCast() {
        val s = VirtualSession()
        s.advance(7000, false)
        repeat(2) { s.apply(SpellId.EVIL_EYE) }
        assertEquals(0, s.world.selected!!.resources.shield.current)
        s.apply(SpellId.LEECH)
        s.apply(SpellId.CURSE)
        s.apply(SpellId.FLOW)
        s.setPlayerMana(Pool(0, 56))
        s.advance(1000, true)
        assertEquals(4, s.world.player.manaHalf.current)
        assertEquals(198, s.world.selected!!.resources.manaHalf.current)
        assertEquals(29000L, s.playerEffects.single().remainingMillis)
        s.apply(SpellId.FLOW)
        assertEquals(30000L, s.playerEffects.single().remainingMillis)
        s.advance(29000, true)
        assertTrue(s.world.selected!!.activeEffects.isEmpty())
        s.advance(1000, true)
        assertTrue(s.playerEffects.isEmpty())
    }
    @Test fun bonusAppliedOnceAfterBaseVirtualTransaction() {
        val s = VirtualSession()
        s.advance(7000, false)
        s.apply(SpellId.CARRION_EATER)
        s.apply(SpellId.EVIL_EYE)
        assertEquals(3, s.world.selected!!.resources.shield.current)
        s.apply(SpellId.SACRIFICE)
        assertEquals(0, s.world.selected!!.resources.shield.current)
        assertEquals(17, s.world.selected!!.resources.health.current)
    }
    @Test fun exileReturnsWithSameHealthAndRestoredResources() {
        val s = VirtualSession()
        s.advance(7000, false)
        repeat(2) { s.apply(SpellId.EVIL_EYE) }
        s.apply(SpellId.SCYTHE)
        s.apply(SpellId.EXORCISM)
        assertEquals(ScenePhase.EXILE_EXIT, s.scene.phase)
        s.advance(3000, false)
        assertEquals(ScenePhase.EXILED, s.scene.phase)
        s.advance(27000, false)
        assertEquals(ScenePhase.SPAWN, s.scene.phase)
        assertEquals(15, s.world.selected!!.resources.health.current)
        assertEquals(10, s.world.selected!!.resources.shield.current)
        assertEquals(200, s.world.selected!!.resources.manaHalf.current)
    }
    @Test fun cancellationIsAtomicAndRefundsHalf() {
        val ledger = CastManaLedger()
        val p = ledger.pay(Pool(56, 56), 4)
        val changed = ledger.restartPrinciple(p)
        assertEquals(50, changed!!.current)
        assertEquals(4, ledger.spentHalf)
        val poor = CastManaLedger()
        val zero = poor.pay(Pool(4, 56), 4)
        assertNull(poor.restartPrinciple(zero))
        assertEquals(4, poor.spentHalf)
    }
}
