package io.github.devileyes.opticaldemo.game

import org.junit.Assert.*
import org.junit.Test

class GameWorldTest {
    @Test fun initialResourcesAndIndependentCreatures() {
        val world = GameWorld().spawn("fiction-1").spawn("fiction-2")
        assertEquals(56, world.player.manaHalf.current)
        assertEquals(20, world.player.health.current)
        assertEquals("fiction-1", world.selected?.id)
        val first = world.creatures.getValue("fiction-1")
        val edited = world.replace(first.copy(resources = first.resources.copy(
            health = first.resources.health.withCurrent(12))))
        assertEquals(12, edited.creatures.getValue("fiction-1").resources.health.current)
        assertEquals(20, edited.select("fiction-2").selected?.resources?.health?.current)
        assertEquals(20, world.creatures.getValue("fiction-1").resources.health.current)
        assertEquals(200, first.resources.manaHalf.current)
        assertEquals(10, first.resources.shield.current)
    }

    @Test fun poolsClampAndHalfUnitsRemainExact() {
        assertEquals(10, Pool(0, 10).withCurrent(99).current)
        assertEquals(0, Pool(5, 10).withCurrent(-1).current)
        assertEquals(49, Pool(56, 56).withCurrent(49).current)
    }

    @Test fun naturalClosureAndTwoFigures() {
        val model = GameWorld().spawn("fiction-1")
        val preview = FormulaPreview()
        assertFalse(preview.add(Element.AETHER))
        preview.choose(Principle.LIGHT)
        Element.values().forEach { assertTrue(preview.add(it)) }
        assertNull(preview.resolve())
        assertTrue(preview.add(Element.AETHER))
        assertEquals(SpellId.MIRROR, preview.resolve()?.id)
        for (i in listOf(0, 2, 4, 1, 3, 0)) assertTrue(preview.add(Element.values()[i]))
        assertEquals(SpellId.EXORCISM, preview.resolve()?.id)
        assertEquals(56, model.player.manaHalf.current)
        preview.clear()
        assertNull(preview.resolve())
    }

    @Test fun earlyRepeatInvalidatesFormula() {
        val preview = FormulaPreview()
        preview.choose(Principle.LIFE)
        for (i in listOf(0, 1, 0, 2, 3, 4, 0)) preview.add(Element.values()[i])
        assertNull(preview.resolve())
    }

    @Test fun malformedOrderIsNotAFormula() {
        val preview = FormulaPreview()
        preview.choose(Principle.LIFE)
        for (i in listOf(0, 1, 2, 4, 3, 0)) preview.add(Element.values()[i])
        assertNull(preview.resolve())
    }

    @Test fun singleDeadlineAndPause() {
        val clock = PuzzleClock()
        clock.start(100)
        clock.start(1000)
        assertFalse(clock.finishIfDue(5099))
        clock.pause(3100)
        assertFalse(clock.finishIfDue(10000))
        clock.resume(10000)
        assertFalse(clock.finishIfDue(11999))
        assertTrue(clock.finishIfDue(12000))
        assertFalse(clock.finishIfDue(12001))
    }
}
