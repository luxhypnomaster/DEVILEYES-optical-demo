package io.github.devileyes.opticaldemo.game

/** Presentation derived only from accepted screen puzzle visits, never from physical inputs. */
object VisitRings {
    fun count(draft: FormulaPreview, element: Element): Int {
        val figures = draft.figures
        val accepted = figures.sumOf { figure -> figure.count { it == element } } +
            draft.current.count { it == element }
        // MVP section 12.1 / 03: third ring marks the first node of the entire
        // resolved two-figure puzzle, regardless of the second figure's start.
        val third = figures.size == 2 && draft.complete &&
            figures.first().firstOrNull() == element && draft.resolve() != null
        return if (third) 3 else accepted.coerceIn(0, 2)
    }
}
