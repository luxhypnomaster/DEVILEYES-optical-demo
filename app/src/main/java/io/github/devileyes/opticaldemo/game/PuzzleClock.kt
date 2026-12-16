package io.github.devileyes.opticaldemo.game

/** A local puzzle countdown. Elapsed time excludes intervals spent paused. */
class PuzzleClock(private val durationMs: Long = 5000L) {
    init { require(durationMs > 0) }
    private var accumulated = 0L
    private var runningSince: Long? = null
    var active = false
        private set
    fun start(now: Long) {
        if (active) return
        accumulated = 0
        runningSince = now
        active = true
    }
    private fun elapsed(now: Long): Long =
        (accumulated + (runningSince?.let { (now - it).coerceAtLeast(0L) } ?: 0L))
            .coerceAtMost(durationMs)
    fun progress(now: Long): Float =
        if (active) elapsed(now).toFloat() / durationMs else 0f
    fun pause(now: Long) {
        if (!active) return
        accumulated = elapsed(now)
        runningSince = null
    }
    fun resume(now: Long) {
        if (active && runningSince == null) runningSince = now
    }
    fun canFinishEarly(now: Long): Boolean =
        active && runningSince != null && elapsed(now) < durationMs

    /** Consume the active countdown once, without changing its normal deadline. */
    internal fun finishEarly(now: Long): Boolean {
        if (!canFinishEarly(now)) return false
        clear()
        return true
    }

    fun finishIfDue(now: Long): Boolean {
        if (!active || runningSince == null || elapsed(now) < durationMs) return false
        clear()
        return true
    }
    fun clear() {
        active = false
        accumulated = 0
        runningSince = null
    }
}
