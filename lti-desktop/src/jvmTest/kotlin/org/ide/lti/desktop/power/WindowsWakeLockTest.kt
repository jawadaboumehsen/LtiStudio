/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.ide.lti.desktop.power

import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowsWakeLockTest {
    @Test
    fun acquiresReleasesIdempotentlyAndClearsOnClose() {
        val calls = mutableListOf<Int>()
        val backend = object : WakeLockBackend {
            override val isSupported: Boolean = true
            override fun setExecutionState(flags: Int): Boolean {
                calls += flags
                return true
            }
        }
        val wakeLock = WindowsWakeLock(
            backend = backend,
            executorFactory = { SameThreadExecutorService() },
        )

        assertFalse(wakeLock.isHolding)
        wakeLock.setActive(false)
        assertTrue(calls.isEmpty())

        wakeLock.setActive(true)
        wakeLock.setActive(true)
        assertTrue(wakeLock.isHolding)
        assertEquals(listOf(WindowsWakeLock.FLAGS_AWAKE), calls)

        wakeLock.setActive(false)
        assertFalse(wakeLock.isHolding)
        assertEquals(listOf(WindowsWakeLock.FLAGS_AWAKE, WindowsWakeLock.FLAGS_CLEAR), calls)

        wakeLock.setActive(true)
        assertTrue(wakeLock.isHolding)
        wakeLock.close()
        assertFalse(wakeLock.isHolding)
        assertEquals(
            listOf(
                WindowsWakeLock.FLAGS_AWAKE,
                WindowsWakeLock.FLAGS_CLEAR,
                WindowsWakeLock.FLAGS_AWAKE,
                WindowsWakeLock.FLAGS_CLEAR,
            ),
            calls,
        )
    }

    private class SameThreadExecutorService : AbstractExecutorService() {
        private var shutdown = false

        override fun shutdown() {
            shutdown = true
        }

        override fun shutdownNow(): MutableList<Runnable> {
            shutdown = true
            return mutableListOf()
        }

        override fun isShutdown(): Boolean = shutdown
        override fun isTerminated(): Boolean = shutdown
        override fun awaitTermination(timeout: Long, unit: TimeUnit): Boolean = true

        override fun execute(command: Runnable) {
            command.run()
        }
    }
}
