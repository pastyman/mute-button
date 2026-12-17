package com.mutebutton.overlay

import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayPositionTest {

    @Test
    fun clampKeepsBubbleOutsideBottomNavInset() {
        val size = 96
        val pad = 8
        val width = 1080
        val height = 2400
        val navBottom = 120
        val bounds = OverlayPosition.Bounds(
            width = width,
            height = height,
            size = size,
            edgePadding = pad,
            nav = NavBarGeometry.NavInsets(0, 0, 0, navBottom),
            statusBarHeight = 80
        )
        // Intentionally place inside the nav strip.
        val (x, y) = OverlayPosition.clamp(width - size, height - 40, bounds)
        assertTrue("y=$y must sit above nav", y + size <= height - navBottom)
        assertTrue(x >= pad)
        assertTrue(x + size <= width)
        assertTrue(y >= 80 + pad)
    }

    @Test
    fun clampKeepsBubbleOutsideRightGestureInset() {
        val size = 96
        val pad = 8
        val width = 1080
        val height = 2400
        val navRight = 48
        val bounds = OverlayPosition.Bounds(
            width = width,
            height = height,
            size = size,
            edgePadding = pad,
            nav = NavBarGeometry.NavInsets(0, 0, navRight, 0),
            statusBarHeight = 0
        )
        val (x, _) = OverlayPosition.clamp(width - 10, height / 2, bounds)
        assertTrue("x=$x must sit left of right inset", x + size <= width - navRight)
    }

    @Test
    fun clampPreservesInBoundsPosition() {
        val bounds = OverlayPosition.Bounds(
            width = 1080,
            height = 2400,
            size = 96,
            edgePadding = 8,
            nav = NavBarGeometry.NavInsets(0, 0, 0, 120),
            statusBarHeight = 80
        )
        val (x, y) = OverlayPosition.clamp(200, 400, bounds)
        assertTrue(x == 200 && y == 400)
    }
}
