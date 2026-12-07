package io.github.devileyes.opticaldemo

import kotlin.math.abs

internal const val BUTTON_DIAMETER = 0.42f

internal class OpticalButtonDetector {
    enum class Result { CALIBRATING, READY, ACTIVATED }

    private var reference: ByteArray? = null
    private var calibrationStarted = 0L
    private var occupied = false
    private var consecutiveFrames = 0

    fun update(samples: ByteArray, timeMs: Long): Result {
        if (reference == null) calibrationStarted = timeMs
        if (timeMs - calibrationStarted < CALIBRATION_MS) {
            reference = samples
            return Result.CALIBRATING
        }

        val baseline = checkNotNull(reference)
        var surroundingDelta = 0
        for (index in surrounding) {
            surroundingDelta += luminance(samples[index]) - luminance(baseline[index])
        }
        val lightingShift = surroundingDelta.toFloat() / surrounding.size
        val changedInButton = button.count { index ->
            val delta = luminance(samples[index]) - luminance(baseline[index])
            abs(delta - lightingShift) >= SAMPLE_CHANGE
        }.toFloat() / button.size

        val transition = if (occupied) changedInButton <= CLEAR_FRACTION
            else changedInButton >= OCCUPIED_FRACTION
        consecutiveFrames = if (transition) consecutiveFrames + 1 else 0
        if (consecutiveFrames < REQUIRED_FRAMES) return Result.READY

        consecutiveFrames = 0
        occupied = !occupied
        return if (occupied) Result.ACTIVATED else Result.READY
    }

    private fun luminance(value: Byte) = value.toInt() and 0xff

    companion object {
        const val GRID = 32
        private const val CALIBRATION_MS = 700L
        private const val REQUIRED_FRAMES = 3
        private const val SAMPLE_CHANGE = 22
        private const val OCCUPIED_FRACTION = 0.28f
        private const val CLEAR_FRACTION = 0.12f

        private val button = (0 until GRID * GRID).filter {
            distanceSquared(it) <= (BUTTON_DIAMETER / 2) * (BUTTON_DIAMETER / 2)
        }
        private val surrounding = (0 until GRID * GRID).filter {
            distanceSquared(it) in 0.32f * 0.32f..0.46f * 0.46f
        }

        private fun distanceSquared(index: Int): Float {
            val x = (index % GRID + 0.5f) / GRID - 0.5f
            val y = (index / GRID + 0.5f) / GRID - 0.5f
            return x * x + y * y
        }
    }
}
