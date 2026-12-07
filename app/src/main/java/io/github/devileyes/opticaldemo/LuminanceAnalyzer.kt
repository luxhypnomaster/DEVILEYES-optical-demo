package io.github.devileyes.opticaldemo

import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy

internal class LuminanceAnalyzer(
    private val onResult: (OpticalButtonDetector.Result) -> Unit
) : ImageAnalysis.Analyzer {
    private val detector = OpticalButtonDetector()
    private var nextSampleTime = 0L
    private var calibrated = false

    override fun analyze(image: ImageProxy) {
        try {
            val now = SystemClock.elapsedRealtime()
            if (now < nextSampleTime) return
            nextSampleTime = now + SAMPLE_INTERVAL_MS

            val result = detector.update(sample(image), now)
            if (result == OpticalButtonDetector.Result.CALIBRATING) return
            if (result == OpticalButtonDetector.Result.ACTIVATED || !calibrated) {
                calibrated = true
                onResult(result)
            }
        } finally {
            image.close()
        }
    }

    private fun sample(image: ImageProxy): ByteArray {
        // Preview and analysis share the same CameraX viewport. A centered circle
        // is invariant to the 90-degree rotations between sensor and display.
        val crop = image.cropRect
        val side = minOf(crop.width(), crop.height())
        val left = crop.left + (crop.width() - side) / 2
        val top = crop.top + (crop.height() - side) / 2
        val luma = image.planes[0]
        val buffer = luma.buffer
        val grid = OpticalButtonDetector.GRID

        return ByteArray(grid * grid) { index ->
            val x = left + (index % grid + 0.5f).times(side / grid.toFloat()).toInt()
            val y = top + (index / grid + 0.5f).times(side / grid.toFloat()).toInt()
            buffer.get(y * luma.rowStride + x * luma.pixelStride)
        }
    }

    private companion object {
        const val SAMPLE_INTERVAL_MS = 80L
    }
}
