package io.github.devileyes.opticaldemo.game

import org.junit.Assert.*
import org.junit.Test

class ResourceCuesTest {
    private val initial = Resources(Pool(15, 20), Pool(40, 56), Pool(5, 10))
    @Test fun noChangeAndOrdinaryManaRegenAreSilent() {
        assertNull(ResourceCues.forChange(initial, initial))
        assertNull(ResourceCues.forChange(initial, initial.copy(manaHalf = Pool(42, 56))))
        assertEquals(ResourceCue.MANA_EFFECT, ResourceCues.forChange(initial, initial, true))
    }
    @Test fun healthShieldAndLimitsReflectActualChanges() {
        assertEquals(ResourceCue.HEALTH_LOSS, ResourceCues.forChange(initial, initial.copy(health = Pool(14, 20))))
        assertEquals(ResourceCue.SHIELD_BROKEN, ResourceCues.forChange(initial, initial.copy(shield = Pool(0, 10))))
        assertEquals(ResourceCue.SHIELD_LOSS, ResourceCues.forChange(initial, initial.copy(shield = Pool(4, 10))))
        assertEquals(ResourceCue.HEALTH_GAIN, ResourceCues.forChange(initial, initial.copy(health = Pool(20, 20))))
        assertEquals(ResourceCue.SHIELD_GAIN, ResourceCues.forChange(initial, initial.copy(shield = Pool(5, 15))))
        assertEquals(ResourceCue.HEALTH_LIMIT_GAIN, ResourceCues.forChange(initial, initial.copy(health = Pool(15, 25))))
    }
    @Test fun simultaneousChangesSelectSingleCue() {
        val after = initial.copy(health = Pool(12, 20), shield = Pool(0, 10))
        assertEquals(ResourceCue.HEALTH_LOSS, ResourceCues.forChange(initial, after))
    }
    @Test fun envelopeFadesWithoutAddingOrRestartingSameCue() {
        val e = CueEnvelope()
        e.show(ResourceCue.HEALTH_LOSS, 100)
        assertEquals(48, e.sample(100)?.second)
        e.show(ResourceCue.HEALTH_LOSS, 200)
        e.show(ResourceCue.HEALTH_GAIN, 210)
        assertEquals(ResourceCue.HEALTH_LOSS, e.sample(300)?.first)
        assertEquals(12, e.sample(300)?.second)
        assertNull(e.sample(500))
        e.show(ResourceCue.SHIELD_GAIN, 501)
        e.clear()
        assertNull(e.sample(502))
    }

    @Test fun envelopeResumesFromFrozenPresentationTime() {
        val e = CueEnvelope()
        e.show(ResourceCue.HEALTH_LOSS, 100L)
        e.pause(200L)
        val frozen = e.sample(200L)
        assertEquals(27, frozen?.second)
        e.show(ResourceCue.SHIELD_GAIN, 9000L)
        assertEquals(frozen, e.sample(9000L))
        e.pause(9100L)
        e.resume(9200L)
        assertEquals(frozen, e.sample(9200L))
        assertEquals(12, e.sample(9300L)?.second)
        assertNull(e.sample(9500L))
    }
}
