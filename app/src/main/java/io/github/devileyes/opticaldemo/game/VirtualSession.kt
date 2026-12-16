package io.github.devileyes.opticaldemo.game

/** Local fictional game state only. No inputs from the camera, sensors or hardware. */
enum class ScenePhase { WAITING, SPAWN, CRAWL, EXILE_EXIT, EXILED, DEFEATED,
    DEMATERIALIZATION, ESSENCE_TRANSITION, ESSENCE_IDLE, ESSENCE_ABSORPTION, HIT, SHIELD_HIT, SHIELD_BREAK,
    WATER_SPIT, MELEE_ATTACK }
data class SceneSnapshot(val phase: ScenePhase, val elapsedMs: Long, val distanceMilli: Int = 100000)

class VirtualSession(
    initialProfile: CharacterProfile = CharacterProfile(),
    private val onProfileChanged: (CharacterProfile) -> Unit = {}
) {
    var profile = initialProfile
        private set
    var world = GameWorld(player = profile.initialResources())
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
    private var actionVisual: Pair<ScenePhase, Long>? = null

    // All values below belong only to the local fictional encounter.
    // 100000 milli-units means virtual distance 100, never a physical distance.
    var distanceMilli = 100000
        private set
    val playerDefeated: Boolean get() = world.player.health.current == 0
    var playerDamageEvents = 0L
        private set
    private enum class Activity { DORMANT, PREPARING, APPROACHING, CONTACT }
    private var activity = Activity.DORMANT
    // Store action time in half-ms units: curse slows progress by exactly half.
    private var actionProgress = 0L

    private fun activityAt(c: Creature?): Activity = when {
        playerDefeated || c == null || c.resources.health.current == 0 ||
            exileAt != null || activeMs < spawnAt + 3000L -> Activity.DORMANT
        c.resources.manaHalf.current >= 14 -> Activity.PREPARING
        distanceMilli > 0 -> Activity.APPROACHING
        else -> Activity.CONTACT
    }
    private fun syncActivity() {
        val next = activityAt(world.selected)
        if (next != activity) {
            activity = next
            actionProgress = 0L
        }
    }
    private fun resetActivity() {
        activity = Activity.DORMANT
        actionProgress = 0L
        actionVisual = null
    }

    private fun ceilDiv(n: Long, d: Long): Long = (n + d - 1L) / d

    /** Rendering never initiates a fictional resource transaction. */
    private fun recordAction(phase: ScenePhase) {
        // REVIEW: do not restart an unfinished same-type 3s decorative clip
        // when a 2s contact event occurs; game events continue independently.
        val old = actionVisual
        if (old == null || old.first != phase || activeMs - old.second >= 3000L)
            actionVisual = phase to activeMs
    }
    /** Menu-only progression is explicitly separate from the active formula. */
    fun allocate(direction: DevelopmentDirection): Boolean {
        val next = profile.spend(direction) ?: return false
        if (!playerDefeated) {
            val p = world.player
            fun increase(pool: Pool, amount: Int) = Pool(
                pool.current + amount, pool.maximum + amount)
            val resources = when(direction) {
                DevelopmentDirection.HEALTH -> p.copy(health = increase(p.health, 1))
                DevelopmentDirection.SHIELD -> p.copy(shield = increase(p.shield, 1))
                DevelopmentDirection.MANA -> p.copy(manaHalf = increase(p.manaHalf, 2))
                else -> p
            }
            world = world.copy(player = resources)
        }
        profile = next
        onProfileChanged(profile)
        return true
    }

    private fun creditVictory() {
        // The currently implemented fictional creature has level 1.
        // Its future level/scaling is a separate REVIEW decision.
        val next = profile.awardVictory(profile.sessionSerial, episode, 1)
        if (next == profile) return
        val leveledUp = next.level > profile.level
        profile = next
        if (leveledUp) {
            val p = world.player
            world = world.copy(player = p.copy(
                health = p.health.withCurrent(p.health.maximum),
                shield = p.shield.withCurrent(p.shield.maximum),
                manaHalf = p.manaHalf.withCurrent(p.manaHalf.maximum)))
            playerCredit = 0L
        }
        onProfileChanged(profile)
    }

    private fun commitPlayerChange(next: Resources, phase: ScenePhase) {
        val before = world.player
        world = world.copy(player = next)
        if (next.health.current < before.health.current || next.shield.current < before.shield.current)
            playerDamageEvents++
        if (!playerDefeated) recordAction(phase)
        else resetActivity()
    }
    private fun commitWater() {
        val c = world.selected ?: return
        val mana = c.resources.manaHalf
        if (mana.current < 14 || activityAt(c) != Activity.PREPARING) return
        world = world.replace(c.copy(resources = c.resources.copy(
            manaHalf = mana.withCurrent(mana.current - 14))))
        val p = world.player
        // REVIEW boundary: "shield or HP"; no extra overflow rule is added.
        val next = if (p.shield.current > 0) damagePlayer(p, 2, 0)
            else damagePlayer(p, 0, 2)
        commitPlayerChange(next, ScenePhase.WATER_SPIT)
    }
    private fun commitContact() {
        if (activityAt(world.selected) != Activity.CONTACT) return
        commitPlayerChange(damagePlayer(world.player, 0, 1), ScenePhase.MELEE_ATTACK)
    }

    /** Volume is independent of the current pools and the unclarified absorption award. */
    val plasmaVolumeQuarter: Int?
        get() = if (defeatedAt != null && world.selected != null)
            RysminogBase.PLASMA_VOLUME_QUARTER else null

    fun pause() { paused = true }
    fun resume() { if (!playerDefeated) paused = false }

    /** Collection eligibility belongs to the fictional resource model, not the cast clock. */
    val canAbsorb: Boolean
        get() = !paused && !playerDefeated && scene.phase == ScenePhase.ESSENCE_IDLE

    /** Single-use collection by the on-screen center tap, never a camera event. */
    fun tryAbsorb(): Boolean {
        if (!canAbsorb) return false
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
        distanceMilli = 100000
        resetActivity()
        // Review assumption: the next portal starts when absorption playback ends.
        spawnAt = activeMs
    }

    val scene: SceneSnapshot
        get() {
            fun snap(phase: ScenePhase, elapsed: Long) = SceneSnapshot(phase, elapsed, distanceMilli)
            if (playerDefeated || world.selected == null) return snap(ScenePhase.WAITING, activeMs)
            absorbedAt?.let { return snap(ScenePhase.ESSENCE_ABSORPTION, activeMs - it) }
            defeatedAt?.let {
                val t = (activeMs - it).coerceAtLeast(0L)
                return when {
                    t < 3000L -> snap(ScenePhase.DEMATERIALIZATION, t)
                    t < 6000L -> snap(ScenePhase.ESSENCE_TRANSITION, t - 3000L)
                    else -> snap(ScenePhase.ESSENCE_IDLE, t - 6000L)
                }
            }
            if (world.selected?.resources?.health?.current == 0) return snap(ScenePhase.DEFEATED, 0)
            exileAt?.let {
                val t = (activeMs - it).coerceAtLeast(0)
                return snap(if (t < 3000L) ScenePhase.EXILE_EXIT else ScenePhase.EXILED, t)
            }
            // Existing damage-reaction artwork takes presentation precedence.
            // Neither visual queue is an input to the resource scheduler.
            visualEvent?.let { (phase, at) ->
                val t = activeMs - at
                if (t in 0L until 3000L) return snap(phase, t)
            }
            actionVisual?.let { (phase, at) ->
                val t = activeMs - at
                if (t in 0L until 3000L) return snap(phase, t)
            }
            val t = (activeMs - spawnAt).coerceAtLeast(0L)
            return if (t < 3000L) snap(ScenePhase.SPAWN, t)
                else snap(ScenePhase.CRAWL, t - 3000L)
        }

    fun setPlayerMana(pool: Pool) {
        if (!playerDefeated) world = world.copy(player = world.player.copy(manaHalf = pool))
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
        if (paused || playerDefeated) return
        var left = deltaMs
        while (left > 0L && !playerDefeated) {
            syncActivity()
            val mode = activity
            val current = world.selected
            val leech = current != null && current.resources.health.current > 0 &&
                has(current.activeEffects, SpellId.LEECH)
            val rate = if (current == null || exileAt != null || current.resources.health.current == 0) 0
                else (if (mode == Activity.PREPARING) 0 else 2) - (if (leech) 4 else 0)
            val speed = if (has(current?.activeEffects.orEmpty(), SpellId.CURSE)) 1L else 2L
            var dt = left
            if (current == null && activeMs < spawnAt) dt = minOf(dt, spawnAt - activeMs)
            if (current != null && exileAt == null && current.resources.health.current > 0 &&
                activeMs < spawnAt + 3000L)
                dt = minOf(dt, spawnAt + 3000L - activeMs)
            exileAt?.let { dt = minOf(dt, it + 30000L - activeMs) }
            absorbedAt?.let { dt = minOf(dt, it + 3000L - activeMs) }
            (playerEffects + current?.activeEffects.orEmpty()).minOfOrNull { it.remainingMillis }?.let {
                dt = minOf(dt, it)
            }
            // Split at resource changes so thresholds do not depend on host frame size.
            if (current != null && mode != Activity.DORMANT) {
                val mana = current.resources.manaHalf
                if (rate > 0 && mana.current < mana.maximum)
                    dt = minOf(dt, ceilDiv(1000L - creatureCredit, rate.toLong()))
                if (rate < 0 && mana.current > 0)
                    dt = minOf(dt, ceilDiv(1000L + creatureCredit, -rate.toLong()))
            }
            when (mode) {
                Activity.PREPARING -> dt = minOf(dt, ceilDiv(10000L - actionProgress, speed))
                // REVIEW: first contact event after one complete contact interval;
                // instantaneous first event is not asserted as an approved rule.
                Activity.CONTACT -> dt = minOf(dt, ceilDiv(4000L - actionProgress, speed))
                Activity.APPROACHING -> dt = minOf(dt, ceilDiv(distanceMilli.toLong(), 7L))
                Activity.DORMANT -> Unit
            }
            require(dt > 0L)
            // Rates are half-units per second. K-001 §5: +1 mana/s to the player.
            // Tenths of a unit per second, integrated in milliseconds.
            // One existing half-unit pool increment costs 5000 credit.
            // Preserve fractional progress; only the natural rate pauses during a cast.
            val playerRate = (if (casting) 0L else profile.regenTenths) +
                (if (has(playerEffects, SpellId.FLOW)) 10 else 0) + (if (leech) 10 else 0)
            val playerMana = world.player.manaHalf
            val room = (playerMana.maximum - playerMana.current).toLong() * 5000L
            val remaining = (room - playerCredit).coerceAtLeast(0L)
            // Bound before multiplication: no overflow or accumulated credit at capacity.
            if (playerRate > 0L && dt >= ceilDiv(remaining, playerRate)) playerCredit = room
            else playerCredit += playerRate * dt
            val pGain = (playerCredit / 5000L).toInt()
            playerCredit %= 5000L
            setPlayerMana(playerMana.withCurrent(playerMana.current + pGain))
            if (world.player.manaHalf.current == world.player.manaHalf.maximum) playerCredit = 0L
            playerEffects = decay(playerEffects, dt)
            if (current != null) {
                val resources = current.resources
                // K-001: base +1/s is suspended during virtual preparation;
                // the existing leech modifier is independent of the base rate.
                // Exile keeps its prior pool behavior and continues effect timers.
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
            when (mode) {
                Activity.APPROACHING -> distanceMilli = (distanceMilli - 7L * dt).coerceAtLeast(0L).toInt()
                Activity.PREPARING, Activity.CONTACT -> actionProgress += speed * dt
                Activity.DORMANT -> Unit
            }
            activeMs += dt
            left -= dt
            // REVIEW ordering: commit elapsed resource changes before checking
            // eligibility at the action boundary. The UI never supplies eligibility.
            if (mode == Activity.PREPARING && actionProgress >= 10000L) {
                actionProgress = 0L
                commitWater()
            } else if (mode == Activity.CONTACT && actionProgress >= 4000L) {
                actionProgress = 0L
                commitContact()
            }
            if (playerDefeated) break
            if (absorbedAt?.let { activeMs >= it + 3000L } == true) finishEpisode()
            if (world.selected == null && activeMs >= spawnAt) {
                distanceMilli = 100000
                resetActivity()
                world = world.spawn("virtual-" + episode.toString().padStart(3, '0'))
            }
            if (visualEvent?.let { activeMs - it.second >= 3000L } == true) visualEvent = null
            if (actionVisual?.let { activeMs - it.second >= 3000L } == true) actionVisual = null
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
                    distanceMilli = 100000
                    resetActivity()
                }
            }
            syncActivity()
        }
    }

    private fun damage(pool: Pool, amount: Int, base: Int): Pool {
        val loss = amount.coerceIn(0, pool.current)
        val maximum = maxOf(minOf(base, pool.maximum), pool.maximum - loss)
        return Pool((pool.current - loss).coerceAtMost(maximum), maximum)
    }
    private fun damageTarget(r: Resources, shield: Int, health: Int): Resources =
        r.copy(shield = damage(r.shield, shield, 10), health = damage(r.health, health, 20))
    private fun damagePlayer(r: Resources, shield: Int, health: Int): Resources =
        r.copy(shield = damage(r.shield, shield, profile.shieldBase),
            health = damage(r.health, health, profile.healthBase))

    /** Apply an already resolved catalog entry to the independent fictional world. */
    fun apply(id: SpellId) {
        if (paused || playerDefeated) return
        val p = world.player
        val target = visibleTarget()
        when (id) {
            SpellId.FLOW -> playerEffects = renew(playerEffects, id, 30000L)
            SpellId.MIRROR -> world = world.copy(player = p.copy(shield = p.shield.withCurrent(p.shield.current + 5)))
            SpellId.HEALING -> world = world.copy(player = p.copy(health = p.health.withCurrent(p.health.current + 5)))
            SpellId.AEGIS -> world = world.copy(player = p.copy(shield = Pool(p.shield.current, minOf(profile.shieldBase.toLong() + 10L, p.shield.maximum.toLong() + 5L).toInt())))
            SpellId.HERO -> world = world.copy(player = p.copy(health = Pool(p.health.current, minOf(profile.healthBase.toLong() + 10L, p.health.maximum.toLong() + 5L).toInt())))
            SpellId.CARRION_EATER -> playerEffects = renew(playerEffects, id, 60000L)
            SpellId.EXORCISM -> if (target != null) {
                exileAt = activeMs
                visualEvent = null
                resetActivity()
            }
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
                    next.health.current == 0 -> {
                        defeatedAt = activeMs
                        visualEvent = null
                        resetActivity()
                        creditVictory()
                    }
                    // Select only the presentation clip from committed fictional resource changes.
                    r.shield.current > 0 && next.shield.current == 0 -> visualEvent = ScenePhase.SHIELD_BREAK to activeMs
                    next.health.current < r.health.current -> visualEvent = ScenePhase.HIT to activeMs
                    next.shield.current < r.shield.current -> visualEvent = ScenePhase.SHIELD_HIT to activeMs
                }
            }
        }
    }
}
