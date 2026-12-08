package io.github.devileyes.opticaldemo.game

import org.junit.Assert.*
import org.junit.Test

class BookNavigationTest {
    @Test fun fivePagesNoWrap() {
        val n = BookNavigation()
        assertFalse(n.previous())
        for (i in 1..4) { assertTrue(n.next()); assertEquals(i, n.page) }
        assertFalse(n.next())
        assertFalse(n.hasNext)
        for (i in 3 downTo 0) { assertTrue(n.previous()); assertEquals(i, n.page) }
        assertFalse(n.previous())
        n.next()
        n.open()
        assertEquals(0, n.page)
    }
    @Test fun contextualLabel() {
        assertEquals("Начать игру", MenuLabels.sessionLabel(false))
        assertEquals("Вернуться в игру", MenuLabels.sessionLabel(true))
    }
}
