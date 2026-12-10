package io.github.devileyes.opticaldemo.game

import org.junit.Assert.*
import org.junit.Test

class SpellCatalogTest {
    private fun closed(start: Int, step: Int): List<Element> =
        (0..5).map { Element.values()[(start + it * step + 25) % 5] }

    @Test fun rotationsAndDirections() {
        for (start in 0..4) {
            for (step in listOf(1, -1)) {
                assertEquals(Figure.PENTAGON, FigureRecognizer.recognize(closed(start, step)))
            }
            for (step in listOf(2, -2)) {
                assertEquals(Figure.PENTAGRAM, FigureRecognizer.recognize(closed(start, step)))
            }
        }
    }

    @Test fun rejectsOpenAndMalformedFigures() {
        assertNull(FigureRecognizer.recognize(closed(0, 1).dropLast(1)))
        assertNull(FigureRecognizer.recognize(listOf(
            Element.AETHER, Element.WATER, Element.FIRE, Element.AIR,
            Element.EARTH, Element.AETHER
        )))
        assertNull(FigureRecognizer.recognize(List(6) { Element.AETHER }))
    }

    @Test fun allTwelveFormulasAndCosts() {
        val expected = mapOf(
            Principle.LIGHT to listOf(SpellId.MIRROR, SpellId.FLOW, SpellId.EXORCISM),
            Principle.LIFE to listOf(SpellId.AEGIS, SpellId.HEALING, SpellId.HERO),
            Principle.DARKNESS to listOf(SpellId.CURSE, SpellId.EVIL_EYE, SpellId.LEECH),
            Principle.DEATH to listOf(SpellId.CARRION_EATER, SpellId.SCYTHE, SpellId.SACRIFICE)
        )
        val known = SpellId.values().toSet()
        assertEquals(12, SpellCatalog.definitions.size)
        assertEquals(known, SpellCatalog.definitions.map { it.id }.toSet())
        for ((principle, ids) in expected) {
            for (start in 0..4) {
                val pentagon = closed(start, -1)
                val star = closed((start + 1) % 5, 2)
                val inputs = listOf(listOf(pentagon), listOf(star), listOf(pentagon, star))
                for ((i, figures) in inputs.withIndex()) {
                    val result = SpellCatalog.resolve(principle, figures, known)
                    assertEquals(ids[i], result?.id)
                    assertEquals(if (i == 2) 12 else 7, result?.manaCost)
                }
                assertNull(SpellCatalog.resolve(principle, listOf(star, pentagon), known))
                assertNull(SpellCatalog.resolve(principle, listOf(pentagon, pentagon), known))
                assertNull(SpellCatalog.resolve(principle, listOf(star), emptySet()))
            }
        }
    }

    @Test fun noPartialOrAdditionalFigures() {
        val known = SpellId.values().toSet()
        assertNull(SpellCatalog.resolve(Principle.LIGHT, emptyList(), known))
        assertNull(SpellCatalog.resolve(Principle.LIGHT,
            listOf(closed(0, 1), closed(0, 2).dropLast(1)), known))
        assertNull(SpellCatalog.resolve(Principle.LIGHT,
            listOf(closed(0, 1), closed(0, 2), closed(0, 1)), known))
    }
}
