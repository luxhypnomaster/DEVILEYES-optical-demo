package io.github.devileyes.opticaldemo.game

/** All values are fictional game resources. Mana is stored in half-units. */
data class Pool(val current: Int, val maximum: Int) {
    init { require(maximum >= 0 && current in 0..maximum) }
    fun withCurrent(value: Int): Pool = copy(current = value.coerceIn(0, maximum))
}
data class Resources(val health: Pool, val manaHalf: Pool, val shield: Pool)
data class Creature(val id: String, val resources: Resources) {
    init { require(id.isNotBlank()) }
}
data class GameWorld(
    val player: Resources = Resources(Pool(20, 20), Pool(56, 56), Pool(0, 10)),
    val creatures: Map<String, Creature> = emptyMap(),
    val selectedId: String? = null
) {
    val selected: Creature? get() = selectedId?.let(creatures::get)
    fun spawn(id: String): GameWorld {
        require(id !in creatures)
        val creature = Creature(id, Resources(Pool(20, 20), Pool(200, 200), Pool(10, 10)))
        return copy(creatures = creatures + (id to creature), selectedId = selectedId ?: id)
    }
    fun select(id: String): GameWorld {
        require(id in creatures)
        return copy(selectedId = id)
    }
    fun replace(creature: Creature): GameWorld {
        require(creature.id in creatures)
        return copy(creatures = creatures + (creature.id to creature))
    }
}

/**
 * Screen-only formula preview, NOT the cast engine. Boundaries are explicit:
 * five distinct touches, then a separate close command. No resource changes,
 * game effects, timer, camera or device actions.
 */
class FormulaPreview {
    var principle: Principle? = null
        private set
    private val finished = mutableListOf<List<Element>>()
    private val pending = mutableListOf<Element>()
    val current: List<Element> get() = pending.toList()
    val figures: List<List<Element>> get() = finished.map { it.toList() }
    val complete: Boolean get() = pending.isEmpty() && finished.isNotEmpty()

    fun choose(value: Principle) {
        principle = value
        finished.clear()
        pending.clear()
    }
    fun clear() {
        principle = null
        finished.clear()
        pending.clear()
    }
    fun add(value: Element): Boolean {
        if (principle == null || finished.size >= 2 ||
            pending.size >= 5 || value in pending) return false
        pending.add(value)
        return true
    }
    fun close(): Boolean {
        if (pending.size != 5 || finished.size >= 2) return false
        val closed = pending.toList() + pending.first()
        finished.add(closed)
        pending.clear()
        return true
    }
    fun resolve(): SpellDefinition? {
        val p = principle ?: return null
        if (!complete) return null
        return SpellCatalog.resolve(p, figures, SpellId.values().toSet())
    }
}
