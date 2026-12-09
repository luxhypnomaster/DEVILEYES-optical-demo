package io.github.devileyes.opticaldemo

import org.junit.Assert.*
import org.junit.Test

class CentralVfxTimelineTest {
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

    @Test fun finiteArtworkSequenceAndNoLoop() {
        val vfx = CentralVfxTimeline()
        vfx.beginAttempt()
        vfx.finishAttempt(true, 5000)
        val expected = listOf(
            180L to CentralVfxTimeline.Art.CORE,
            480L to CentralVfxTimeline.Art.MEDIUM,
            850L to CentralVfxTimeline.Art.SPHERE,
            1320L to CentralVfxTimeline.Art.MEDIUM,
            1510L to CentralVfxTimeline.Art.CORE,
            1600L to CentralVfxTimeline.Art.POINT,
            1900L to CentralVfxTimeline.Art.BLOOM,
            2200L to CentralVfxTimeline.Art.RINGS_B,
            2500L to CentralVfxTimeline.Art.RINGS_A,
            2750L to CentralVfxTimeline.Art.FADE_RINGS
        )
        expected.forEach { (elapsed, art) ->
            assertEquals(art, vfx.sample(5000 + elapsed).maxByOrNull { it.alpha }?.art)
        }
        assertFalse(vfx.sample(7999).isEmpty())
        assertTrue(vfx.sample(8000).isEmpty())
        assertTrue(vfx.sample(9000).isEmpty())
    }

    @Test fun pauseHidesAndResumePreservesElapsedTime() {
        val vfx = CentralVfxTimeline()
        vfx.beginAttempt()
        vfx.finishAttempt(true, 5000)
        val before = vfx.sample(5480)
        vfx.pause(5480)
        assertTrue(vfx.sample(10000).isEmpty())
        vfx.resume(10000)
        assertEquals(before, vfx.sample(10000))
        assertTrue(vfx.sample(12520).isEmpty())
    }

    @Test fun newAttemptAndFailureClearPreviousVisual() {
        val vfx = CentralVfxTimeline()
        vfx.beginAttempt()
        vfx.finishAttempt(true, 5000)
        assertFalse(vfx.sample(5300).isEmpty())
        vfx.beginAttempt()
        assertTrue(vfx.sample(5300).isEmpty())
        vfx.finishAttempt(false, 10300)
        assertTrue(vfx.sample(10400).isEmpty())
        vfx.beginAttempt()
        vfx.finishAttempt(true, 15300)
        assertFalse(vfx.sample(15400).isEmpty())
    }

    @Test fun duplicateResultDoesNotRestartVisual() {
        val vfx = CentralVfxTimeline()
        vfx.beginAttempt()
        vfx.finishAttempt(true, 5000)
        val before = vfx.sample(5850)
        vfx.finishAttempt(true, 5850)
        assertEquals(before, vfx.sample(5850))
        assertTrue(vfx.sample(8000).isEmpty())
    }

    @Test fun wideFinalIsFiniteAndClearsOnNewAttempt() {
        val vfx = CentralVfxTimeline()
        vfx.beginAttempt()
        vfx.finishAttempt(true, 0)
        val broad = vfx.sample(2500).single { it.alpha > 0f }
        assertEquals(CentralVfxTimeline.Art.RINGS_A, broad.art)
        assertTrue(broad.scale > 1f)
        assertTrue(vfx.sample(2999).maxOf { it.alpha } < .01f)
        vfx.beginAttempt()
        assertTrue(vfx.sample(3000).isEmpty())
    }

    @Test fun allInterpolatedLayersHaveValidBounds() {
        val vfx = CentralVfxTimeline()
        vfx.beginAttempt()
        vfx.finishAttempt(true, 0)
        for (now in 0L until CentralVfxTimeline.DURATION_MS) {
            val layers = vfx.sample(now)
            assertTrue(layers.size in 1..2)
            assertTrue(layers.all { it.scale in 0f..CentralVfxTimeline.MAX_SCALE && it.alpha in 0f..1f })
        }
    }
}
