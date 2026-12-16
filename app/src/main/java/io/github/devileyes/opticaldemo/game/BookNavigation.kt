package io.github.devileyes.opticaldemo.game

/** Presentation state only. The grimoire is read-only and has no game actions. */
class BookNavigation {
    var page: Int = 0
        private set
    val hasPrevious: Boolean get() = page > 0
    val hasNext: Boolean get() = page < 4
    fun open() { page = 0 }
    fun previous(): Boolean {
        if (!hasPrevious) return false
        page--
        return true
    }
    fun next(): Boolean {
        if (!hasNext) return false
        page++
        return true
    }
}

object MenuLabels {
    fun sessionLabel(started: Boolean): String =
        if (started) "Вернуться в игру" else "Начать игру"
}

/** Classify a horizontal page gesture; no gameplay or device input. */
object BookSwipe {
    enum class Direction { NEXT, PREVIOUS }
    fun classify(dx: Float, dy: Float, threshold: Float): Direction? {
        if (!dx.isFinite() || !dy.isFinite() || !threshold.isFinite() || threshold <= 0f) return null
        val horizontal = kotlin.math.abs(dx)
        if (horizontal < threshold || horizontal < 1.5f * kotlin.math.abs(dy)) return null
        return if (dx < 0f) Direction.NEXT else Direction.PREVIOUS
    }
}
