package io.github.devileyes.opticaldemo.game

/** MULTICIRCLE-01 M01/M04: approved tariff A and exact accounting.
 * This module does not choose gesture transitions or resolve effects.
 * It remains separate from the live session until OPEN rules are agreed.
 */
object MultiCircleTariff {
    const val MAX_CIRCLES = 7
    fun principleHalf(circle: Int): Int {
        require(circle in 1..MAX_CIRCLES)
        return 4 * circle
    }
    fun elementHalf(circle: Int): Int {
        require(circle in 1..MAX_CIRCLES)
        return 2 * circle
    }
    fun formulaHalf(circle: Int, spell: SpellDefinition): Int =
        principleHalf(circle) + 5 * spell.figures.size * elementHalf(circle)
}

data class AccountedCircle(val number: Int, val spell: SpellDefinition, val spentHalf: Int)

/** One transaction across all accepted circles. No effect application,
 * timer policy, automatic cancellation, or compatibility decision here.
 * Only pass events accepted by the formula recognizer and approved transition policy.
 */
class MultiCircleAccounting {
    var circle = 1
        private set
    var spentHalf = 0
        private set
    private var principlePaid = false
    private var paidElements = 0
    private var closed = false
    private val buffered = mutableListOf<AccountedCircle>()
    val previousCircles: List<AccountedCircle> get() = buffered.toList()

    fun start(pool: Pool): Pool? {
        if (closed || principlePaid || pool.current < MultiCircleTariff.principleHalf(circle)) return null
        principlePaid = true
        val debit = MultiCircleTariff.principleHalf(circle)
        spentHalf += debit
        return pool.withCurrent(pool.current - debit)
    }

    /** Only accepted paid visits are recorded; free closures never call this method. */
    fun acceptPaidElement(pool: Pool): Pool? {
        if (closed || !principlePaid || paidElements >= 10) return null
        val debit = MultiCircleTariff.elementHalf(circle)
        if (pool.current < debit) return null
        paidElements++
        spentHalf += debit
        return pool.withCurrent(pool.current - debit)
    }

    private fun accounted(spell: SpellDefinition): AccountedCircle? {
        if (closed || !principlePaid || spell !in SpellCatalog.definitions ||
            paidElements != 5 * spell.figures.size) return null
        return AccountedCircle(circle, spell, MultiCircleTariff.formulaHalf(circle, spell))
    }

    /** Atomically buffer a recognized circle and pay the next principle.
     * The caller must have accepted the transition and compatibility.
     * Rejected affordability or circle limit leaves every field unchanged.
     */
    fun reserveApprovedNext(pool: Pool, recognized: SpellDefinition): Pool? {
        val completed = accounted(recognized) ?: return null
        if (circle == MultiCircleTariff.MAX_CIRCLES) return null
        val debit = MultiCircleTariff.principleHalf(circle + 1)
        if (pool.current < debit) return null
        buffered.add(completed)
        circle++
        paidElements = 0
        spentHalf += debit
        return pool.withCurrent(pool.current - debit)
    }

    /** Pure inspection. No application, payment, or consumption. */
    fun completedCandidate(recognized: SpellDefinition): List<AccountedCircle>? {
        val last = accounted(recognized) ?: return null
        return previousCircles + last
    }

    /** Consume a completed and externally approved candidate once.
     * The caller resolves compatibility and all effects; this method only
     * transfers the accounted circles and closes the debit journal.
     */
    fun takeApprovedCompletion(recognized: SpellDefinition): List<AccountedCircle>? {
        val result = completedCandidate(recognized) ?: return null
        closed = true
        buffered.clear()
        spentHalf = 0
        return result
    }

    /** Explicit ordinary failure only. Special exceptions, overflow policy,
     * exit and defeat are intentionally outside this calculation.
     * Refuse to settle when the refund cannot fit: no invented spill rule.
     */
    fun settleOrdinaryFailure(pool: Pool): Pool? {
        if (closed || !principlePaid) return null
        val refundHalf = spentHalf / 2
        check(spentHalf % 2 == 0)
        if (pool.maximum - pool.current < refundHalf) return null
        closed = true
        buffered.clear()
        spentHalf = 0
        return pool.withCurrent(pool.current + refundHalf)
    }
}
