package io.github.devileyes.opticaldemo

import org.junit.Assert.*
import org.junit.Test

class PlasmaPortraitTimelineTest {
    @Test fun exactFrameJoinAndEnd() {
        assertNull(PlasmaPortraitTimeline.frameIndex(-1))
        assertNull(PlasmaPortraitTimeline.frameIndex(1199))
        for (i in 12..29) for (offset in listOf(0L, 99L))
            assertEquals(i, PlasmaPortraitTimeline.frameIndex(i * 100L + offset))
        assertNull(PlasmaPortraitTimeline.frameIndex(3000))
        assertEquals("wp04/plasma_final/012.png", PlasmaPortraitTimeline.framePath(12))
        assertEquals("wp04/plasma_final/029.png", PlasmaPortraitTimeline.framePath(29))
    }
    @Test fun matchInitialArtAndThenCoverUniformly() {
        val first = PlasmaPortraitTimeline.placement(1200, 360f,800f,0f,120f,360f,560f)!!
        val oldScale = 360f / 640f * .45f
        assertEquals(180f+(314.06f-320f)*oldScale,
            first.left+184.27f*first.width/360f,.01f)
        assertEquals(400f+(185.02f-180f)*oldScale,
            first.top+338.73f*first.height/640f,.01f)
        assertEquals(oldScale*1.128f, first.width/360f,.0001f)
        for ((w,h) in listOf(360f to 640f, 360f to 800f, 480f to 720f, 800f to 360f)) {
            for (ms in 1200L..2999L) {
                val p = PlasmaPortraitTimeline.placement(ms,w,h,0f,100f,w,h*.65f)!!
                assertEquals(p.width/360f,p.height/640f,.0001f)
                if (ms >= 1700L) {
                    assertTrue(p.left <= .01f && p.top <= .01f)
                    assertTrue(p.left+p.width >= w-.01f && p.top+p.height >= h-.01f)
                }
            }
        }
        assertNull(PlasmaPortraitTimeline.placement(3000,360f,800f,0f,0f,360f,560f))
    }
    @Test fun doNotSwitchIfPreloadCompletesDuringOriginalClip() {
        val choice = PlasmaPortraitChoice()
        assertFalse(choice.select(false,false))
        assertFalse(choice.select(true,false))
        assertFalse(choice.select(true,true))
        assertFalse(choice.select(false,true))
        assertTrue(choice.select(true,true))
        assertTrue(choice.select(true,true))
        assertFalse(choice.select(false,true))
    }
}
