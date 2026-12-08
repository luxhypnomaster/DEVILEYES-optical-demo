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

    @Test fun formulaPreviewReusesCatalogWithoutChangingResources() {
        val model = GameWorld().spawn("fiction-1")
        val preview = FormulaPreview()
        assertFalse(preview.add(Element.AETHER))
        preview.choose(Principle.LIGHT)
        assertFalse(preview.close())
        Element.values().forEach { assertTrue(preview.add(it)) }
        assertFalse(preview.add(Element.AETHER))
        assertTrue(preview.close())
        assertEquals(SpellId.MIRROR, preview.resolve()?.id)
        for (i in listOf(0, 2, 4, 1, 3)) {
            assertTrue(preview.add(Element.values()[i]))
        }
        assertNull(preview.resolve())
        assertTrue(preview.close())
        assertEquals(SpellId.EXORCISM, preview.resolve()?.id)
        assertFalse(preview.add(Element.AETHER))
        assertEquals(56, model.player.manaHalf.current)
        preview.clear()
        assertNull(preview.resolve())
        assertTrue(preview.figures.isEmpty())
    }

    @Test fun malformedOrderIsNotAFormula() {
        val preview = FormulaPreview()
        preview.choose(Principle.LIFE)
        for (i in listOf(0, 1, 2, 4, 3)) preview.add(Element.values()[i])
        assertTrue(preview.close())
        assertNull(preview.resolve())
    }
}
