package io.github.devileyes.opticaldemo.game

/** Pure fictional puzzle data; no Android, camera, sensors or device actions. */
enum class Principle { LIGHT, LIFE, DARKNESS, DEATH }
enum class Element { AETHER, WATER, FIRE, EARTH, AIR }
enum class Figure { PENTAGON, PENTAGRAM }

enum class SpellId {
    FLOW, MIRROR, EXORCISM, HEALING, AEGIS, HERO,
    EVIL_EYE, CURSE, LEECH, SCYTHE, CARRION_EATER, SACRIFICE
}

data class SpellDefinition(
    val id: SpellId,
    val principle: Principle,
    val figures: List<Figure>,
    val displayName: String
) {
    // Cost of a completed formula. Closure is not an extra paid node.
    val manaCost: Int get() = 2 + 5 * figures.size
}

object FigureRecognizer {
    /**
     * A closed figure is supplied explicitly as five distinct vertices followed
     * by the starting vertex. This does not decide UI gesture boundaries.
     */
    fun recognize(closedVertices: List<Element>): Figure? {
        if (closedVertices.size != 6 || closedVertices.first() != closedVertices.last()) return null
        if (closedVertices.take(5).toSet().size != 5) return null
        val steps = closedVertices.zipWithNext { a, b ->
            (b.ordinal - a.ordinal + 5) % 5
        }
        if (steps.distinct().size != 1) return null
        return when (steps.first()) {
            1, 4 -> Figure.PENTAGON
            2, 3 -> Figure.PENTAGRAM
            else -> null
        }
    }
}

object SpellCatalog {
    private val pentagon = listOf(Figure.PENTAGON)
    private val pentagram = listOf(Figure.PENTAGRAM)
    private val doubleFigure = listOf(Figure.PENTAGON, Figure.PENTAGRAM)

    val definitions = listOf(
        SpellDefinition(SpellId.FLOW, Principle.LIGHT, pentagram, "Поток"),
        SpellDefinition(SpellId.MIRROR, Principle.LIGHT, pentagon, "Зеркало"),
        SpellDefinition(SpellId.EXORCISM, Principle.LIGHT, doubleFigure, "Экзорцизм"),
        SpellDefinition(SpellId.HEALING, Principle.LIFE, pentagram, "Лечение"),
        SpellDefinition(SpellId.AEGIS, Principle.LIFE, pentagon, "Эгида"),
        SpellDefinition(SpellId.HERO, Principle.LIFE, doubleFigure, "Богатырь"),
        SpellDefinition(SpellId.EVIL_EYE, Principle.DARKNESS, pentagram, "Сглаз"),
        SpellDefinition(SpellId.CURSE, Principle.DARKNESS, pentagon, "Проклятие"),
        SpellDefinition(SpellId.LEECH, Principle.DARKNESS, doubleFigure, "Пиявка"),
        SpellDefinition(SpellId.SCYTHE, Principle.DEATH, pentagram, "Коса"),
        SpellDefinition(SpellId.CARRION_EATER, Principle.DEATH, pentagon, "Трупоед"),
        SpellDefinition(SpellId.SACRIFICE, Principle.DEATH, doubleFigure, "Жертва")
    )

    /** Only classify; no effects are applied. Known spells are supplied by the game. */
    fun resolve(
        principle: Principle,
        closedFigures: List<List<Element>>,
        known: Set<SpellId>
    ): SpellDefinition? {
        val figures = closedFigures.map { FigureRecognizer.recognize(it) ?: return null }
        return definitions.singleOrNull {
            it.principle == principle && it.figures == figures && it.id in known
        }
    }
}
