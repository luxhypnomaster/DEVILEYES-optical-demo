package io.github.devileyes.opticaldemo

import org.junit.Assert.*
import org.junit.Test

class HudGeometryTest {
    @Test fun physicalGroupIsThreeTimesOriginalWidthWithOriginalProportions() {
        assertEquals(24, HudGeometry.PLAYER_WIDTH_PX)
        assertEquals(6, HudGeometry.STRIPE_PX)
        assertEquals(3, HudGeometry.GAP_PX)
        assertEquals(192, HudGeometry.railHeight(96, 420))
        assertEquals(144, HudGeometry.railHeight(72, 420))
        assertEquals(120, HudGeometry.railHeight(96, 120))
        assertEquals(0, HudGeometry.railHeight(96, 0))
    }

    @Test fun threePortraitCardsFitIncludingGaps() {
        for (available in listOf(272, 312, 352, 412, 480, 640, 960)) {
            val width = HudGeometry.cardWidth(available, 4, 144)
            assertTrue(width * 3 + 8 <= available)
            assertTrue(width <= 144)
        }
        assertEquals(101, HudGeometry.cardWidth(312, 4, 144))
        assertEquals(144, HudGeometry.cardWidth(480, 4, 144))
        assertEquals(288, HudGeometry.cardWidth(936, 8, 288))
    }
}
