package io.github.devileyes.opticaldemo

import org.junit.Assert.*
import org.junit.Test

class ManualTorchStateTest {
    @Test fun unavailableCannotStart() {
        val state = ManualTorchState()
        assertNull(state.requestToggle(false))
        assertFalse(state.isOn)
        assertFalse(state.pending)
    }

    @Test fun onlyManualToggleAndSuccessfulResultChangeState() {
        val state = ManualTorchState()
        val on = state.requestToggle(true)!!
        assertTrue(on.enable)
        assertTrue(state.pending)
        assertFalse(state.isOn)
        assertNull(state.requestToggle(true))
        assertTrue(state.complete(on, true))
        assertTrue(state.isOn)
        val off = state.requestToggle(true)!!
        assertFalse(off.enable)
        assertTrue(state.complete(off, true))
        assertFalse(state.isOn)
        assertFalse(state.pending)
    }

    @Test fun exitInvalidatesPendingRequest() {
        val state = ManualTorchState()
        val old = state.requestToggle(true)!!
        state.reset()
        assertFalse(state.complete(old, true))
        assertFalse(state.isOn)
        assertFalse(state.pending)
        val fresh = state.requestToggle(true)!!
        assertFalse(state.complete(old, true))
        assertTrue(state.complete(fresh, true))
        assertTrue(state.isOn)
    }

    @Test fun resetClearsConfirmedOnState() {
        val state = ManualTorchState()
        state.complete(state.requestToggle(true)!!, true)
        state.reset()
        assertFalse(state.isOn)
        assertFalse(state.pending)
    }

    @Test fun failureDoesNotClaimOn() {
        val state = ManualTorchState()
        assertTrue(state.complete(state.requestToggle(true)!!, false))
        assertFalse(state.isOn)
        assertFalse(state.pending)
    }

    @Test fun lateCompletionAfterFailedOffIsIgnored() {
        val state = ManualTorchState()
        state.complete(state.requestToggle(true)!!, true)
        val off = state.requestToggle(true)!!
        assertTrue(state.complete(off, false))
        state.reset()
        assertFalse(state.complete(off, true))
        assertFalse(state.isOn)
    }
}
