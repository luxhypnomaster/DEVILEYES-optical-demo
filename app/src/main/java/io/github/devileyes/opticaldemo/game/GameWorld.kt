package io.github.devileyes.opticaldemo.game

/** All values are fictional game resources. Mana is stored in half-units. */
data class Pool(val current: Int, val maximum: Int) {
    init { require(maximum >= 0 && current in 0..maximum) }
    fun withCurrent(value: Int): Pool = copy(current = value.coerceIn(0, maximum))
}
data class Resources(val health: Pool, val manaHalf: Pool, val shield: Pool)

/** Fixed baseline of the fictional MVP-01 creature, never its mutable pools. */
object RysminogBase {
    const val HEALTH = 20
    const val MANA_HALF = 200
    const val SHIELD = 10
    // Store the independent plasma volume in quarters to avoid rounding.
    // 100% mana + 50% health + 25% shield.
    const val PLASMA_VOLUME_QUARTER = 2 * MANA_HALF + 2 * HEALTH + SHIELD
    fun fullResources() = Resources(Pool(HEALTH, HEALTH),
        Pool(MANA_HALF, MANA_HALF), Pool(SHIELD, SHIELD))
}
/** Read-only snapshot for an existing virtual spell effect; no activation or expiry logic. */
data class ActiveEffectStatus(val spellId: SpellId, val remainingMillis: Long) {
    init { require(remainingMillis >= 0L) }
}
data class Creature(
    val id: String,
    val resources: Resources,
    val activeEffects: List<ActiveEffectStatus> = emptyList(),
    val kind: CreatureKind = CreatureKind.RYSMINOG
) {
    init { require(id.isNotBlank()) }
}
data class GameWorld(
    val player: Resources = Resources(Pool(20, 20), Pool(56, 56), Pool(0, 10)),
    val creatures: Map<String, Creature> = emptyMap(),
    val selectedId: String? = null
) {
    val selected: Creature? get() = selectedId?.let(creatures::get)
    fun spawn(id: String, kind: CreatureKind = CreatureKind.RYSMINOG): GameWorld {
        require(id !in creatures)
        val creature = Creature(id, kind.fullResources(), kind = kind)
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

/** Screen-only puzzle session. No hardware commands or world effects. */
class FormulaPreview {
    var principle: Principle? = null
        private set
    private val finished = mutableListOf<List<Element>>()
    private val pending = mutableListOf<Element>()
    private var invalid = false
    // A geometrically complete shared-start second contour can also be
    // followed by the free closing visit of its rotated representation.
    private var optionalRotatedClosure: Element? = null
    val current: List<Element> get() = pending.toList()
    val figures: List<List<Element>> get() = finished.map { it.toList() }
    val complete: Boolean get() = !invalid && pending.isEmpty() && finished.isNotEmpty()
    val active: Boolean get() = principle != null
    val hasActivatedElement: Boolean get() = pending.isNotEmpty() || finished.isNotEmpty()
    fun invalidateFormula() { if (active) invalid = true }
    fun isClosure(value: Element): Boolean =
        (pending.size == 5 && value == pending.first()) || value == optionalRotatedClosure
    fun canAddPaidElement(value: Element): Boolean = active && finished.size < 2 &&
        pending.size < 5 && value !in pending
    fun choose(value: Principle) {
        clear()
        principle = value
    }
    fun clear() {
        principle = null
        finished.clear()
        pending.clear()
        invalid = false
        optionalRotatedClosure = null
    }
    fun add(value: Element): Boolean {
        if (!active) return false
        if (finished.size >= 2) {
            if (value == optionalRotatedClosure) {
                optionalRotatedClosure = null
                return true
            }
            invalid = true
            return false
        }
        if (pending.size == 5 && value == pending.first()) {
            finished.add(pending.toList() + value)
            pending.clear()
            return true
        }
        if (value == pending.lastOrNull()) return false
        if (pending.size >= 5 || value in pending) {
            invalid = true
            return false
        }
        // The end of the first contour is already the geometric beginning
        // of a possible second contour. Do not synthesize a paid visit there.
        // On the fifth distinct actual visit, validate the entire shared-start
        // outline. This visit is paid once, exactly like any other fifth
        // distinct vertex; the geometric closure itself adds no charge.
        val shared = finished.singleOrNull()?.firstOrNull()
        if (shared != null && pending.size == 4 && value == shared &&
            FigureRecognizer.recognize(finished.single()) == Figure.PENTAGON) {
            val closed = listOf(shared) + pending + shared
            if (FigureRecognizer.recognize(closed) == Figure.PENTAGRAM) {
                optionalRotatedClosure = pending.first()
                finished.add(closed)
                pending.clear()
                return true
            }
        }
        pending.add(value)
        return true
    }
    fun resolve(): SpellDefinition? {
        val p = principle ?: return null
        if (!complete) return null
        return SpellCatalog.resolve(p, figures, SpellId.values().toSet())
    }
}
