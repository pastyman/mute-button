package com.mutebutton.overlay

/**
 * Clamps the mute bubble on-screen and keeps it out of the system nav inset
 * interior (where SystemUI steals touches) and away from thin gesture edges.
 */
object OverlayPosition {

    data class Bounds(
        val width: Int,
        val height: Int,
        val size: Int,
        val edgePadding: Int,
        val nav: NavBarGeometry.NavInsets,
        val statusBarHeight: Int = 0
    )

    fun clamp(x: Int, y: Int, bounds: Bounds): Pair<Int, Int> {
        val maxX = (bounds.width - bounds.size).coerceAtLeast(0)
        val maxY = (bounds.height - bounds.size).coerceAtLeast(0)

        // Keep clear of status bar and a thin margin from screen edges.
        val minX = bounds.edgePadding.coerceAtLeast(0)
        val minY = (bounds.statusBarHeight + bounds.edgePadding).coerceAtLeast(0)

        // Stay outside the nav inset interior so the bubble remains tappable.
        val maxXOutsideNav = if (bounds.nav.right > 0) {
            (bounds.width - bounds.nav.right - bounds.size - bounds.edgePadding)
                .coerceAtLeast(minX)
        } else {
            maxX - bounds.edgePadding
        }
        val maxYOutsideNav = if (bounds.nav.bottom > 0) {
            (bounds.height - bounds.nav.bottom - bounds.size - bounds.edgePadding)
                .coerceAtLeast(minY)
        } else {
            maxY - bounds.edgePadding
        }
        val minXOutsideNav = if (bounds.nav.left > 0) {
            (bounds.nav.left + bounds.edgePadding).coerceAtMost(maxXOutsideNav)
        } else {
            minX
        }

        val clampedX = x.coerceIn(minXOutsideNav, maxXOutsideNav.coerceAtLeast(minXOutsideNav))
        val clampedY = y.coerceIn(minY, maxYOutsideNav.coerceAtLeast(minY))
        return clampedX to clampedY
    }
}
