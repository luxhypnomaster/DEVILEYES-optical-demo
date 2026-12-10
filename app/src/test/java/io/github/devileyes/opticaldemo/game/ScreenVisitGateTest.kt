package io.github.devileyes.opticaldemo.game

import org.junit.Assert.*
import org.junit.Test

class ScreenVisitGateTest {
    private class Input(principle: Principle) {
        val gate = ScreenVisitGate()
        val draft = FormulaPreview().apply { choose(principle) }
        val ledger = CastManaLedger()
        var pool = ledger.pay(Pool(56, 56), 4)
        var acknowledgements = 0
        fun sample(element: Element?) = gate.sample(
            element, draft.figures.size == 1 && draft.current.isEmpty()
        ) { e ->
            val accepted = when {
                draft.isClosure(e) -> draft.add(e)
                draft.canAddPaidElement(e) -> {
                    if (ledger.canPay(pool, 2) && draft.add(e)) {
                        pool = ledger.pay(pool, 2)
                        true
                    } else false
                }
                else -> draft.add(e)
            }
            if (accepted) acknowledgements++
            accepted
        }
        fun path(values: List<Element>, separate: Boolean = false) {
            for (e in values) {
                sample(null)
                assertTrue(sample(e))
                assertFalse(sample(e))
                if (separate) gate.endStroke()
            }
        }
        fun assertDouble(expectedAcknowledgements: Int = 12) {
            assertEquals(2, draft.figures.size)
            assertEquals(12, draft.resolve()?.manaCost)
            assertEquals(24, ledger.spentHalf)
            assertEquals(32, pool.current)
            assertEquals(expectedAcknowledgements, acknowledgements)
        }
    }

    private fun path(start: Int, step: Int) =
        (0..5).map { Element.values()[(start + it * step + 25) % 5] }

    @Test fun continuousDifferentStartsAllPrinciplesAndDirections() {
        for (p in Principle.values()) for (start in 0..4)
            for (firstStep in listOf(1, -1)) for (secondStep in listOf(2, -2)) {
                val input = Input(p)
                input.path(path(start, firstStep))
                input.path(path((start + 1) % 5, secondStep))
                input.assertDouble()
            }
    }

    @Test fun separatedDifferentStartsAllPrinciples() {
        for (p in Principle.values()) for (start in 0..4) {
            val input = Input(p)
            input.path(path(start, 1), separate = true)
            val a = Element.values()[start]
            val before = input.pool
            val rings = VisitRings.count(input.draft, a)
            val acks = input.acknowledgements
            assertFalse(input.sample(a))
            input.gate.endStroke()
            assertFalse(input.sample(a))
            input.gate.endStroke()
            assertEquals(before, input.pool)
            assertEquals(rings, VisitRings.count(input.draft, a))
            assertEquals(acks, input.acknowledgements)
            input.path(path((start + 1) % 5, 2), separate = true)
            input.assertDouble()
        }
    }

    @Test fun deliberateReentryStartsSharedContourWithoutLift() {
        for (p in Principle.values()) {
            val input = Input(p)
            input.path(path(0, 1))
            val a = Element.values()[0]
            assertFalse(input.sample(a))
            assertFalse(input.sample(null))
            assertTrue(input.sample(a))
            input.path(path(0, 2).drop(1))
            input.assertDouble()
            assertEquals(3, VisitRings.count(input.draft, a))
        }
    }

    @Test fun retouchLastVertexDoesNotChangeCompletedPuzzle() {
        for (p in Principle.values()) {
            val input = Input(p)
            input.path(path(0, 1))
            input.path(path(1, 2))
            val last = Element.values()[1]
            repeat(3) {
                input.gate.endStroke()
                assertFalse(input.sample(last))
            }
            input.assertDouble()
        }
    }

    @Test fun repeatedLastInOpenContourAndRejectedSampleDoNotDebit() {
        val input = Input(Principle.LIGHT)
        val a = Element.values()[0]
        val b = Element.values()[1]
        assertTrue(input.sample(a))
        input.gate.endStroke()
        assertFalse(input.sample(a))
        input.sample(null)
        assertFalse(input.sample(a))
        assertEquals(6, input.ledger.spentHalf)
        assertEquals(1, input.acknowledgements)
        assertTrue(input.sample(b))
        val gate = ScreenVisitGate()
        assertFalse(gate.sample(a, false) { false })
        assertFalse(gate.sample(a, false) { error("held sample retried") })
        gate.endStroke()
        assertTrue(gate.sample(a, false) { true })
    }

    @Test fun attemptResetClearsLastAccepted() {
        val gate = ScreenVisitGate()
        val a = Element.values()[0]
        assertTrue(gate.sample(a, false) { true })
        gate.endStroke()
        assertFalse(gate.sample(a, false) { true })
        gate.resetAttempt()
        assertTrue(gate.sample(a, false) { true })
    }

    @Test fun repeatedPrincipleSelectionDoesNotDispatchNewCast() {
        for (p in Principle.values()) {
            assertTrue(ScreenVisitGate.isNewPrinciple(null, p))
            assertFalse(ScreenVisitGate.isNewPrinciple(p, p))
            for (other in Principle.values().filter { it != p })
                assertTrue(ScreenVisitGate.isNewPrinciple(p, other))
        }
    }

    @Test fun separateSharedStartAllowsOptionalRetouchWithoutReentry() {
        for (p in Principle.values()) {
            val input = Input(p)
            input.path(path(0, 1))
            val a = Element.values()[0]
            val before = input.pool
            val rings = VisitRings.count(input.draft, a)
            val acks = input.acknowledgements
            input.gate.endStroke()
            assertFalse(input.sample(a))
            assertEquals(before, input.pool)
            assertEquals(rings, VisitRings.count(input.draft, a))
            assertEquals(acks, input.acknowledgements)
            input.path(path(0, 2).drop(1), separate = true)
            input.assertDouble(11)
        }
    }
    @Test fun sharedStartWithoutSecondTapAllPrinciplesStartsDirectionsAndStrokeModes() {
        for (p in Principle.values()) for (start in 0..4)
            for (firstStep in listOf(1, -1)) for (secondStep in listOf(2, -2))
                for (separate in listOf(false, true)) {
                    val input = Input(p)
                    input.path(path(start, firstStep), separate)
                    input.path(path(start, secondStep).drop(1), separate)
                    input.assertDouble(11)
                    assertEquals(3, VisitRings.count(input.draft, Element.values()[start]))
                    val clock = PuzzleClock()
                    clock.start(100)
                    assertFalse(clock.finishIfDue(5099))
                    assertTrue(clock.finishIfDue(5100))
                    assertNotNull(input.draft.resolve())
                    assertEquals(32, input.ledger.settle(input.pool, true).current)
                }
    }

    @Test fun distinctStartsRemainValidIncludingAmbiguousRotatedClosure() {
        for (p in Principle.values()) for (start in 0..4)
            for (other in (0..4).filter { it != start })
                for (firstStep in listOf(1, -1)) for (secondStep in listOf(2, -2)) {
                    val input = Input(p)
                    input.path(path(start, firstStep))
                    input.path(path(other, secondStep))
                    input.assertDouble()
                }
    }

    @Test fun sharedStartOpenOrWrongOrderIsNotACompleteDouble() {
        for (p in Principle.values()) {
            val input = Input(p)
            input.path(path(0, 1))
            input.path(path(0, 2).drop(1).dropLast(1))
            assertNull(input.draft.resolve())
            assertEquals(22, input.ledger.spentHalf)
            assertFalse(VisitRings.count(input.draft, Element.values()[0]) == 3)
            val bad = Input(p)
            bad.path(path(0, 1))
            bad.path(path(0, 1).drop(1))
            assertNull(bad.draft.resolve())
            assertFalse(VisitRings.count(bad.draft, Element.values()[0]) == 3)
        }
    }

}
