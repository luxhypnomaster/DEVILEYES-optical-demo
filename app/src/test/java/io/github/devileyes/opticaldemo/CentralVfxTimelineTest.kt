package io.github.devileyes.opticaldemo

import org.junit.Assert.*
import org.junit.Test

class CentralVfxTimelineTest {
    private fun started() = CentralVfxTimeline().apply {
        beginAttempt()
        finishAttempt(true, 0L)
    }

    private fun atAuthored(ms: Long): Long =
        (ms + CentralVfxTimeline.PLAYBACK_SPEED - 1L) / CentralVfxTimeline.PLAYBACK_SPEED

    @Test fun noPlaybackBeforeSuccessfulResultOrAfterFailure() {
        val vfx = CentralVfxTimeline()
        assertTrue(vfx.sample(0).isEmpty())
        vfx.beginAttempt()
        assertTrue(vfx.sample(4999).isEmpty())
        vfx.finishAttempt(false, 5000)
        assertTrue(vfx.sample(5200).isEmpty())
        vfx.finishAttempt(true, 5300)
        assertTrue(vfx.sample(5500).isEmpty())
    }

    @Test fun allCoreFramesKeepAuthoredOrderAndFixedSizeAtTripleSpeed() {
        val vfx = started()
        assertEquals(3L, CentralVfxTimeline.PLAYBACK_SPEED)
        assertEquals(3792L, CentralVfxTimeline.AUTHORED_DURATION_MS)
        assertEquals(1264L, CentralVfxTimeline.DURATION_MS)
        assertEquals(1292L, CentralVfxTimeline.coreStart(31))
        assertEquals(1917L, CentralVfxTimeline.coreStart(46))
        assertEquals(2792L, CentralVfxTimeline.coreStart(67))
        val seen = linkedSetOf<String>()
        for (i in 0 until 67) {
            val start = atAuthored(CentralVfxTimeline.coreStart(i))
            val end = atAuthored(CentralVfxTimeline.coreStart(i + 1))
            assertTrue(end - start in 13L..14L)
            for (time in start until end) {
                val layer = vfx.sample(time).single()
                assertEquals(CentralVfxTimeline.coreKey(i), layer.key)
                assertEquals(1f, layer.scale, 0f)
                seen.add(layer.key)
            }
        }
        assertEquals((0 until 67).map { CentralVfxTimeline.coreKey(it) }, seen.toList())
    }

    @Test fun finalOrderAndEndAreExactAtTripleSpeed() {
        val vfx = started()
        val phases = listOf(2792L to 32, 2912L to 42, 3072L to 30, 3292L to 19)
        for ((start,id) in phases) {
            val transition = vfx.sample(atAuthored(start))
            assertEquals(CentralVfxTimeline.finalKey(id), transition.last().key)
            assertTrue(transition.last().alpha < .01f)
            assertEquals(CentralVfxTimeline.finalKey(id), vfx.sample(atAuthored(start + 70L)).single().key)
        }
        // At the first accelerated boundary the authored last frame is still
        // present for the start of the dissolve; query a separate timeline.
        assertEquals(CentralVfxTimeline.coreKey(66), started().sample(atAuthored(2792)).first().key)
        assertTrue(vfx.sample(atAuthored(3592)).single().alpha > .99f)
        assertTrue(vfx.sample(1263).single().alpha < .01f)
        assertTrue(vfx.sample(1264).isEmpty())
        assertTrue(vfx.sample(8000).isEmpty())
    }

    @Test fun pauseHidesAndResumePreservesElapsedTime() {
        val vfx = started()
        val before = vfx.sample(639)
        vfx.pause(639)
        assertTrue(vfx.sample(10000).isEmpty())
        vfx.resume(10000)
        assertEquals(before, vfx.sample(10000))
        assertFalse(vfx.sample(10624).isEmpty())
        assertTrue(vfx.sample(10625).isEmpty())
    }

    @Test fun newInputAndFailedResultNeverInterruptPreviousVisual() {
        val vfx = started()
        val control = started()
        for (time in 1L until 1264L) {
            if (time == 20L || time == 40L || time == 80L || time == 1200L) vfx.beginAttempt()
            if (time == 60L || time == 100L) vfx.finishAttempt(false, time)
            assertEquals(control.sample(time), vfx.sample(time))
        }
        assertTrue(vfx.sample(1264).isEmpty())
        vfx.finishAttempt(true, 6200)
        assertFalse(vfx.sample(6300).isEmpty())
        assertTrue(vfx.sample(7464).isEmpty())
    }

    @Test fun duplicateAndOverlappingResultDoNotRestartVisual() {
        val vfx = started()
        val before = vfx.sample(283)
        vfx.finishAttempt(true, 283)
        assertEquals(before, vfx.sample(283))
        vfx.beginAttempt()
        vfx.finishAttempt(true, 283)
        assertEquals(before, vfx.sample(283))
        assertTrue(vfx.sample(1264).isEmpty())
        vfx.beginAttempt()
        vfx.finishAttempt(true, 5000)
        assertFalse(vfx.sample(5100).isEmpty())
    }

    @Test fun explicitSessionResetClearsPlaybackAndResultGate() {
        val vfx = started()
        vfx.beginAttempt()
        vfx.pause(100)
        vfx.resetSession()
        vfx.resume(9000)
        vfx.finishAttempt(true, 9000)
        assertTrue(vfx.sample(9000).isEmpty())
        vfx.beginAttempt()
        vfx.finishAttempt(true, 10000)
        assertFalse(vfx.sample(10100).isEmpty())
    }

    @Test fun boundsAndAlphaEnvelopeDoNotDoubleThePreparedOpacity() {
        val vfx = started()
        for (time in 0L until CentralVfxTimeline.DURATION_MS) {
            val layers = vfx.sample(time)
            assertTrue(layers.size in 1..2)
            assertTrue(layers.all { it.scale in 0f..CentralVfxTimeline.MAX_SCALE && it.alpha in 0f..1f })
            assertTrue(layers.sumOf { it.alpha.toDouble() } <= 1.000001)
            if (time >= atAuthored(2862L)) assertTrue(layers.none { it.key.startsWith("core_clip/") })
        }
    }
}
