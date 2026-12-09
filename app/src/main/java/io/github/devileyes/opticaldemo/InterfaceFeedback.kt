package io.github.devileyes.opticaldemo

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/** Standard Android UI feedback only; no vibrator, camera, sensor or external device API. */
enum class InterfaceEvent { ELEMENT_ACCEPTED, PRINCIPLE_ACCEPTED, PUZZLE_COMPLETE, COLLECTION, PAGE_TURN, PLAYER_DAMAGE }

object InterfaceFeedback {
    fun emit(view: View, event: InterfaceEvent, enabled: Boolean, active: Boolean): Boolean {
        if (!enabled || !active || !view.isShown || !view.isAttachedToWindow || !view.isHapticFeedbackEnabled)
            return false
        val effect = when (event) {
            InterfaceEvent.ELEMENT_ACCEPTED, InterfaceEvent.PAGE_TURN -> HapticFeedbackConstants.CLOCK_TICK
            InterfaceEvent.PRINCIPLE_ACCEPTED, InterfaceEvent.PLAYER_DAMAGE -> HapticFeedbackConstants.KEYBOARD_TAP
            InterfaceEvent.PUZZLE_COMPLETE -> if (Build.VERSION.SDK_INT >= 30)
                HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
            // A standard acknowledgement, not a custom pulse pattern.
            InterfaceEvent.COLLECTION -> HapticFeedbackConstants.LONG_PRESS
        }
        // No IGNORE_* flags: the platform retains control of feedback settings.
        return view.performHapticFeedback(effect)
    }
}
