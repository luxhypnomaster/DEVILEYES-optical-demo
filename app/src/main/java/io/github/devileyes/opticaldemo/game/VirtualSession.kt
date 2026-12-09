package io.github.devileyes.opticaldemo.game

/** Local fictional game state only. No inputs from the camera, sensors or hardware. */
enum class ScenePhase { WAITING, SPAWN, CRAWL, EXILE_EXIT, EXILED, DEFEATED,
    DEMATERIALIZATION, ESSENCE_TRANSITION, ESSENCE_IDLE, ESSENCE_ABSORPTION, HIT, SHIELD_HIT, SHIELD_BREAK }
data class SceneSnapshot(val phase: ScenePhase, val elapsedMs: Long)

class VirtualSession {
    var world = GameWorld()
        private set
    var playerEffects: List<ActiveEffectStatus> = emptyList()
        private set
    var activeMs = 0L
        private set
    private var spawnAt = 7000L
    private var exileAt: Long? = null
    private var playerCredit = 0L
    private var creatureCredit = 0L
    var episode = 1
        private set
    var paused = false
        private set
    private var defeatedAt: Long? = null
    private var absorbedAt: Long? = null
    private var visualEvent: Pair<ScenePhase, Long>? = null

    /** Volume is independent of the current pools and the unclarified absorption award. */
    val plasmaVolumeQuarter: Int?
        get() = if (defeatedAt != null && world.selected != null)
            RysminogBase.PLASMA_VOLUME_QUARTER else null

    fun pause() { paused = true }
    fun resume() { paused = false }

    /** Single-use collection by the on-screen center tap, never a camera event. */
    fun tryAbsorb(): Boolean {
        if (paused || scene.phase != ScenePhase.ESSENCE_IDLE) return false
        val mana = world.player.manaHalf
        // Preserve the existing review award until 01GI resolves how volume maps to mana.
        setPlayerMana(mana.withCurrent(mana.current + 10))
        absorbedAt = activeMs
        return true
    }

    private fun finishEpisode() {
        val id = world.selectedId ?: return
        world = world.copy(creatures = world.creatures - id, selectedId = null)
        episode++
        defeatedAt = null
        absorbedAt = null
        exileAt = null
        visualEvent = null
        creatureCredit = 0L
        // Review assumption: the next portal starts when absorption playback ends.
        spawnAt = activeMs
    }

    val scene: SceneSnapshot
        get() {
            if (world.selected == null) return SceneSnapshot(ScenePhase.WAITING, activeMs)
            absorbedAt?.let { return SceneSnapshot(ScenePhase.ESSENCE_ABSORPTION, activeMs - it) }
            defeatedAt?.let {
                val t = (activeMs - it).coerceAtLeast(0L)
                return when {
                    t < 3000L -> SceneSnapshot(ScenePhase.DEMATERIALIZATION, t)
                    t < 6000L -> SceneSnapshot(ScenePhase.ESSENCE_TRANSITION, t - 3000L)
                    else -> SceneSnapshot(ScenePhase.ESSENCE_IDLE, t - 6000L)
                }
            }
            if (world.selected?.resources?.health?.current == 0) return SceneSnapshot(ScenePhase.DEFEATED, 0)
            exileAt?.let {
                val t = (activeMs - it).coerceAtLeast(0)
                return SceneSnapshot(if (t < 3000L) ScenePhase.EXILE_EXIT else ScenePhase.EXILED, t)
            }
            visualEvent?.let { (phase, at) ->
                val t = activeMs - at
                if (t in 0L until 3000L) return SceneSnapshot(phase, t)
            }
            val t = (activeMs - spawnAt).coerceAtLeast(0L)
            return if (t < 3000L) SceneSnapshot(ScenePhase.SPAWN, t)
                else SceneSnapshot(ScenePhase.CRAWL, t - 3000L)
        }

    fun setPlayerMana(pool: Pool) {
        world = world.copy(player = world.player.copy(manaHalf = pool))
    }
    private fun has(list: List<ActiveEffectStatus>, id: SpellId) =
        list.any { it.spellId == id && it.remainingMillis > 0L }
    private fun renew(list: List<ActiveEffectStatus>, id: SpellId, duration: Long) =
        list.filterNot { it.spellId == id } + ActiveEffectStatus(id, duration)
    private fun decay(list: List<ActiveEffectStatus>, ms: Long) =
        list.mapNotNull { if (it.remainingMillis <= ms) null else it.copy(remainingMillis = it.remainingMillis - ms) }
    private fun visibleTarget(): Creature? = world.selected?.takeIf {
        exileAt == null && it.resources.health.current > 0
    }

    /** Advance only while the host session is active. Time spent in menus is never passed here. */
    fun advance(deltaMs: Long, casting: Boolean) {
        require(deltaMs >= 0L)
        if (paused) return
        var left = deltaMs
        while (left > 0L) {
            val current = world.selected
            var dt = left
            if (current == null && activeMs < spawnAt) dt = minOf(dt, spawnAt - activeMs)
            exileAt?.let { dt = minOf(dt, it + 30000L - activeMs) }
            absorbedAt?.let { dt = minOf(dt, it + 3000L - activeMs) }
            (playerEffects + current?.activeEffects.orEmpty()).minOfOrNull { it.remainingMillis }?.let {
                dt = minOf(dt, it)
            }
            require(dt > 0L)
            val leech = current != null && current.resources.health.current > 0 &&
                has(current.activeEffects, SpellId.LEECH)
            // Rates are half-units per second. K-001 §5: +1 mana/s to the player.
            val playerRate = (if (casting) 0 else 2) +
                (if (has(playerEffects, SpellId.FLOW)) 2 else 0) + (if (leech) 2 else 0)
            playerCredit += playerRate * dt
            val playerMana = world.player.manaHalf
            val pGain = (playerCredit / 1000L).coerceAtMost(playerMana.maximum.toLong()).toInt()
            playerCredit %= 1000L
            setPlayerMana(playerMana.withCurrent(playerMana.current + pGain))
            if (world.player.manaHalf.current == world.player.manaHalf.maximum) playerCredit = 0L
            playerEffects = decay(playerEffects, dt)
            if (current != null) {
                val resources = current.resources
                // K-001 §5: subtract 2 mana/s from the existing +1 mana/s
                // base rate. Preserve the existing inactive/exiled pool rule;
                // effect timers still run during exile as before.
                val rate = if (exileAt != null || resources.health.current == 0) 0
                    else 2 - (if (leech) 4 else 0)
                creatureCredit += rate * dt
                val change = (creatureCredit / 1000L)
                    .coerceIn(-resources.manaHalf.maximum.toLong(), resources.manaHalf.maximum.toLong()).toInt()
                creatureCredit %= 1000L
                val mana = resources.manaHalf.withCurrent(resources.manaHalf.current + change)
                // Do not discard a negative fraction at full mana (or a positive fraction at zero).
                // Out-of-range fractional credits cannot accumulate beyond the existing pool bounds.
                if ((mana.current == mana.maximum && creatureCredit > 0L) ||
                    (mana.current == 0 && creatureCredit < 0L)) creatureCredit = 0L
                world = world.replace(current.copy(resources = resources.copy(manaHalf = mana),
                    activeEffects = decay(current.activeEffects, dt)))
            }
            activeMs += dt
            left -= dt
            if (absorbedAt?.let { activeMs >= it + 3000L } == true) finishEpisode()
            if (world.selected == null && activeMs >= spawnAt) {
                world = world.spawn("virtual-" + episode.toString().padStart(3, '0'))
            }
            if (visualEvent?.let { activeMs - it.second >= 3000L } == true) visualEvent = null
            exileAt?.let {
                if (activeMs >= it + 30000L) {
                    val creature = world.selected!!
                    val r = creature.resources
                    world = world.replace(creature.copy(resources = r.copy(
                        manaHalf = r.manaHalf.withCurrent(r.manaHalf.maximum),
                        shield = r.shield.withCurrent(r.shield.maximum))))
                    exileAt = null
                    spawnAt = activeMs
                    creatureCredit = 0L
                }
            }
        }
    }

    private fun damage(pool: Pool, amount: Int, base: Int): Pool {
        val loss = amount.coerceIn(0, pool.current)
        val maximum = maxOf(minOf(base, pool.maximum), pool.maximum - loss)
        return Pool((pool.current - loss).coerceAtMost(maximum), maximum)
    }
    private fun damageTarget(r: Resources, shield: Int, health: Int): Resources =
        r.copy(shield = damage(r.shield, shield, 10), health = damage(r.health, health, 20))

    /** Apply an already resolved catalog entry to the independent fictional world. */
    fun apply(id: SpellId) {
        if (paused) return
        val p = world.player
        val target = visibleTarget()
        when (id) {
            SpellId.FLOW -> playerEffects = renew(playerEffects, id, 30000L)
            SpellId.MIRROR -> world = world.copy(player = p.copy(shield = p.shield.withCurrent(p.shield.current + 5)))
            SpellId.HEALING -> world = world.copy(player = p.copy(health = p.health.withCurrent(p.health.current + 5)))
            SpellId.AEGIS -> world = world.copy(player = p.copy(shield = Pool(p.shield.current, minOf(20, p.shield.maximum + 5))))
            SpellId.HERO -> world = world.copy(player = p.copy(health = Pool(p.health.current, minOf(30, p.health.maximum + 5))))
            SpellId.CARRION_EATER -> playerEffects = renew(playerEffects, id, 60000L)
            SpellId.EXORCISM -> if (target != null) { exileAt = activeMs; visualEvent = null }
            else -> if (target != null) {
                val r = target.resources
                val s = r.shield.current
                var next = r
                var effects = target.activeEffects
                when (id) {
                    SpellId.EVIL_EYE -> next = when {
                        s == 0 -> damageTarget(r, 0, 2)
                        s < 5 -> damageTarget(r, s, 1)
                        else -> damageTarget(r, 5, 0)
                    }
                    SpellId.SCYTHE -> next = when {
                        s == 0 -> damageTarget(r, 0, 5)
                        s < 2 -> damageTarget(r, s, 2)
                        else -> damageTarget(r, 2, 0)
                    }
                    SpellId.SACRIFICE -> next = when {
                        s < 4 -> damageTarget(r, s, 10 - 3 * s)
                        else -> damageTarget(r, 4, 0)
                    }
                    SpellId.CURSE, SpellId.LEECH -> {
                        if (s > 0) next = damageTarget(r, 2, 0)
                        else effects = renew(effects, id, 30000L)
                    }
                    else -> Unit
                }
                // The bonus applies once to a damaging catalog transaction, after its base result.
                if (has(playerEffects, SpellId.CARRION_EATER) && next != r) {
                    val shieldBonus = minOf(2, next.shield.current)
                    next = damageTarget(next, shieldBonus, 2 - shieldBonus)
                }
                world = world.replace(target.copy(resources = next, activeEffects = effects))
                when {
                    next.health.current == 0 -> { defeatedAt = activeMs; visualEvent = null }
                    // Select only the presentation clip from committed fictional resource changes.
                    r.shield.current > 0 && next.shield.current == 0 -> visualEvent = ScenePhase.SHIELD_BREAK to activeMs
                    next.health.current < r.health.current -> visualEvent = ScenePhase.HIT to activeMs
                    next.shield.current < r.shield.current -> visualEvent = ScenePhase.SHIELD_HIT to activeMs
                }
            }
        }
    }
}
