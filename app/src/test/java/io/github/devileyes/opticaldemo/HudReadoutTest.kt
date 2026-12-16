package io.github.devileyes.opticaldemo

import io.github.devileyes.opticaldemo.game.ActiveEffectStatus
import io.github.devileyes.opticaldemo.game.Pool
import io.github.devileyes.opticaldemo.game.Resources
import io.github.devileyes.opticaldemo.game.SpellId
import org.junit.Assert.*
import org.junit.Test

class HudReadoutTest {
    @Test fun miniBarsReadActualPoolsInOrderWithoutChangingHalfUnits() {
        val values = Resources(Pool(10, 20), Pool(101, 200), Pool(0, 10))
        assertEquals(listOf(values.health, values.shield, values.manaHalf), HudReadout.pools(values))
        assertEquals(listOf(24, 0, 24), HudReadout.pools(values).map { HudReadout.filledPixels(it, 48) })
        assertEquals(48, HudReadout.filledPixels(Pool(5, 5), 48))
        assertEquals(0, HudReadout.filledPixels(Pool(0, 0), 48))
        assertEquals(0, HudReadout.filledPixels(null, 48))
        assertEquals(0, HudReadout.filledPixels(Pool(1, 2), 0))
    }

    @Test fun effectBadgesUseExistingDurationsAndSeparateSigns() {
        val source = listOf(ActiveEffectStatus(SpellId.FLOW, 1001L),
            ActiveEffectStatus(SpellId.CURSE, 1000L), ActiveEffectStatus(SpellId.LEECH, 0L),
            ActiveEffectStatus(SpellId.CARRION_EATER, 1L))
        val readout = HudReadout.effects(source)
        assertEquals(listOf(SpellId.FLOW, SpellId.CURSE, SpellId.CARRION_EATER), readout.map { it.id })
        assertEquals(listOf("+", "−", "+"), readout.map { it.sign })
        assertEquals(listOf(2L, 1L, 1L), readout.map { it.seconds })
        assertEquals(4, source.size)
        assertEquals(emptyList<HudReadout.Effect>(), HudReadout.effects(emptyList()))
    }
}
