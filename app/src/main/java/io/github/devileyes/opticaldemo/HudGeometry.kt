package io.github.devileyes.opticaldemo

/** Pure presentation dimensions; no dependency on game state or device sensors. */
object HudGeometry {
    const val STRIPE_PX = 6
    const val GAP_PX = 3
    const val PLAYER_WIDTH_PX = 3 * STRIPE_PX + 2 * GAP_PX
    const val PORTRAITS_PER_ROW = 3

    fun railHeight(previousNominal: Int, available: Int): Int =
        (2L * previousNominal.coerceAtLeast(0)).coerceAtMost(available.coerceAtLeast(0).toLong()).toInt()

    fun cardWidth(available: Int, gap: Int, preferred: Int): Int =
        ((available - (PORTRAITS_PER_ROW - 1) * gap.coerceAtLeast(0)) / PORTRAITS_PER_ROW)
            .coerceIn(1, preferred.coerceAtLeast(1))
}
