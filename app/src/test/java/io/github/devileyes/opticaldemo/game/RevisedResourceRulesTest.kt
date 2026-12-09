package io.github.devileyes.opticaldemo.game

import org.junit.Assert.*
import org.junit.Test

class RevisedResourceRulesTest {
    private fun withoutShield() = VirtualSession().apply {
        advance(7000L, false)
        repeat(2) { apply(SpellId.EVIL_EYE) }
        assertEquals(0, world.selected!!.resources.shield.current)
        setPlayerMana(Pool(0, 56))
    }

    @Test fun leechUsesSeparateApprovedModifiersAndRenews() {
        val s = withoutShield()
        s.apply(SpellId.LEECH)
        assertEquals(30000L, s.world.selected!!.activeEffects.single().remainingMillis)
        // Base +1 and modifier -2 give net -1 for the active creature.
        // Player base is paused by casting, so +1 is the modifier alone.
        s.advance(1000L, true)
        assertEquals(2, s.world.player.manaHalf.current)
        assertEquals(198, s.world.selected!!.resources.manaHalf.current)
        assertEquals(29000L, s.world.selected!!.activeEffects.single().remainingMillis)
        s.apply(SpellId.LEECH)
        assertEquals(30000L, s.world.selected!!.activeEffects.single().remainingMillis)
        s.advance(2000L, true)
        assertEquals(194, s.world.selected!!.resources.manaHalf.current)
        // During the approved preparation phase the creature's base +1/s
        // is suspended; the independent -2/s modifier is preserved.
        s.advance(1000L, true)
        assertEquals(190, s.world.selected!!.resources.manaHalf.current)
        s.advance(27000L, true)
        assertTrue(s.world.selected!!.activeEffects.isEmpty())
        assertEquals(56, s.world.player.manaHalf.current)
        assertTrue(s.world.selected!!.resources.manaHalf.current in 0..200)
        val playerMana = s.world.player.manaHalf
        s.advance(1000L, true)
        assertEquals(playerMana, s.world.player.manaHalf)
    }

    @Test fun leechBlockedByShieldDoesNotGrantModifier() {
        val s = VirtualSession()
        s.advance(7000L, false)
        s.setPlayerMana(Pool(0, 56))
        s.apply(SpellId.LEECH)
        assertEquals(8, s.world.selected!!.resources.shield.current)
        assertTrue(s.world.selected!!.activeEffects.isEmpty())
        s.advance(1000L, true)
        assertEquals(0, s.world.player.manaHalf.current)
        assertEquals(200, s.world.selected!!.resources.manaHalf.current)
    }

    @Test fun signedRateKeepsFractionalStepsAndFreezesOnPause() {
        val a = withoutShield()
        val b = withoutShield()
        for (s in listOf(a,b)) s.apply(SpellId.LEECH)
        a.advance(1000L, true)
        repeat(10) { b.advance(100L, true) }
        assertEquals(a.world, b.world)
        val before = b.world
        b.pause()
        b.advance(10000L, false)
        assertEquals(before, b.world)
        b.resume()
        b.advance(1000L, true)
        assertEquals(196, b.world.selected!!.resources.manaHalf.current)
    }

    @Test fun plasmaVolumeIsExactAndNotTheAbsorptionAward() {
        val s = withoutShield()
        assertNull(s.plasmaVolumeQuarter)
        assertEquals(450, RysminogBase.PLASMA_VOLUME_QUARTER)
        s.apply(SpellId.LEECH)
        s.advance(5000L, true)
        repeat(2) { s.apply(SpellId.SACRIFICE) }
        assertEquals(450, s.plasmaVolumeQuarter)
        s.advance(6000L, true)
        s.setPlayerMana(Pool(0, 56))
        assertTrue(s.tryAbsorb())
        // No new award rule: retain the existing capped review amount.
        assertEquals(10, s.world.player.manaHalf.current)
        assertEquals(450, s.plasmaVolumeQuarter)
        assertFalse(s.tryAbsorb())
        s.advance(3000L, true)
        assertNull(s.plasmaVolumeQuarter)
    }
}
