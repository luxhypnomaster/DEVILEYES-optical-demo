package io.github.devileyes.opticaldemo.game

import org.junit.Assert.*
import org.junit.Test

class MultiCircleAccountingTest {
    private val single = SpellCatalog.definitions.first { it.id == SpellId.FLOW }
    private val double = SpellCatalog.definitions.first { it.id == SpellId.EXORCISM }

    @Test fun allTwelveCatalogEntriesUseApprovedTariffAtEveryCircle() {
        for (n in 1..7) {
            assertEquals(4*n, MultiCircleTariff.principleHalf(n))
            assertEquals(2*n, MultiCircleTariff.elementHalf(n))
            for (spell in SpellCatalog.definitions) {
                assertEquals(2*n*spell.manaCost, MultiCircleTariff.formulaHalf(n, spell))
            }
        }
        assertEquals(392, (1..7).sumOf { MultiCircleTariff.formulaHalf(it, single) })
        assertEquals(672, (1..7).sumOf { MultiCircleTariff.formulaHalf(it, double) })
    }

    @Test fun completedTwoCirclesAreBufferedWithoutApplyingAndOrdinaryRefundIsExact() {
        val ledger = MultiCircleAccounting()
        var pool = ledger.start(Pool(100,100))!!
        repeat(5) { pool = ledger.acceptPaidElement(pool)!! }
        pool = ledger.reserveApprovedNext(pool, single)!!
        repeat(5) { pool = ledger.acceptPaidElement(pool)!! }
        assertEquals(42, ledger.spentHalf)
        assertEquals(listOf(1,2), ledger.completedCandidate(single)!!.map { it.number })
        assertEquals(58, pool.current)
        pool = ledger.settleOrdinaryFailure(pool)!!
        assertEquals(79, pool.current)
        assertEquals(0, ledger.spentHalf)
        assertTrue(ledger.previousCircles.isEmpty())
        assertNull(ledger.settleOrdinaryFailure(pool))
    }

    @Test fun partialSecondCircleRefundIsFiveAndAHalf() {
        val ledger = MultiCircleAccounting()
        var pool = ledger.start(Pool(100,100))!!
        repeat(5) { pool = ledger.acceptPaidElement(pool)!! }
        pool = ledger.reserveApprovedNext(pool, single)!!
        assertEquals(22, ledger.spentHalf)
        assertNull(ledger.completedCandidate(single))
        assertEquals(89, ledger.settleOrdinaryFailure(pool)!!.current)
    }

    @Test fun unaffordableTransitionLeavesBufferAndCostIntact() {
        val ledger = MultiCircleAccounting()
        var pool = ledger.start(Pool(20,20))!!
        repeat(5) { pool = ledger.acceptPaidElement(pool)!! }
        assertNull(ledger.reserveApprovedNext(pool, single))
        assertEquals(1, ledger.circle)
        assertEquals(14, ledger.spentHalf)
        assertTrue(ledger.previousCircles.isEmpty())
        assertEquals(6, pool.current)
    }

    @Test fun sevenCirclesNoEighthDebitAndDoubleFormulaCountsTenVisits() {
        val ledger = MultiCircleAccounting()
        var pool = ledger.start(Pool(1000,1000))!!
        for (n in 1..7) {
            repeat(10) { pool = ledger.acceptPaidElement(pool)!! }
            assertNull(ledger.acceptPaidElement(pool))
            if (n < 7) pool = ledger.reserveApprovedNext(pool, double)!!
        }
        assertEquals(672, ledger.spentHalf)
        assertEquals(7, ledger.completedCandidate(double)!!.size)
        assertNull(ledger.reserveApprovedNext(pool, double))
        assertEquals(7, ledger.circle)
        assertEquals(328, pool.current)
    }

    @Test fun approvedCompletionConsumesOnlyOnceWithoutChangingPools() {
        val ledger = MultiCircleAccounting()
        var pool = ledger.start(Pool(100,100))!!
        repeat(5) { pool = ledger.acceptPaidElement(pool)!! }
        pool = ledger.reserveApprovedNext(pool, single)!!
        assertNull(ledger.takeApprovedCompletion(single))
        repeat(5) { pool = ledger.acceptPaidElement(pool)!! }
        val completed = ledger.takeApprovedCompletion(single)!!
        assertEquals(listOf(14,28), completed.map { it.spentHalf })
        assertEquals(58, pool.current)
        assertEquals(0, ledger.spentHalf)
        assertTrue(ledger.previousCircles.isEmpty())
        assertNull(ledger.takeApprovedCompletion(single))
        assertNull(ledger.settleOrdinaryFailure(pool))
        assertNull(ledger.reserveApprovedNext(pool, single))
        assertNull(ledger.acceptPaidElement(pool))
        assertNull(ledger.start(pool))
    }

    @Test fun overflowRemainsUnresolvedRatherThanInventingSettlement() {
        val ledger = MultiCircleAccounting()
        val pool = ledger.start(Pool(20,20))!!
        assertNull(ledger.settleOrdinaryFailure(Pool(20,20)))
        assertEquals(4, ledger.spentHalf)
        assertEquals(16, pool.current) // 20 half-units minus 4 half-units.
        assertEquals(18, ledger.settleOrdinaryFailure(pool)!!.current) // exact 50% refund.
        assertNull(ledger.settleOrdinaryFailure(pool))
    }
}
