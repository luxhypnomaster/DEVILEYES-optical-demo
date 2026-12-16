package io.github.devileyes.opticaldemo.game

/** Deduplicates local touch samples across strokes within one puzzle attempt.
 * No timing, coordinate, accounting or catalog rules are owned here.
 */
class ScreenVisitGate {
    companion object {
        fun isNewPrinciple(selected: Principle?, requested: Principle): Boolean = selected != requested
    }

    private var inside: Element? = null
    private var lastAccepted: Element? = null
    private var departedInStroke = false

    /** Lift/cancel resets only the contact, not the last accepted logical visit. */
    fun endStroke() {
        inside = null
        departedInStroke = false
    }
    fun resetAttempt() {
        endStroke()
        lastAccepted = null
    }

    /**
     * The formula model can reuse the previous closure as the geometric start
     * of the next contour without a second touch. A retouch after a lift is
     * harmless and ignored; deliberate leave/re-entry remains an explicit
     * paid visit if accepted by the model.
     */
    fun sample(hit: Element?, mayStartSecond: Boolean, accept: (Element) -> Boolean): Boolean {
        if (hit == inside) return false
        if (hit == null) {
            if (inside != null && inside == lastAccepted) departedInStroke = true
            inside = null
            return false
        }
        inside = hit
        val allowed = hit != lastAccepted || (mayStartSecond && departedInStroke)
        departedInStroke = false
        if (!allowed || !accept(hit)) return false
        lastAccepted = hit
        return true
    }
}
