/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.ide.lti.desktop.power

import com.sun.jna.Native
import com.sun.jna.win32.StdCallLibrary
import org.ide.lti.desktop.tray.DesktopOs
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

private const val ES_CONTINUOUS = 0x80000000.toInt()
private const val ES_SYSTEM_REQUIRED = 0x00000001
private const val SHUTDOWN_WAIT_MS = 500L

private interface Win32ExecutionStateApi : StdCallLibrary {
    @Suppress("FunctionName")
    fun SetThreadExecutionState(esFlags: Int): Int
}

internal interface WakeLockBackend {
    val isSupported: Boolean
    fun setExecutionState(flags: Int): Boolean
}

internal object Kernel32WakeLockBackend : WakeLockBackend {
    override val isSupported: Boolean = DesktopOs.current == DesktopOs.Windows

    private val api: Win32ExecutionStateApi? by lazy {
        if (!isSupported) {
            null
        } else {
            runCatching {
                Native.load("kernel32", Win32ExecutionStateApi::class.java)
            }.getOrNull()
        }
    }

    override fun setExecutionState(flags: Int): Boolean {
        val loaded = api ?: return false
        return runCatching { loaded.SetThreadExecutionState(flags) != 0 }.getOrDefault(false)
    }
}

/**
 * Prevents Windows system sleep while long ROM builds, EROFS repacks, or device operations run.
 *
 * Win32 `SetThreadExecutionState(ES_CONTINUOUS | ...)` binds its state to the calling OS thread, so
 * all acquire and release calls are serialized onto a dedicated daemon executor thread.
 */
internal class WindowsWakeLock(
    private val backend: WakeLockBackend = Kernel32WakeLockBackend,
    executorFactory: () -> ExecutorService = {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "lti-windows-wakelock").apply { isDaemon = true }
        }
    },
) : AutoCloseable {
    private val lock = Any()
    private val executor: ExecutorService by lazy(executorFactory)
    private var executorStarted = false
    private var active = false
    private var closed = false

    val isHolding: Boolean
        get() = synchronized(lock) { active }

    fun setActive(keepAwake: Boolean) {
        val flags = synchronized(lock) {
            if (closed || keepAwake == active) return
            active = keepAwake
            if (!backend.isSupported) return
            executorStarted = true
            if (keepAwake) {
                ES_CONTINUOUS or ES_SYSTEM_REQUIRED
            } else {
                ES_CONTINUOUS
            }
        }
        runCatching {
            executor.execute {
                runCatching { backend.setExecutionState(flags) }
            }
        }
    }

    override fun close() {
        val needsClear = synchronized(lock) {
            if (closed) return
            val wasActive = active
            active = false
            closed = true
            wasActive && backend.isSupported && executorStarted
        }
        if (needsClear) {
            runCatching {
                executor
                    .submit { runCatching { backend.setExecutionState(ES_CONTINUOUS) } }
                    .get(SHUTDOWN_WAIT_MS, TimeUnit.MILLISECONDS)
            }
        }
        if (executorStarted) {
            executor.shutdownNow()
        }
    }

    companion object {
        const val FLAGS_AWAKE = ES_CONTINUOUS or ES_SYSTEM_REQUIRED
        const val FLAGS_CLEAR = ES_CONTINUOUS
    }
}
