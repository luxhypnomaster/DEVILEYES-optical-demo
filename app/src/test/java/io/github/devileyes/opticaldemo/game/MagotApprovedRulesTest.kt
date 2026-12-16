package io.github.devileyes.opticaldemo.game

import org.junit.Assert.*
import org.junit.Test

class MagotApprovedRulesTest {
    @Test fun existingSpawnRemainsRysminogAndMagotHasApprovedFullPools() {
        val old = GameWorld().spawn("old").selected!!
        assertEquals(CreatureKind.RYSMINOG, old.kind)
        assertEquals(RysminogBase.fullResources(), old.resources)
        val magot = GameWorld().spawn("magot", CreatureKind.MAGOT).selected!!
        assertEquals(CreatureKind.MAGOT, magot.kind)
        assertEquals(Pool(40,40), magot.resources.health)
        assertEquals(Pool(24,24), magot.resources.shield)
        assertEquals(Pool(400,400), magot.resources.manaHalf)
    }

    @Test fun firstEligibleNewEncounterAndTwoCompleteCycles() {
        var rotation = EncounterRotation()
        for (level in listOf(1,1,2,2,3,3)) {
            val result = rotation.nextNewEncounter(level)
            assertEquals(CreatureKind.RYSMINOG, result.kind)
            rotation = result.next
            assertEquals(0, rotation.cursor)
        }
        val kinds = (0 until 9).map {
            val selection = rotation.nextNewEncounter(if (it < 4) 4 else 5)
            rotation = selection.next
            selection.kind
        }
        val cycle = listOf(CreatureKind.MAGOT, CreatureKind.RYSMINOG,
            CreatureKind.RYSMINOG, CreatureKind.RYSMINOG)
        assertEquals(cycle + cycle + CreatureKind.MAGOT, kinds)
    }

    @Test fun atMostTwoShieldAttemptsAndFiveAttacksBeforeNewSeries() {
        var series = MagotDefenseSeries().committedShieldAttempt().committedShieldAttempt()
        assertFalse(series.canAttempt)
        repeat(4) {
            series = series.committedAttack()
            assertFalse(series.canAttempt)
        }
        series = series.committedAttack()
        assertTrue(series.canAttempt)
        assertEquals(0, series.attempts)
        assertEquals(10, 2 * MagotBase.SHIELD_COST_HALF / 2)
    }
}
