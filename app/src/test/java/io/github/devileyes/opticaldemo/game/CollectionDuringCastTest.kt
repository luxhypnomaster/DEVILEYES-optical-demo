package io.github.devileyes.opticaldemo.game

import org.junit.Assert.*
import org.junit.Test

class CollectionDuringCastTest {
    private fun collectible() = VirtualSession().apply {
        advance(7000L, false)
        repeat(2) { apply(SpellId.EVIL_EYE) }
        repeat(2) { apply(SpellId.SACRIFICE) }
        advance(6000L, true)
        assertTrue(canAbsorb)
        setPlayerMana(Pool(20, 56))
    }

    @Test fun activeFormulaCanCollectAndContinueDrawingWithoutDoubleCredit() {
        val s = collectible()
        val draft = FormulaPreview()
        val ledger = CastManaLedger()
        val clock = PuzzleClock()
        draft.choose(Principle.LIGHT)
        clock.start(s.activeMs)
        s.setPlayerMana(ledger.pay(s.world.player.manaHalf, 4))
        s.setPlayerMana(ledger.pay(s.world.player.manaHalf, 2))
        assertTrue(draft.add(Element.AETHER))
        val touch = CollectionTouch()
        assertEquals(CollectionTouch.Route.TAP, touch.begin(s.canAbsorb, draft.active))
        assertEquals(CollectionTouch.Route.TAP, touch.move(false, draft.active))
        assertTrue(s.tryAbsorb())
        assertEquals(24, s.world.player.manaHalf.current)
        assertFalse(s.canAbsorb)
        assertFalse(s.tryAbsorb())
        assertTrue(clock.active)
        assertEquals(listOf(Element.AETHER), draft.current)
        touch.clear()
        assertEquals(CollectionTouch.Route.DRAW, touch.begin(s.canAbsorb, draft.active))
        assertTrue(draft.add(Element.FIRE))
        s.setPlayerMana(ledger.pay(s.world.player.manaHalf, 2))
        s.advance(3000L, clock.active)
        assertEquals(22, s.world.player.manaHalf.current)
        assertEquals(8, ledger.spentHalf)
        assertEquals(2, s.episode)
        assertTrue(clock.active)
    }

    @Test fun collectionBeforeCastRetainsCreditAndCapsExistingPool() {
        val s = collectible()
        s.setPlayerMana(Pool(52, 56))
        assertTrue(s.tryAbsorb())
        assertEquals(56, s.world.player.manaHalf.current)
        val ledger = CastManaLedger()
        s.setPlayerMana(ledger.pay(s.world.player.manaHalf, 4))
        s.advance(3000L, true)
        assertEquals(52, s.world.player.manaHalf.current)
        assertFalse(s.tryAbsorb())
    }

    @Test fun flowStillRegeneratesWhileCollectingAndCasting() {
        val s = collectible()
        s.apply(SpellId.FLOW)
        assertTrue(s.tryAbsorb())
        s.advance(3000L, true)
        assertEquals(36, s.world.player.manaHalf.current)
    }

    @Test fun shortTapAndCenterStartDragAreDistinct() {
        val touch = CollectionTouch()
        assertEquals(CollectionTouch.Route.TAP, touch.begin(true, true))
        assertEquals(CollectionTouch.Route.TAP, touch.move(false, true))
        assertEquals(CollectionTouch.Route.DRAW, touch.move(true, true))
        assertEquals(CollectionTouch.Route.DRAW, touch.move(false, true))
        touch.clear()
        assertEquals(CollectionTouch.Route.TAP, touch.begin(true, false))
        assertEquals(CollectionTouch.Route.IGNORE, touch.move(true, false))
        assertEquals(CollectionTouch.Route.IGNORE, touch.move(false, false))
        assertEquals(CollectionTouch.Route.DRAW, touch.begin(false, true))
        assertEquals(CollectionTouch.Route.IGNORE, touch.begin(false, false))
    }
}
