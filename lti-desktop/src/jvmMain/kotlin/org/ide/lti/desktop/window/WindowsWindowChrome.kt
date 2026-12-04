/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.ide.lti.desktop.window

import com.sun.jna.CallbackReference
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinDef.LPARAM
import com.sun.jna.platform.win32.WinDef.LRESULT
import com.sun.jna.platform.win32.WinDef.POINT
import com.sun.jna.platform.win32.WinDef.RECT
import com.sun.jna.platform.win32.WinDef.WPARAM
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import org.ide.lti.core.designsystem.component.actions.WindowBoundsRect
import org.ide.lti.desktop.tray.DesktopOs
import java.awt.Component
import java.awt.Container
import java.awt.EventQueue
import java.awt.Window
import java.awt.event.HierarchyEvent
import java.awt.event.HierarchyListener
import java.awt.event.MouseEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.util.concurrent.ConcurrentHashMap
import javax.swing.SwingUtilities
import kotlin.math.roundToInt

private const val DEFAULT_DPI = 96
private const val RESIZE_BORDER_DP = 7
private const val WORD_MASK = 0xFFFFL
private const val WORD_BITS = 16

private const val WM_STYLECHANGING = 0x007C
private const val WM_NCCALCSIZE = 0x0083
private const val WM_NCHITTEST = 0x0084
private const val WM_NCLBUTTONDOWN = 0x00A1
private const val WM_NCLBUTTONUP = 0x00A2
private const val WM_NCDESTROY = 0x0082
private const val WM_PARENTNOTIFY = 0x0210
private const val STYLESTRUCT_NEW_OFFSET = 4L

private const val REQUIRED_CHROME_STYLE =
    WinUser.WS_THICKFRAME or
        WinUser.WS_CAPTION or
        WinUser.WS_MAXIMIZEBOX or
        WinUser.WS_MINIMIZEBOX or
        WinUser.WS_SYSMENU

private const val SM_CXSIZEFRAME = 32
private const val SM_CYSIZEFRAME = 33
private const val SM_CXPADDEDBORDER = 92

private const val SWP_NOSIZE = 0x0001
private const val SWP_NOMOVE = 0x0002
private const val SWP_NOZORDER = 0x0004
private const val SWP_NOACTIVATE = 0x0010
private const val SWP_FRAMECHANGED = 0x0020

private const val DWMWA_USE_IMMERSIVE_DARK_MODE_PRE_20H1 = 19
private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20
private const val DWMWA_WINDOW_CORNER_PREFERENCE = 33
private const val DWMWCP_ROUND = 2
private const val VK_LBUTTON = 0x01
private const val SHADOW_MARGIN_PX = 1
private const val RECT_LEFT_OFFSET = 0L
private const val RECT_TOP_OFFSET = 4L
private const val RECT_RIGHT_OFFSET = 8L
private const val RECT_BOTTOM_OFFSET = 12L

internal object Win32Hit {
    const val TRANSPARENT = -1
    const val CLIENT = 1
    const val CAPTION = 2
    const val MAXBUTTON = 9
    const val LEFT = 10
    const val RIGHT = 11
    const val TOP = 12
    const val TOPLEFT = 13
    const val TOPRIGHT = 14
    const val BOTTOM = 15
    const val BOTTOMLEFT = 16
    const val BOTTOMRIGHT = 17
}

internal data class ScreenRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    fun contains(x: Int, y: Int): Boolean = x in left until right && y in top until bottom
}

internal fun unpackScreenPoint(lParamValue: Long): Pair<Int, Int> {
    val x = (lParamValue and WORD_MASK).toShort().toInt()
    val y = ((lParamValue ushr WORD_BITS) and WORD_MASK).toShort().toInt()
    return x to y
}

internal fun packScreenPoint(x: Int, y: Int): Long {
    val lo = x.toLong() and WORD_MASK
    val hi = (y.toLong() and WORD_MASK) shl WORD_BITS
    return lo or hi
}

internal fun computeWindowHitTest(
    x: Int,
    y: Int,
    windowBounds: ScreenRect,
    maximizeButtonBounds: ScreenRect?,
    isMaximized: Boolean,
    resizeBorderPx: Int,
): Int {
    if (!isMaximized && resizeBorderPx > 0) {
        val onLeft = x in windowBounds.left until (windowBounds.left + resizeBorderPx)
        val onRight = x in (windowBounds.right - resizeBorderPx) until windowBounds.right
        val onTop = y in windowBounds.top until (windowBounds.top + resizeBorderPx)
        val onBottom = y in (windowBounds.bottom - resizeBorderPx) until windowBounds.bottom

        val edgeHit = when {
            onTop && onLeft -> Win32Hit.TOPLEFT
            onTop && onRight -> Win32Hit.TOPRIGHT
            onBottom && onLeft -> Win32Hit.BOTTOMLEFT
            onBottom && onRight -> Win32Hit.BOTTOMRIGHT
            onTop -> Win32Hit.TOP
            onBottom -> Win32Hit.BOTTOM
            onLeft -> Win32Hit.LEFT
            onRight -> Win32Hit.RIGHT
            else -> null
        }
        if (edgeHit != null) return edgeHit
    }

    if (maximizeButtonBounds != null && maximizeButtonBounds.contains(x, y)) {
        return Win32Hit.MAXBUTTON
    }

    return Win32Hit.CLIENT
}

internal fun computeMaximizedClientRect(
    proposed: ScreenRect,
    workArea: ScreenRect,
    frameX: Int,
    frameY: Int,
): ScreenRect = ScreenRect(
    left = maxOf(proposed.left + frameX, workArea.left),
    top = maxOf(proposed.top + frameY, workArea.top),
    right = minOf(proposed.right - frameX, workArea.right),
    bottom = minOf(proposed.bottom - frameY, workArea.bottom),
)

internal fun enforceRequiredWindowStyle(style: Int): Int = style or REQUIRED_CHROME_STYLE

@Structure.FieldOrder("cxLeftWidth", "cxRightWidth", "cyTopHeight", "cyBottomHeight")
internal class DwmMargins(
    @JvmField var cxLeftWidth: Int = 0,
    @JvmField var cxRightWidth: Int = 0,
    @JvmField var cyTopHeight: Int = 0,
    @JvmField var cyBottomHeight: Int = 0,
) : Structure()

private interface Dwmapi : StdCallLibrary {
    @Suppress("FunctionName")
    fun DwmSetWindowAttribute(
        hwnd: HWND,
        dwAttribute: Int,
        pvAttribute: Pointer,
        cbAttribute: Int,
    ): Int

    @Suppress("FunctionName")
    fun DwmExtendFrameIntoClientArea(
        hwnd: HWND,
        pMarInset: DwmMargins,
    ): Int
}

private interface Win32ExtraUserApi : StdCallLibrary {
    @Suppress("FunctionName")
    fun GetDpiForWindow(hwnd: HWND): Int

    @Suppress("FunctionName")
    fun GetSystemMetricsForDpi(nIndex: Int, dpi: Int): Int

    @Suppress("FunctionName")
    fun IsZoomed(hwnd: HWND): Boolean

    @Suppress("FunctionName")
    fun ClientToScreen(hwnd: HWND, lpPoint: POINT): Boolean

    @Suppress("FunctionName")
    fun GetCursorPos(lpPoint: POINT): Boolean

    @Suppress("FunctionName")
    fun ReleaseCapture(): Boolean
}

private object Win32ChromeNative {
    val dwmapi: Dwmapi? by lazy {
        if (DesktopOs.current != DesktopOs.Windows) {
            null
        } else {
            runCatching { Native.load("dwmapi", Dwmapi::class.java) }.getOrNull()
        }
    }

    val extraUser: Win32ExtraUserApi? by lazy {
        if (DesktopOs.current != DesktopOs.Windows) {
            null
        } else {
            runCatching { Native.load("user32", Win32ExtraUserApi::class.java) }.getOrNull()
        }
    }
}

/**
 * Enhances an undecorated AWT/Compose window on Windows with DWM rounded corners, drop shadows,
 * dark/light theme synchronization, native resize borders, Aero Snap drag, and Windows 11 Snap
 * Layouts (`HTMAXBUTTON`) over the Compose Maximize control.
 */
internal class WindowsWindowChromeController(
    private val window: Window,
    private val onMaximizeRequested: () -> Unit,
) {
    private val hookedChildren = ConcurrentHashMap<Pointer, Pointer>()
    private var rootHwnd: HWND? = null
    private var prevRootProc: Pointer? = null
    private var listenersRegistered = false
    private var chromeApplied = false
    private var detached = false

    @Volatile
    private var isDarkTheme = false

    @Volatile
    private var maximizeClientBounds: WindowBoundsRect? = null

    // Strong references prevent JNA from garbage-collecting native WndProc callback thunks.
    private val rootWndProc = WinUser.WindowProc { hwnd, uMsg, wParam, lParam ->
        handleRootMessage(hwnd, uMsg, wParam, lParam)
    }

    private val childWndProc = WinUser.WindowProc { hwnd, uMsg, wParam, lParam ->
        handleChildMessage(hwnd, uMsg, wParam, lParam)
    }

    private val hierarchyListener = HierarchyListener { event ->
        if ((event.changeFlags and HierarchyEvent.DISPLAYABILITY_CHANGED.toLong()) != 0L && window.isDisplayable) {
            EventQueue.invokeLater { installIfReady() }
        }
    }

    private val windowListener = object : WindowAdapter() {
        override fun windowOpened(e: WindowEvent?) {
            installIfReady()
        }
    }

    fun attach(isDark: Boolean) {
        isDarkTheme = isDark
        if (DesktopOs.current != DesktopOs.Windows || detached) return
        if (!listenersRegistered) {
            window.addHierarchyListener(hierarchyListener)
            window.addWindowListener(windowListener)
            listenersRegistered = true
        }
        installIfReady()
    }

    private fun installIfReady() {
        if (DesktopOs.current != DesktopOs.Windows || detached || !window.isDisplayable) return

        val hwnd = rootHwnd ?: run {
            val pointer = runCatching { Native.getWindowPointer(window) }.getOrNull() ?: return
            HWND(pointer).also { createdHwnd ->
                rootHwnd = createdHwnd
                // Hook WndProc BEFORE applying WS_CAPTION so WM_NCCALCSIZE removes non-client chrome without flashing.
                val rootCallbackPtr = CallbackReference.getFunctionPointer(rootWndProc)
                prevRootProc = runCatching {
                    User32.INSTANCE.SetWindowLongPtr(createdHwnd, WinUser.GWL_WNDPROC, rootCallbackPtr)
                }.getOrNull()
            }
        }

        val currentStyle = User32.INSTANCE.GetWindowLong(hwnd, WinUser.GWL_STYLE)
        val desiredStyle = enforceRequiredWindowStyle(currentStyle)
        val styleChanged = desiredStyle != currentStyle
        if (styleChanged) {
            User32.INSTANCE.SetWindowLong(hwnd, WinUser.GWL_STYLE, desiredStyle)
        }

        applyDwmChromeAttributes(hwnd, isDarkTheme, extendShadow = !chromeApplied)
        hookChildWindows(hwnd)

        if (styleChanged || !chromeApplied) {
            chromeApplied = true
            User32.INSTANCE.SetWindowPos(
                hwnd,
                null,
                0,
                0,
                0,
                0,
                SWP_NOMOVE or SWP_NOSIZE or SWP_NOZORDER or SWP_NOACTIVATE or SWP_FRAMECHANGED,
            )
        }
    }

    fun updateDarkTheme(isDark: Boolean) {
        isDarkTheme = isDark
        if (DesktopOs.current != DesktopOs.Windows || detached) return
        if (!window.isDisplayable) return
        installIfReady()
        val hwnd = rootHwnd ?: return
        applyDarkModeAttribute(hwnd, isDark)
    }

    fun updateMaximizeBounds(bounds: WindowBoundsRect?) {
        maximizeClientBounds = bounds
    }

    /**
     * Hands off a live titlebar drag gesture from Compose to Win32 `HTCAPTION` so Aero Snap,
     * Windows 11 top Snap Bar, and pull-to-restore work natively while held down.
     */
    fun beginNativeDrag(): Boolean {
        if (DesktopOs.current != DesktopOs.Windows || detached) return false
        val hwnd = rootHwnd ?: return false
        val extra = Win32ChromeNative.extraUser ?: return false
        val leftDown = (User32.INSTANCE.GetAsyncKeyState(VK_LBUTTON).toInt() and 0x8000) != 0
        if (!leftDown) return false

        val cursorPt = POINT()
        val hasCursor = runCatching { extra.GetCursorPos(cursorPt) }.getOrDefault(false)
        val packedPoint = if (hasCursor) packScreenPoint(cursorPt.x, cursorPt.y) else 0L

        // Synthesize MOUSE_RELEASED on AWT so Compose exits its pointer-tracking loop cleanly.
        dispatchSyntheticMouseRelease(window)

        return runCatching {
            extra.ReleaseCapture()
            User32.INSTANCE.PostMessage(
                hwnd,
                WM_NCLBUTTONDOWN,
                WPARAM(Win32Hit.CAPTION.toLong()),
                LPARAM(packedPoint),
            )
            true
        }.getOrDefault(false)
    }

    fun detach() {
        if (detached) return
        detached = true
        if (listenersRegistered) {
            window.removeHierarchyListener(hierarchyListener)
            window.removeWindowListener(windowListener)
            listenersRegistered = false
        }
        hookedChildren.forEach { (childPtr, prevProc) ->
            runCatching {
                User32.INSTANCE.SetWindowLongPtr(HWND(childPtr), WinUser.GWL_WNDPROC, prevProc)
            }
        }
        hookedChildren.clear()
        val hwnd = rootHwnd
        val prev = prevRootProc
        if (hwnd != null && prev != null) {
            runCatching {
                User32.INSTANCE.SetWindowLongPtr(hwnd, WinUser.GWL_WNDPROC, prev)
            }
        }
        prevRootProc = null
        rootHwnd = null
    }

    private fun hookChildWindows(parent: HWND) {
        val childCallbackPtr = CallbackReference.getFunctionPointer(childWndProc)
        User32.INSTANCE.EnumChildWindows(
            parent,
            WinUser.WNDENUMPROC { childHwnd, _ ->
                val childPtr = childHwnd.pointer
                if (!hookedChildren.containsKey(childPtr)) {
                    val prev = runCatching {
                        User32.INSTANCE.SetWindowLongPtr(childHwnd, WinUser.GWL_WNDPROC, childCallbackPtr)
                    }.getOrNull()
                    if (prev != null) {
                        hookedChildren[childPtr] = prev
                    }
                }
                true
            },
            null,
        )
    }

    private fun handleChildMessage(
        hwnd: HWND,
        uMsg: Int,
        wParam: WPARAM,
        lParam: LPARAM,
    ): LRESULT {
        val prev = hookedChildren[hwnd.pointer]
        when (uMsg) {
            WM_NCDESTROY -> {
                hookedChildren.remove(hwnd.pointer)
            }

            WM_NCHITTEST -> {
                val root = rootHwnd
                if (root != null) {
                    val (screenX, screenY) = unpackScreenPoint(lParam.toLong())
                    val hit = hitTestWindow(root, screenX, screenY)
                    if (hit != Win32Hit.CLIENT) {
                        // Delegate edge resize & Snap Layout maximize button hits to the root frame.
                        return LRESULT(Win32Hit.TRANSPARENT.toLong())
                    }
                }
            }
        }
        return if (prev != null) {
            User32.INSTANCE.CallWindowProc(prev, hwnd, uMsg, wParam, lParam)
        } else {
            User32.INSTANCE.DefWindowProc(hwnd, uMsg, wParam, lParam)
        }
    }

    private fun handleRootMessage(
        hwnd: HWND,
        uMsg: Int,
        wParam: WPARAM,
        lParam: LPARAM,
    ): LRESULT {
        val prev = prevRootProc
        return when (uMsg) {
            WM_PARENTNOTIFY -> {
                hookChildWindows(hwnd)
                callPrevOrDef(prev, hwnd, uMsg, wParam, lParam)
            }

            WM_STYLECHANGING -> {
                if (wParam.toInt() == WinUser.GWL_STYLE && lParam.toLong() != 0L) {
                    val stylePtr = Pointer(lParam.toLong())
                    val styleNew = stylePtr.getInt(STYLESTRUCT_NEW_OFFSET)
                    val enforced = enforceRequiredWindowStyle(styleNew)
                    if (enforced != styleNew) {
                        stylePtr.setInt(STYLESTRUCT_NEW_OFFSET, enforced)
                    }
                }
                callPrevOrDef(prev, hwnd, uMsg, wParam, lParam)
            }

            WM_NCCALCSIZE -> {
                if (wParam.toLong() == 0L) {
                    LRESULT(0)
                } else {
                    if (Win32ChromeNative.extraUser?.IsZoomed(hwnd) == true) {
                        adjustMaximizedClientArea(hwnd, lParam)
                    }
                    LRESULT(0)
                }
            }

            WM_NCHITTEST -> {
                hookChildWindows(hwnd)
                val (screenX, screenY) = unpackScreenPoint(lParam.toLong())
                LRESULT(hitTestWindow(hwnd, screenX, screenY).toLong())
            }

            WM_NCLBUTTONDOWN -> {
                if (wParam.toInt() == Win32Hit.MAXBUTTON) {
                    // Suppress legacy Win32 caption button visual draw while preserving Snap Layouts hover.
                    LRESULT(0)
                } else {
                    callPrevOrDef(prev, hwnd, uMsg, wParam, lParam)
                }
            }

            WM_NCLBUTTONUP -> {
                if (wParam.toInt() == Win32Hit.MAXBUTTON) {
                    val (screenX, screenY) = unpackScreenPoint(lParam.toLong())
                    val maxBounds = resolveMaximizeScreenRect(hwnd)
                    if (maxBounds != null && maxBounds.contains(screenX, screenY)) {
                        EventQueue.invokeLater { onMaximizeRequested() }
                    }
                    LRESULT(0)
                } else {
                    callPrevOrDef(prev, hwnd, uMsg, wParam, lParam)
                }
            }

            else -> callPrevOrDef(prev, hwnd, uMsg, wParam, lParam)
        }
    }

    private fun hitTestWindow(hwnd: HWND, screenX: Int, screenY: Int): Int {
        val rect = RECT()
        if (!User32.INSTANCE.GetWindowRect(hwnd, rect)) return Win32Hit.CLIENT
        val windowBounds = ScreenRect(rect.left, rect.top, rect.right, rect.bottom)
        val dpi = runCatching { Win32ChromeNative.extraUser?.GetDpiForWindow(hwnd) ?: DEFAULT_DPI }
            .getOrDefault(DEFAULT_DPI)
            .coerceAtLeast(DEFAULT_DPI)
        val borderPx = (RESIZE_BORDER_DP * dpi.toFloat() / DEFAULT_DPI.toFloat()).roundToInt()
        val maximized = Win32ChromeNative.extraUser?.IsZoomed(hwnd) == true
        val maxBtnScreen = resolveMaximizeScreenRect(hwnd)
        return computeWindowHitTest(
            x = screenX,
            y = screenY,
            windowBounds = windowBounds,
            maximizeButtonBounds = maxBtnScreen,
            isMaximized = maximized,
            resizeBorderPx = borderPx,
        )
    }

    private fun resolveMaximizeScreenRect(hwnd: HWND): ScreenRect? {
        val clientRect = maximizeClientBounds ?: return null
        val origin = POINT(0, 0)
        if (Win32ChromeNative.extraUser?.ClientToScreen(hwnd, origin) != true) return null
        return ScreenRect(
            left = origin.x + clientRect.left,
            top = origin.y + clientRect.top,
            right = origin.x + clientRect.right,
            bottom = origin.y + clientRect.bottom,
        )
    }

    private fun adjustMaximizedClientArea(hwnd: HWND, lParam: LPARAM) {
        val monitor = User32.INSTANCE.MonitorFromWindow(hwnd, WinUser.MONITOR_DEFAULTTONEAREST) ?: return
        val monitorInfo = WinUser.MONITORINFO().apply { cbSize = size() }
        if (!User32.INSTANCE.GetMonitorInfo(monitor, monitorInfo).booleanValue()) return

        val dpi = runCatching { Win32ChromeNative.extraUser?.GetDpiForWindow(hwnd) ?: DEFAULT_DPI }
            .getOrDefault(DEFAULT_DPI)
            .coerceAtLeast(DEFAULT_DPI)
        val extra = Win32ChromeNative.extraUser
        val padded = extra?.let { runCatching { it.GetSystemMetricsForDpi(SM_CXPADDEDBORDER, dpi) }.getOrNull() }
            ?: User32.INSTANCE.GetSystemMetrics(SM_CXPADDEDBORDER)
        val frameX = (extra?.let { runCatching { it.GetSystemMetricsForDpi(SM_CXSIZEFRAME, dpi) }.getOrNull() }
            ?: User32.INSTANCE.GetSystemMetrics(SM_CXSIZEFRAME)) + padded
        val frameY = (extra?.let { runCatching { it.GetSystemMetricsForDpi(SM_CYSIZEFRAME, dpi) }.getOrNull() }
            ?: User32.INSTANCE.GetSystemMetrics(SM_CYSIZEFRAME)) + padded

        val rectPtr = Pointer(lParam.toLong())
        val adjusted = computeMaximizedClientRect(
            proposed = ScreenRect(
                left = rectPtr.getInt(RECT_LEFT_OFFSET),
                top = rectPtr.getInt(RECT_TOP_OFFSET),
                right = rectPtr.getInt(RECT_RIGHT_OFFSET),
                bottom = rectPtr.getInt(RECT_BOTTOM_OFFSET),
            ),
            workArea = ScreenRect(
                monitorInfo.rcWork.left,
                monitorInfo.rcWork.top,
                monitorInfo.rcWork.right,
                monitorInfo.rcWork.bottom,
            ),
            frameX = frameX,
            frameY = frameY,
        )
        rectPtr.setInt(RECT_LEFT_OFFSET, adjusted.left)
        rectPtr.setInt(RECT_TOP_OFFSET, adjusted.top)
        rectPtr.setInt(RECT_RIGHT_OFFSET, adjusted.right)
        rectPtr.setInt(RECT_BOTTOM_OFFSET, adjusted.bottom)
    }

    companion object {
        fun applyDarkTitleBar(window: Window, isDark: Boolean) {
            if (DesktopOs.current != DesktopOs.Windows || !window.isDisplayable) return
            val pointer = runCatching { Native.getWindowPointer(window) }.getOrNull() ?: return
            applyDarkModeAttribute(HWND(pointer), isDark)
        }
    }
}

private fun applyDwmChromeAttributes(hwnd: HWND, isDark: Boolean, extendShadow: Boolean) {
    val dwm = Win32ChromeNative.dwmapi ?: return
    val roundPref = IntByReference(DWMWCP_ROUND)
    runCatching {
        dwm.DwmSetWindowAttribute(
            hwnd,
            DWMWA_WINDOW_CORNER_PREFERENCE,
            roundPref.pointer,
            Integer.BYTES,
        )
    }
    applyDarkModeAttribute(hwnd, isDark)
    if (extendShadow) {
        val margins = DwmMargins(cyBottomHeight = SHADOW_MARGIN_PX)
        runCatching { dwm.DwmExtendFrameIntoClientArea(hwnd, margins) }
    }
}

private fun applyDarkModeAttribute(hwnd: HWND, isDark: Boolean) {
    val dwm = Win32ChromeNative.dwmapi ?: return
    val value = IntByReference(if (isDark) 1 else 0)
    runCatching {
        val hr = dwm.DwmSetWindowAttribute(
            hwnd,
            DWMWA_USE_IMMERSIVE_DARK_MODE,
            value.pointer,
            Integer.BYTES,
        )
        if (hr != 0) {
            dwm.DwmSetWindowAttribute(
                hwnd,
                DWMWA_USE_IMMERSIVE_DARK_MODE_PRE_20H1,
                value.pointer,
                Integer.BYTES,
            )
        }
    }
}

private fun callPrevOrDef(
    prev: Pointer?,
    hwnd: HWND,
    uMsg: Int,
    wParam: WPARAM,
    lParam: LPARAM,
): LRESULT = if (prev != null) {
    User32.INSTANCE.CallWindowProc(prev, hwnd, uMsg, wParam, lParam)
} else {
    User32.INSTANCE.DefWindowProc(hwnd, uMsg, wParam, lParam)
}

private fun dispatchSyntheticMouseRelease(window: Window) {
    val target = findDeepestHeavyweightOrRoot(window)
    val now = System.currentTimeMillis()
    val release = MouseEvent(
        target,
        MouseEvent.MOUSE_RELEASED,
        now,
        0,
        0,
        0,
        1,
        false,
        MouseEvent.BUTTON1,
    )
    if (EventQueue.isDispatchThread()) {
        runCatching { target.dispatchEvent(release) }
    } else {
        SwingUtilities.invokeLater {
            runCatching { target.dispatchEvent(release) }
        }
    }
}

private fun findDeepestHeavyweightOrRoot(root: Container): Component {
    for (index in 0 until root.componentCount) {
        val child = root.getComponent(index)
        if (child.isShowing && child !is Container) {
            return child
        }
        if (child is Container && child.isShowing) {
            val deeper = findDeepestHeavyweightOrRoot(child)
            if (deeper !== child || child.componentCount == 0) return deeper
        }
    }
    return root
}
