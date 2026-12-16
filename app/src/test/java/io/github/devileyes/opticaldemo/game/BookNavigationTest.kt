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
    @Test fun horizontalSwipeOnlyAndDirection() {
        assertEquals(BookSwipe.Direction.NEXT, BookSwipe.classify(-200f, 20f, 48f))
        assertEquals(BookSwipe.Direction.PREVIOUS, BookSwipe.classify(200f, -20f, 48f))
        assertNull(BookSwipe.classify(0f, 0f, 48f))
        assertNull(BookSwipe.classify(47f, 0f, 48f))
        assertNull(BookSwipe.classify(10f, 200f, 48f))
        assertNull(BookSwipe.classify(150f, 140f, 48f))
        assertNull(BookSwipe.classify(Float.NaN, 0f, 48f))
        assertNull(BookSwipe.classify(100f, 0f, 0f))
    }

    @Test fun gesturesAndButtonsShareBoundedNavigation() {
        val n = BookNavigation()
        fun swipe(dx: Float): Boolean = when (BookSwipe.classify(dx, 0f, 48f)) {
            BookSwipe.Direction.NEXT -> n.next()
            BookSwipe.Direction.PREVIOUS -> n.previous()
            null -> false
        }
        assertFalse(swipe(200f))
        assertTrue(swipe(-200f))
        assertEquals(1, n.page)
        assertTrue(n.next())
        assertTrue(swipe(-200f))
        assertTrue(swipe(-200f))
        assertFalse(swipe(-200f))
        assertEquals(4, n.page)
        assertTrue(swipe(200f))
        assertEquals(3, n.page)
        n.open()
        assertEquals(0, n.page)
    }

}
