package com.mutebutton.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavBarGeometryTest {

    @Test
    fun hiddenWhenInsetsZeroEvenIfReportedVisible() {
        val insets = NavBarGeometry.NavInsets(0, 0, 0, 0)
        assertFalse(NavBarGeometry.isEffectivelyVisible(true, insets))
    }

    @Test
    fun visibleWithBottomNav() {
        val insets = NavBarGeometry.NavInsets(0, 0, 0, 120)
        assertTrue(NavBarGeometry.isEffectivelyVisible(true, insets))
        assertEquals(NavBarGeometry.Edge.BOTTOM, NavBarGeometry.primaryEdge(insets))
    }

    @Test
    fun rightGestureEdgePreferredWhenDominant() {
        val insets = NavBarGeometry.NavInsets(0, 0, 48, 0)
        assertEquals(NavBarGeometry.Edge.RIGHT, NavBarGeometry.primaryEdge(insets))
    }

    @Test
    fun bottomControlRectDoesNotIntersectNavInterior() {
        val insets = NavBarGeometry.NavInsets(0, 0, 0, 120)
        val size = 96
        val pad = 8
        val width = 1080
        val height = 2400
        val (x, y) = NavBarGeometry.position(
            edge = NavBarGeometry.Edge.BOTTOM,
            insets = insets,
            width = width,
            height = height,
            size = size,
            edgePadding = pad
        )
        assertEquals(width - size - pad, x)
        assertEquals(height - insets.bottom - size - pad, y)
        assertFalse(
            "control must not intersect bottom nav interior",
            rectsIntersect(
                controlLeft = x,
                controlTop = y,
                controlRight = x + size,
                controlBottom = y + size,
                navLeft = 0,
                navTop = height - insets.bottom,
                navRight = width,
                navBottom = height
            )
        )
    }

    @Test
    fun rightControlRectDoesNotIntersectNavInterior() {
        val insets = NavBarGeometry.NavInsets(0, 0, 48, 0)
        val size = 96
        val pad = 8
        val width = 1080
        val height = 2400
        val (x, y) = NavBarGeometry.position(
            edge = NavBarGeometry.Edge.RIGHT,
            insets = insets,
            width = width,
            height = height,
            size = size,
            edgePadding = pad
        )
        assertEquals(width - insets.right - size - pad, x)
        assertFalse(
            "control must not intersect right nav interior",
            rectsIntersect(
                controlLeft = x,
                controlTop = y,
                controlRight = x + size,
                controlBottom = y + size,
                navLeft = width - insets.right,
                navTop = 0,
                navRight = width,
                navBottom = height
            )
        )
    }

    @Test
    fun leftControlRectDoesNotIntersectNavInterior() {
        val insets = NavBarGeometry.NavInsets(48, 0, 0, 0)
        val size = 96
        val pad = 8
        val width = 1080
        val height = 2400
        val (x, y) = NavBarGeometry.position(
            edge = NavBarGeometry.Edge.LEFT,
            insets = insets,
            width = width,
            height = height,
            size = size,
            edgePadding = pad
        )
        assertEquals(insets.left + pad, x)
        assertFalse(
            "control must not intersect left nav interior",
            rectsIntersect(
                controlLeft = x,
                controlTop = y,
                controlRight = x + size,
                controlBottom = y + size,
                navLeft = 0,
                navTop = 0,
                navRight = insets.left,
                navBottom = height
            )
        )
    }

    /** Axis-aligned rect intersection (exclusive edges touching is OK / not an intersect). */
    private fun rectsIntersect(
        controlLeft: Int,
        controlTop: Int,
        controlRight: Int,
        controlBottom: Int,
        navLeft: Int,
        navTop: Int,
        navRight: Int,
        navBottom: Int
    ): Boolean {
        return controlLeft < navRight &&
            controlRight > navLeft &&
            controlTop < navBottom &&
            controlBottom > navTop
    }
}
