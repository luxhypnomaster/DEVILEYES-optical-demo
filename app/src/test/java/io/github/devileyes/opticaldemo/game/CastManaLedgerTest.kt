package io.github.devileyes.opticaldemo.game

import org.junit.Assert.*
import org.junit.Test

class CastManaLedgerTest {
    @Test fun oneFigureSuccessCostsSeven() {
        val ledger = CastManaLedger()
        var pool = ledger.pay(Pool(56, 56), 4)
        repeat(5) { pool = ledger.pay(pool, 2) }
        assertEquals(42, pool.current)
        assertEquals(42, ledger.settle(pool, true).current)
        assertEquals(0, ledger.spentHalf)
    }

    @Test fun incompleteAndFailedReturnHalfOfActualDebitOnlyOnce() {
        val ledger = CastManaLedger()
        var pool = ledger.pay(Pool(56, 56), 4)
        repeat(5) { pool = ledger.pay(pool, 2) }
        pool = ledger.settle(pool, false)
        assertEquals(49, pool.current)
        assertEquals(49, ledger.settle(pool, false).current)
    }

    @Test fun doubleFigureCostsTwelveAndInsufficientFundsAreRejected() {
        val ledger = CastManaLedger()
        var pool = ledger.pay(Pool(24, 56), 4)
        repeat(10) { pool = ledger.pay(pool, 2) }
        assertEquals(0, pool.current)
        assertFalse(ledger.canPay(pool, 2))
        assertEquals(12, ledger.settle(pool, false).current)
    }

    @Test fun closureIsNotPaidAndPrincipleChangeInvalidates() {
        val preview = FormulaPreview()
        preview.choose(Principle.LIGHT)
        Element.values().forEach {
            assertTrue(preview.canAddPaidElement(it))
            assertTrue(preview.add(it))
        }
        assertTrue(preview.isClosure(Element.AETHER))
        assertFalse(preview.canAddPaidElement(Element.AETHER))
        assertTrue(preview.add(Element.AETHER))
        assertNotNull(preview.resolve())
        preview.invalidateFormula()
        assertNull(preview.resolve())
    }

    @Test fun partialDebitOfThreeReturnsOneAndAHalf() {
        val ledger = CastManaLedger()
        var pool = ledger.pay(Pool(56, 56), 4)
        pool = ledger.pay(pool, 2)
        assertEquals(53, ledger.settle(pool, false).current)
    }
}
