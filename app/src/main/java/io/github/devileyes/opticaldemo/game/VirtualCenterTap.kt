package io.github.devileyes.opticaldemo.game

/** Separate local virtual UI actions, selected only at the start of a touch.
 * A stroke, cancelled touch, or lost readiness can never turn into a command.
 * Uses the existing collection gesture semantics. No external input.
 */
class VirtualCenterTap {
    companion object {
        const val COLLECTION_RADIUS = .14f
        const val CONFIRM_RADIUS = COLLECTION_RADIUS / 2f
    }
    enum class Action { CONFIRM, COLLECT }
    private val touch = CollectionTouch()
    val route: CollectionTouch.Route get() = touch.route
    var pending: Action? = null
        private set

    fun begin(confirmEligible: Boolean, collectionEligible: Boolean,
              drawingActive: Boolean): CollectionTouch.Route {
        pending = when {
            confirmEligible -> Action.CONFIRM
            collectionEligible -> Action.COLLECT
            else -> null
        }
        return touch.begin(pending != null, drawingActive)
    }

    fun move(beyondSlop: Boolean, drawingActive: Boolean): CollectionTouch.Route {
        val route = touch.move(beyondSlop, drawingActive)
        if (route != CollectionTouch.Route.TAP) pending = null
        return route
    }

    /** Recheck readiness and position; never fall through to a different action. */
    fun take(confirmEligible: Boolean, collectionEligible: Boolean): Action? {
        val action = if (route == CollectionTouch.Route.TAP) pending else null
        clear()
        return when (action) {
            Action.CONFIRM -> action.takeIf { confirmEligible }
            Action.COLLECT -> action.takeIf { collectionEligible }
            null -> null
        }
    }

    fun clear() {
        pending = null
        touch.clear()
    }
}
