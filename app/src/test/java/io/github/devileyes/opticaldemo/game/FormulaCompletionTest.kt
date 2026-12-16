package io.github.devileyes.opticaldemo.game

import org.junit.Assert.*
import org.junit.Test

class FormulaCompletionTest {
    private fun completeDraft(): FormulaPreview = FormulaPreview().apply {
        choose(Principle.LIGHT)
        val nodes = Element.values()
        (nodes.toList() + nodes.first()).forEach { assertTrue(add(it)) }
    }

    @Test fun earlyAndTimeoutShareOneConsumptionAndExistingLedger() {
        val clock = PuzzleClock()
        val draft = completeDraft()
        val ledger = CastManaLedger()
        var pool = Pool(56, 56)
        pool = ledger.pay(pool, 4)
        repeat(5) { pool = ledger.pay(pool, 2) }
        clock.start(100)
        assertTrue(FormulaCompletion.canConfirm(clock, draft, 900))
        val result = FormulaCompletion.take(clock, draft, 900, true)!!
        assertEquals(SpellId.MIRROR, result.spell!!.id)
        pool = ledger.settle(pool, true)
        assertEquals(42, pool.current)
        assertEquals(0, ledger.spentHalf)
        assertNull(FormulaCompletion.take(clock, draft, 901, true))
        assertNull(FormulaCompletion.take(clock, draft, 5100, false))
        assertFalse(clock.active)
    }

    @Test fun incompleteAndInvalidCannotConfirmButTimeoutStillSettles() {
        val clock = PuzzleClock()
        val draft = FormulaPreview().apply { choose(Principle.LIGHT) }
        clock.start(0)
        assertFalse(FormulaCompletion.canConfirm(clock, draft, 1000))
        assertNull(FormulaCompletion.take(clock, draft, 1000, true))
        assertTrue(clock.active)
        val invalid = completeDraft().apply { invalidateFormula() }
        assertNull(FormulaCompletion.take(clock, invalid, 2000, true))
        assertNull(FormulaCompletion.take(clock, invalid, 4999, false))
        val result = FormulaCompletion.take(clock, invalid, 5000, false)!!
        assertNull(result.spell)
        val ledger = CastManaLedger()
        val paid = ledger.pay(Pool(56, 56), 4)
        assertEquals(54, ledger.settle(paid, false).current)
        assertNull(FormulaCompletion.take(clock, invalid, 5001, false))
    }

    @Test fun pauseAndDeadlineDoNotAllowEarlyConfirmation() {
        val clock = PuzzleClock()
        val draft = completeDraft()
        clock.start(0)
        clock.pause(1000)
        assertFalse(FormulaCompletion.canConfirm(clock, draft, 9000))
        assertNull(FormulaCompletion.take(clock, draft, 9000, true))
        assertNull(FormulaCompletion.take(clock, draft, 9000, false))
        clock.resume(9000)
        assertTrue(FormulaCompletion.canConfirm(clock, draft, 12999))
        assertFalse(FormulaCompletion.canConfirm(clock, draft, 13000))
        assertNull(FormulaCompletion.take(clock, draft, 13000, true))
        assertEquals(SpellId.MIRROR, FormulaCompletion.take(clock, draft, 13000, false)!!.spell!!.id)
        assertNull(FormulaCompletion.take(clock, draft, 13001, false))
    }

    @Test fun actualSessionReceivesOneApplicationAndSameCostForEarlyOrDeadline() {
        fun run(early: Boolean): GameWorld {
            val session = VirtualSession()
            val clock = PuzzleClock()
            val draft = completeDraft()
            val ledger = CastManaLedger()
            val initial = session.world.player.manaHalf.current
            session.setPlayerMana(ledger.pay(session.world.player.manaHalf, 4))
            repeat(5) { session.setPlayerMana(ledger.pay(session.world.player.manaHalf, 2)) }
            clock.start(100)
            fun finish(now: Long, earlyRequest: Boolean): Boolean {
                val completion = FormulaCompletion.take(clock, draft, now, earlyRequest) ?: return false
                session.setPlayerMana(ledger.settle(session.world.player.manaHalf, completion.spell != null))
                completion.spell?.let { session.apply(it.id) }
                return true
            }
            assertTrue(finish(if (early) 900 else 5100, early))
            val committed = session.world
            assertEquals(initial - 14, committed.player.manaHalf.current)
            assertEquals(5, committed.player.shield.current)
            assertEquals(0, ledger.spentHalf)
            assertFalse(finish(5101, true))
            assertFalse(finish(5200, false))
            assertEquals(committed, session.world)
            return committed
        }
        assertEquals(run(true), run(false))
    }

    @Test fun readinessReturnsOnlyAfterTheNextContourIsRecognized() {
        val clock = PuzzleClock()
        val draft = completeDraft()
        clock.start(0)
        assertEquals(SpellId.MIRROR, draft.resolve()?.id)
        assertTrue(FormulaCompletion.canConfirm(clock, draft, 100))
        val continuation = listOf(Element.FIRE, Element.AIR, Element.WATER, Element.EARTH, Element.AETHER)
        continuation.forEachIndexed { index, element ->
            assertTrue(draft.add(element))
            assertEquals(index == continuation.lastIndex, FormulaCompletion.canConfirm(clock, draft, 200L + index))
        }
        assertEquals(SpellId.EXORCISM, draft.resolve()?.id)
        // The readiness predicate also resets for a new empty draft; this
        // does not activate the future multi-circle transition policy.
        draft.choose(Principle.LIFE)
        assertFalse(FormulaCompletion.canConfirm(clock, draft, 300))
    }

    @Test fun unfinishedSecondContourCannotConfirm() {
        val clock = PuzzleClock()
        val draft = completeDraft()
        assertTrue(draft.add(Element.WATER))
        clock.start(0)
        assertFalse(FormulaCompletion.canConfirm(clock, draft, 100))
        assertNull(FormulaCompletion.take(clock, draft, 100, true))
        assertTrue(clock.active)
    }
}
