package io.github.devileyes.opticaldemo.game

import org.junit.Assert.*
import org.junit.Test

class VisitRingsTest {
    private fun path(start: Int, step: Int) = (0..5).map { Element.values()[(start + it * step + 25) % 5] }
    private fun fresh() = FormulaPreview().apply { choose(Principle.LIGHT) }
    @Test fun ringsFollowAcceptedVisitsAndReset() {
        val d = fresh()
        val a = Element.values()[0]
        assertEquals(0, VisitRings.count(d, a))
        assertTrue(d.add(a))
        assertEquals(1, VisitRings.count(d, a))
        assertFalse(d.add(a))
        assertEquals(1, VisitRings.count(d, a))
        path(0, 1).drop(1).forEach { assertTrue(d.add(it)) }
        assertEquals(2, VisitRings.count(d, a))
        assertEquals(1, VisitRings.count(d, Element.values()[1]))
        d.clear()
        Element.values().forEach { assertEquals(0, VisitRings.count(d, it)) }
    }
    @Test fun thirdRingOnlyAfterResolvedTwoFiguresWithCommonStart() {
        val d = fresh()
        path(0, 1).forEach { assertTrue(d.add(it)) }
        path(0, 2).dropLast(1).forEach { assertTrue(d.add(it)) }
        assertEquals(2, VisitRings.count(d, Element.values()[0]))
        assertTrue(d.add(Element.values()[0]))
        assertNotNull(d.resolve())
        assertEquals(3, VisitRings.count(d, Element.values()[0]))
        Element.values().drop(1).forEach { assertEquals(2, VisitRings.count(d, it)) }
    }
    @Test fun differentStartsDoNotRestrictExistingRecognition() {
        val d = fresh()
        path(0, 1).forEach { assertTrue(d.add(it)) }
        path(1, 2).forEach { assertTrue(d.add(it)) }
        assertNotNull(d.resolve())
        Element.values().forEach {
            assertEquals(if (it == Element.values()[0]) 3 else 2, VisitRings.count(d, it))
        }
    }
    @Test fun unresolvedTwoFiguresNeverShowThirdRing() {
        val d = fresh()
        path(0, 1).forEach { assertTrue(d.add(it)) }
        path(0, 1).forEach { assertTrue(d.add(it)) }
        assertNull(d.resolve())
        Element.values().forEach { assertEquals(2, VisitRings.count(d, it)) }
    }

    @Test fun firstNodeOfWholePuzzleGetsThirdRingForAllValidStartsAndPrinciples() {
        for (p in Principle.values()) for (start in 0..4) for (other in 0..4)
            for (step in listOf(1, -1)) for (starStep in listOf(2, -2)) {
                val d = FormulaPreview().apply { choose(p) }
                path(start, step).forEach { assertTrue(d.add(it)) }
                path(other, starStep).dropLast(1).forEach { assertTrue(d.add(it)) }
                // The fifth distinct visit may already close a valid
                // common-start outline when the rotated path ends there.
                val sharedAlreadyClosed = other != start &&
                    path(other, starStep).dropLast(1).last() == Element.values()[start]
                assertEquals(sharedAlreadyClosed, d.figures.size == 2)
                Element.values().forEach {
                    assertEquals(if (sharedAlreadyClosed && it == Element.values()[start]) 3 else 2,
                        VisitRings.count(d, it))
                }
                assertTrue(d.add(Element.values()[other]))
                assertNotNull(d.resolve())
                Element.values().forEach {
                    assertEquals(if (it == Element.values()[start]) 3 else 2, VisitRings.count(d, it))
                }
                d.invalidateFormula()
                Element.values().forEach { assertEquals(2, VisitRings.count(d, it)) }
                d.clear()
                Element.values().forEach { assertEquals(0, VisitRings.count(d, it)) }
            }
    }
}
