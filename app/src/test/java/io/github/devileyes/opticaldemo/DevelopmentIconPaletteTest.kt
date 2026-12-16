package io.github.devileyes.opticaldemo

import org.junit.Assert.*
import org.junit.Test

class DevelopmentIconPaletteTest {
    @Test fun etherIsPurpleAndKeepsAlphaAndBrightness() {
        val source = 0x80e0e0e0.toInt()
        val p = DevelopmentIconPalette.recolor("ether",source,2,2,10,10)
        assertEquals(128,p ushr 24)
        val r = p ushr 16 and 255
        val g = p ushr 8 and 255
        val b = p and 255
        assertTrue(b > r && r > g)
        assertEquals(224,b)
    }
    @Test fun pranaUsesSeveralHuesAndPreservesTransparency() {
        val colors = (0..5).map { DevelopmentIconPalette.recolor("prana",0xffeeeeee.toInt(),it,0,6,6) }
        assertEquals(6,colors.toSet().size)
        assertTrue(colors.all { it ushr 24 == 255 })
        assertEquals(0,DevelopmentIconPalette.recolor("prana",0,1,1,6,6))
        assertEquals(0xffabcdef.toInt(), DevelopmentIconPalette.recolor("water",0xffabcdef.toInt(),1,1,6,6))
    }
}
