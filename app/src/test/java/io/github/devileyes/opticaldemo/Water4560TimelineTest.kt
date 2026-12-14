package io.github.devileyes.opticaldemo

import io.github.devileyes.opticaldemo.game.ScenePhase
import io.github.devileyes.opticaldemo.game.SceneSnapshot
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.min

class Water4560TimelineTest {
    private val clips = setOf("02_water_spit", "01_crawl")
    private fun select(ms: Long, ready: Boolean = true) =
        Water4560Timeline.select(SceneSnapshot(ScenePhase.WATER_SPIT, ms), clips, ready)!!

    @Test fun exactFrameTimingAndNoCompositeWaterDuringOverlay() {
        assertEquals(3000L, Water4560Timeline.FRAME_COUNT * Water4560Timeline.FRAME_MS)
        for (i in 0 until 30) {
            val a = select(i * 100L)
            val b = select(i * 100L + 99L)
            assertEquals(a, b)
            assertEquals("wp04/frames/02_water_spit/%03d.png".format(java.util.Locale.ROOT, minOf(i, 12)), a.base)
            if (i in 13..28) assertEquals(Water4560Timeline.framePath(i), a.water)
            else assertNull(a.water)
        }
        assertNull(select(3000).water)
        assertNull(select(9000).water)
        assertEquals(select(0), select(-1))
    }

    @Test fun fallbackAndOtherPhasesNeverDrawOverlay() {
        assertEquals("wp04/frames/02_water_spit/019.png", select(1900, false).base)
        assertNull(select(1900, false).water)
        val missing = Water4560Timeline.select(SceneSnapshot(ScenePhase.WATER_SPIT, 1900), setOf("01_crawl"), true)!!
        assertTrue(missing.base.contains("01_crawl"))
        assertNull(missing.water)
        for (phase in ScenePhase.entries.filter { it != ScenePhase.WATER_SPIT }) {
            val scene = SceneSnapshot(phase, 1900)
            assertEquals(RysminogTimeline.availableFrame(scene, clips),
                Water4560Timeline.select(scene, clips, true)?.base)
            assertNull(Water4560Timeline.select(scene, clips, true)?.water)
        }
    }

    @Test fun uniformScaleFixedAnchorAndNoViewportCrop() {
        for ((w,h) in listOf(360f to 300f, 360f to 500f, 720f to 1000f,
                              480f to 270f, 1080f to 1500f)) {
            for (distance in listOf(0, 50000, 100000)) {
                val fit = min(w / 640f, h / 360f)
                val s = fit * RysminogTimeline.sceneScale(distance)
                val x = w / 2f - 320f * s
                val y = h / 2f + 45f * fit * .45f - 225f * s
                val b = Water4560Timeline.placement(x,y,s,w,h)!!
                assertEquals(360f / 640f, b.width / b.height, .0001f)
                assertEquals(x + 313f*s, b.left + b.width * 180f/360f, .001f)
                assertEquals(y + 162f*s, b.top + b.height * 198f/640f, .001f)
                assertTrue(b.left >= -.001f && b.top >= -.001f)
                assertTrue(b.left+b.width <= w+.001f && b.top+b.height <= h+.001f)
                assertTrue(b.width/360f <= .95f*s+.0001f)
            }
        }
        assertNull(Water4560Timeline.placement(0f,0f,0f,0f,0f))
    }
}
