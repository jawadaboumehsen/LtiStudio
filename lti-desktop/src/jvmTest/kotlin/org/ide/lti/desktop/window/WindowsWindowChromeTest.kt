/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.ide.lti.desktop.window

import kotlin.test.Test
import kotlin.test.assertEquals

class WindowsWindowChromeTest {
    private val windowBounds = ScreenRect(left = 100, top = 50, right = 1300, bottom = 850)
    private val maximizeBounds = ScreenRect(left = 176, top = 60, right = 204, bottom = 88)

    @Test
    fun hitTestDetectsEdgesAndCornersWhenFloating() {
        val border = 7
        assertEquals(
            Win32Hit.TOPLEFT,
            computeWindowHitTest(100, 50, windowBounds, maximizeBounds, isMaximized = false, resizeBorderPx = border),
        )
        assertEquals(
            Win32Hit.TOPRIGHT,
            computeWindowHitTest(1299, 55, windowBounds, maximizeBounds, isMaximized = false, resizeBorderPx = border),
        )
        assertEquals(
            Win32Hit.BOTTOMLEFT,
            computeWindowHitTest(103, 848, windowBounds, maximizeBounds, isMaximized = false, resizeBorderPx = border),
        )
        assertEquals(
            Win32Hit.BOTTOMRIGHT,
            computeWindowHitTest(1295, 845, windowBounds, maximizeBounds, isMaximized = false, resizeBorderPx = border),
        )
        assertEquals(
            Win32Hit.LEFT,
            computeWindowHitTest(101, 400, windowBounds, maximizeBounds, isMaximized = false, resizeBorderPx = border),
        )
        assertEquals(
            Win32Hit.RIGHT,
            computeWindowHitTest(1298, 400, windowBounds, maximizeBounds, isMaximized = false, resizeBorderPx = border),
        )
        assertEquals(
            Win32Hit.TOP,
            computeWindowHitTest(600, 52, windowBounds, maximizeBounds, isMaximized = false, resizeBorderPx = border),
        )
        assertEquals(
            Win32Hit.BOTTOM,
            computeWindowHitTest(600, 847, windowBounds, maximizeBounds, isMaximized = false, resizeBorderPx = border),
        )
    }

    @Test
    fun hitTestDisablesEdgeResizeWhileMaximizedAndPreservesSnapLayoutsButton() {
        assertEquals(
            Win32Hit.CLIENT,
            computeWindowHitTest(100, 50, windowBounds, maximizeBounds, isMaximized = true, resizeBorderPx = 7),
        )
        assertEquals(
            Win32Hit.MAXBUTTON,
            computeWindowHitTest(190, 74, windowBounds, maximizeBounds, isMaximized = true, resizeBorderPx = 7),
        )
        assertEquals(
            Win32Hit.MAXBUTTON,
            computeWindowHitTest(190, 74, windowBounds, maximizeBounds, isMaximized = false, resizeBorderPx = 7),
        )
        assertEquals(
            Win32Hit.CLIENT,
            computeWindowHitTest(400, 300, windowBounds, maximizeBounds, isMaximized = false, resizeBorderPx = 7),
        )
    }

    @Test
    fun unpacksSignedMultiMonitorCoordinatesAndMaximizedInsets() {
        val packed = packScreenPoint(-120, -45)
        assertEquals(-120 to -45, unpackScreenPoint(packed))

        val adjusted = computeMaximizedClientRect(
            proposed = ScreenRect(-8, -8, 1928, 1048),
            workArea = ScreenRect(0, 0, 1920, 1040),
            frameX = 8,
            frameY = 8,
        )
        assertEquals(ScreenRect(0, 0, 1920, 1040), adjusted)

        val preserved = enforceRequiredWindowStyle(0)
        assertEquals(preserved, enforceRequiredWindowStyle(preserved))
        assertEquals(
            com.sun.jna.platform.win32.WinUser.WS_VISIBLE or preserved,
            enforceRequiredWindowStyle(com.sun.jna.platform.win32.WinUser.WS_VISIBLE),
        )
    }
}
