package com.mutebutton.overlay

/**
 * Pure geometry helpers for docking the mute control beside system nav controls.
 *
 * Important: the control must sit in the *content* area adjacent to the nav inset,
 * not inside the system NavigationBar window. SystemUI's nav bar sits above
 * TYPE_APPLICATION_OVERLAY for input (higher base layer), so taps inside the
 * inset hit SystemUI and never reach the mute control.
 */
object NavBarGeometry {

    data class NavInsets(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    ) {
        val hasSize: Boolean get() = left > 0 || top > 0 || right > 0 || bottom > 0
    }

    enum class Edge { BOTTOM, LEFT, RIGHT, NONE }

    fun isEffectivelyVisible(reportedVisible: Boolean, insets: NavInsets): Boolean {
        return reportedVisible && insets.hasSize
    }

    fun primaryEdge(insets: NavInsets): Edge {
        if (!insets.hasSize) return Edge.NONE
        return when {
            insets.bottom >= insets.left && insets.bottom >= insets.right -> Edge.BOTTOM
            insets.right > insets.bottom && insets.right > insets.left -> Edge.RIGHT
            insets.left > insets.bottom && insets.left >= insets.right -> Edge.LEFT
            else -> Edge.BOTTOM
        }
    }

    /**
     * Top-left origin for a square control of [size] inside [width]x[height].
     * Positions the control **just outside** the navigation inset so it remains
     * touchable under TYPE_APPLICATION_OVERLAY while still reading as “beside”
     * the system nav controls.
     */
    fun position(
        edge: Edge,
        insets: NavInsets,
        width: Int,
        height: Int,
        size: Int,
        edgePadding: Int
    ): Pair<Int, Int> {
        return when (edge) {
            Edge.BOTTOM -> {
                // Trailing corner, just above the bottom nav strip.
                val x = (width - size - edgePadding - insets.right).coerceAtLeast(0)
                val y = (height - insets.bottom - size - edgePadding).coerceAtLeast(0)
                x to y
            }
            Edge.RIGHT -> {
                // Just inside the right gesture/nav edge.
                val x = (width - insets.right - size - edgePadding).coerceAtLeast(0)
                val y = ((height - size) / 2).coerceAtLeast(0)
                x to y
            }
            Edge.LEFT -> {
                // Just inside the left gesture/nav edge.
                val x = (insets.left + edgePadding).coerceAtLeast(0)
                val y = ((height - size) / 2).coerceAtLeast(0)
                x to y
            }
            Edge.NONE -> {
                (width - size - edgePadding).coerceAtLeast(0) to
                    (height - size - edgePadding).coerceAtLeast(0)
            }
        }
    }
}
