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
