package io.github.devileyes.opticaldemo.game

/** Presentation-independent accounting for a local fictional formula. Half-units are exact. */
class CastManaLedger {
    var spentHalf: Int = 0
        private set
    fun canPay(pool: Pool, costHalf: Int): Boolean = pool.current >= costHalf
    fun pay(pool: Pool, costHalf: Int): Pool {
        require(costHalf == 2 || costHalf == 4)
        require(canPay(pool, costHalf))
        spentHalf += costHalf
        return pool.withCurrent(pool.current - costHalf)
    }
    /** Atomic cancel-and-start before the first successful element. */
    fun restartPrinciple(pool: Pool): Pool? {
        val refund = spentHalf / 2
        val available = pool.withCurrent(pool.current + refund)
        if (!canPay(available, 4)) return null
        spentHalf = 0
        return pay(available, 4)
    }
    fun settle(pool: Pool, success: Boolean): Pool {
        val refund = if (success) 0 else spentHalf / 2
        spentHalf = 0
        return pool.withCurrent(pool.current + refund)
    }
}
