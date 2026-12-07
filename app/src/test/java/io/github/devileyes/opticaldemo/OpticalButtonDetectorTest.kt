package io.github.devileyes.opticaldemo

import org.junit.Assert.assertEquals
import org.junit.Test

class OpticalButtonDetectorTest {
    private val detector = OpticalButtonDetector()
    private val empty = samples(background = 90)
    private val hand = samples(background = 90, center = 155)

    @Test
    fun requiresCalibrationAndSustainedEntry() {
        assertEquals(OpticalButtonDetector.Result.CALIBRATING, detector.update(empty, 0))
        assertEquals(OpticalButtonDetector.Result.CALIBRATING, detector.update(empty, 600))
        assertEquals(OpticalButtonDetector.Result.READY, detector.update(hand, 720))
        assertEquals(OpticalButtonDetector.Result.READY, detector.update(empty, 800))
        assertEquals(OpticalButtonDetector.Result.READY, detector.update(hand, 880))
        assertEquals(OpticalButtonDetector.Result.READY, detector.update(hand, 960))
        assertEquals(OpticalButtonDetector.Result.ACTIVATED, detector.update(hand, 1040))
    }

    @Test
    fun holdingInTheCircleDoesNotRetriggerAndLeavingRearms() {
        detector.update(empty, 0)
        val entering = updateThree(hand, 800)
        assertEquals(OpticalButtonDetector.Result.ACTIVATED, entering)
        assertEquals(OpticalButtonDetector.Result.READY, updateThree(hand, 3500))
        assertEquals(OpticalButtonDetector.Result.READY, updateThree(empty, 3800))
        assertEquals(OpticalButtonDetector.Result.ACTIVATED, updateThree(hand, 4100))
    }

    @Test
    fun uniformLightingChangeDoesNotActivateTheButton() {
        detector.update(empty, 0)
        assertEquals(OpticalButtonDetector.Result.READY, updateThree(samples(background = 145), 800))
    }

    private fun updateThree(input: ByteArray, startMs: Long): OpticalButtonDetector.Result {
        detector.update(input, startMs)
        detector.update(input, startMs + 80)
        return detector.update(input, startMs + 160)
    }

    private fun samples(background: Int, center: Int = background): ByteArray {
        val width = OpticalButtonDetector.GRID
        return ByteArray(width * width) { index ->
            val x = index % width
            val y = index / width
            if (x in 11..20 && y in 11..20) center.toByte() else background.toByte()
        }
    }
}
