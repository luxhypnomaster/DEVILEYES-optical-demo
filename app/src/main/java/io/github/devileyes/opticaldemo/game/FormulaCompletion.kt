package io.github.devileyes.opticaldemo.game

/** One-shot completion of a local virtual puzzle. Never pays or applies a spell. */
object FormulaCompletion {
    data class Result(val spell: SpellDefinition?)

    fun canConfirm(clock: PuzzleClock, draft: FormulaPreview, now: Long): Boolean =
        clock.canFinishEarly(now) && draft.resolve() != null

    fun take(clock: PuzzleClock, draft: FormulaPreview, now: Long, early: Boolean): Result? {
        if (early) {
            if (!clock.canFinishEarly(now)) return null
            val spell = draft.resolve() ?: return null
            return if (clock.finishEarly(now)) Result(spell) else null
        }
        return if (clock.finishIfDue(now)) Result(draft.resolve()) else null
    }
}
