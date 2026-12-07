package io.github.devileyes.opticaldemo

/** A manual UI switch, with invalidation of asynchronous results on screen exit. */
internal class ManualTorchState {
    data class Command(val token: Long, val enable: Boolean)

    private var generation = 0L
    private var active: Command? = null
    var isOn = false
        private set
    val pending: Boolean get() = active != null

    fun requestToggle(available: Boolean): Command? {
        if (!available || pending) return null
        return Command(++generation, !isOn).also { active = it }
    }

    fun isCurrent(command: Command) = active == command

    fun complete(command: Command, success: Boolean): Boolean {
        if (!isCurrent(command)) return false
        active = null
        isOn = success && command.enable
        return true
    }

    fun reset() {
        ++generation
        active = null
        isOn = false
    }
}
