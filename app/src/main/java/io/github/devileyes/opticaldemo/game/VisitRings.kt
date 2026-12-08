package io.github.devileyes.opticaldemo.game

/** Presentation derived only from accepted screen puzzle visits, never from physical inputs. */
object VisitRings {
    fun count(draft: FormulaPreview, element: Element): Int {
        val figures = draft.figures
        val accepted = figures.sumOf { figure -> figure.count { it == element } } +
            draft.current.count { it == element }
        // Third ring is shown only in the unambiguous common-start case of a resolved two-figure puzzle.
        // Different starts remain supported by the catalog; their third-ring convention awaits review.
        val third = figures.size == 2 && draft.complete &&
            figures.all { it.firstOrNull() == element } && draft.resolve() != null
        return if (third) 3 else accepted.coerceIn(0, 2)
    }
}
