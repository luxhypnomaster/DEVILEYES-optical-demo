package io.github.devileyes.opticaldemo.game

import org.junit.Assert.*
import org.junit.Test

class VirtualCenterTapTest {
    @Test fun deliberateConfirmHasPriorityOnlyWithinItsSmallerScreenArea() {
        assertEquals(VirtualCenterTap.COLLECTION_RADIUS / 2f, VirtualCenterTap.CONFIRM_RADIUS, 0f)
        val tap = VirtualCenterTap()
        assertEquals(CollectionTouch.Route.TAP, tap.begin(true, true, true))
        assertEquals(VirtualCenterTap.Action.CONFIRM, tap.take(true, true))
        assertNull(tap.take(true, true))
        assertEquals(CollectionTouch.Route.TAP, tap.begin(false, true, true))
        assertEquals(VirtualCenterTap.Action.COLLECT, tap.take(false, true))
    }

    @Test fun readinessLossDoesNotFallThroughToCollection() {
        val tap = VirtualCenterTap()
        tap.begin(true, true, true)
        assertNull(tap.take(false, true))
        tap.begin(false, true, true)
        assertEquals(VirtualCenterTap.Action.COLLECT, tap.take(true, true))
    }

    @Test fun crossingCenterAndCenterStartDragNeverConfirm() {
        val tap = VirtualCenterTap()
        assertEquals(CollectionTouch.Route.DRAW, tap.begin(false, false, true))
        assertEquals(CollectionTouch.Route.DRAW, tap.move(false, true))
        assertNull(tap.take(true, true))
        assertEquals(CollectionTouch.Route.TAP, tap.begin(true, true, true))
        assertEquals(CollectionTouch.Route.DRAW, tap.move(true, true))
        assertEquals(CollectionTouch.Route.DRAW, tap.move(false, true))
        assertNull(tap.take(true, true))
    }

    @Test fun cancelledOrInitiallyIneligibleTouchCannotBecomeConfirmation() {
        val tap = VirtualCenterTap()
        tap.begin(true, false, true)
        tap.clear()
        assertNull(tap.take(true, true))
        assertEquals(CollectionTouch.Route.IGNORE, tap.begin(false, false, false))
        assertNull(tap.take(true, false))
        tap.begin(false, true, false)
        assertEquals(CollectionTouch.Route.IGNORE, tap.move(true, false))
        assertNull(tap.take(true, true))
    }
}
