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
