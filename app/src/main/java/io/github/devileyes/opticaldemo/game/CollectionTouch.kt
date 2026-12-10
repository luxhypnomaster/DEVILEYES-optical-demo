package io.github.devileyes.opticaldemo.game

/** Distinguishes a short collection tap from a continuous local UI stroke. */
class CollectionTouch {
    enum class Route { IGNORE, TAP, DRAW }
    var route = Route.IGNORE
        private set

    fun begin(collectionEligibleAtCenter: Boolean, drawingActive: Boolean): Route {
        route = when {
            collectionEligibleAtCenter -> Route.TAP
            drawingActive -> Route.DRAW
            else -> Route.IGNORE
        }
        return route
    }

    fun move(beyondSlop: Boolean, drawingActive: Boolean): Route {
        if (route == Route.TAP && beyondSlop)
            route = if (drawingActive) Route.DRAW else Route.IGNORE
        return route
    }

    fun clear() { route = Route.IGNORE }
}
