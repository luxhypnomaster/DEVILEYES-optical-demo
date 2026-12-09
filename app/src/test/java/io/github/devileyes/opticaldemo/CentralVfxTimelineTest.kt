package io.github.devileyes.opticaldemo

import org.junit.Assert.*
import org.junit.Test

class CentralVfxTimelineTest {
    private fun started() = CentralVfxTimeline().apply {
        beginAttempt()
        finishAttempt(true, 0L)
    }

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

    @Test fun allCoreFramesKeepExactBoundariesAndFixedSize() {
        val vfx = started()
        assertEquals(1292L, CentralVfxTimeline.coreStart(31))
        assertEquals(1917L, CentralVfxTimeline.coreStart(46))
        assertEquals(2792L, CentralVfxTimeline.coreStart(67))
        for (i in 0 until 67) {
            val start = CentralVfxTimeline.coreStart(i)
            val end = CentralVfxTimeline.coreStart(i + 1)
            assertTrue(end - start in 41L..42L)
            for (time in start until end) {
                val layer = vfx.sample(time).single()
                assertEquals(CentralVfxTimeline.coreKey(i), layer.key)
                assertEquals(1f, layer.scale, 0f)
            }
        }
    }

    @Test fun finalOrderAndEndAreExact() {
        val vfx = started()
        val phases = listOf(2792L to 32, 2912L to 42, 3072L to 30, 3292L to 19)
        for ((start,id) in phases) {
            val transition = vfx.sample(start)
            assertEquals(CentralVfxTimeline.finalKey(id), transition.last().key)
            assertEquals(0f, transition.last().alpha, 0f)
            assertEquals(CentralVfxTimeline.finalKey(id), vfx.sample(start + 70L).single().key)
        }
        assertEquals(CentralVfxTimeline.coreKey(66), vfx.sample(2792).first().key)
        assertEquals(1f, vfx.sample(3592).single().alpha, 0f)
        assertTrue(vfx.sample(3791).single().alpha < .01f)
        assertTrue(vfx.sample(3792).isEmpty())
        assertTrue(vfx.sample(8000).isEmpty())
    }

    @Test fun pauseHidesAndResumePreservesElapsedTime() {
        val vfx = started()
        val before = vfx.sample(1917)
        vfx.pause(1917)
        assertTrue(vfx.sample(10000).isEmpty())
        vfx.resume(10000)
        assertEquals(before, vfx.sample(10000))
        assertTrue(vfx.sample(11875).isEmpty())
    }

    @Test fun newAttemptAndFailureClearPreviousVisual() {
        val vfx = started()
        assertFalse(vfx.sample(300).isEmpty())
        vfx.beginAttempt()
        assertTrue(vfx.sample(300).isEmpty())
        vfx.finishAttempt(false, 5300)
        assertTrue(vfx.sample(5400).isEmpty())
        vfx.beginAttempt()
        vfx.finishAttempt(true, 15300)
        assertFalse(vfx.sample(15400).isEmpty())
    }

    @Test fun duplicateResultDoesNotRestartVisual() {
        val vfx = started()
        val before = vfx.sample(850)
        vfx.finishAttempt(true, 850)
        assertEquals(before, vfx.sample(850))
        assertTrue(vfx.sample(3792).isEmpty())
    }

    @Test fun boundsAndAlphaEnvelopeDoNotDoubleThePreparedOpacity() {
        val vfx = started()
        for (time in 0L until CentralVfxTimeline.DURATION_MS) {
            val layers = vfx.sample(time)
            assertTrue(layers.size in 1..2)
            assertTrue(layers.all { it.scale in 0f..CentralVfxTimeline.MAX_SCALE && it.alpha in 0f..1f })
            assertTrue(layers.sumOf { it.alpha.toDouble() } <= 1.000001)
            if (time >= 2862L) assertTrue(layers.none { it.key.startsWith("core_clip/") })
        }
    }
}
