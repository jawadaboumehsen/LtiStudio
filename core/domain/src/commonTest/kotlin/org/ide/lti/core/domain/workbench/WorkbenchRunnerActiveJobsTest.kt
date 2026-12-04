/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.core.domain.workbench

import kotlinx.coroutines.test.runTest
import org.ide.lti.core.domain.pipeline.PipelineFixture
import org.ide.lti.core.domain.pipeline.toolkit.AckStore
import org.ide.lti.core.domain.pipeline.toolkit.JobLock
import org.ide.lti.core.domain.pipeline.toolkit.JobLockHandle
import org.ide.lti.core.domain.pipeline.toolkit.LockResult
import org.ide.lti.core.domain.pipeline.toolkit.RestorePointStore
import org.ide.lti.core.domain.ports.PipelineExecutionPort
import org.ide.lti.core.domain.repository.workspace.WorkspaceRepository
import org.ide.lti.core.model.workspace.Workspace
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class WorkbenchRunnerActiveJobsTest {
    @Test
    fun activeJobsIncrementsDuringJobAndResetsOnSuccessAndFailure() = runTest {
        val fixture = PipelineFixture()
        val workspace = fixture.workspace
        var observedDuringJob = -1
        var releases = 0

        val workspaces = fake<WorkspaceRepository> { name, args ->
            check(name == "getWorkspace") { "Unexpected WorkspaceRepository call: $name" }
            workspace.takeIf { it.id == args[0] }
        }
        val lock = object : JobLock {
            override suspend fun acquire(workspace: Workspace, holderName: String): LockResult = LockResult.Acquired(
                object : JobLockHandle {
                    override val holderName: String = holderName
                    override val workspace: Workspace = workspace
                    override suspend fun release() {
                        releases++
                    }
                },
            )

            override suspend fun currentHolder(workspace: Workspace): String? = null

            override suspend fun release(workspace: Workspace, holderName: String?) = Unit
        }
        val runner = WorkbenchRunner(
            workspaces = workspaces,
            port = unused<PipelineExecutionPort>(),
            lock = lock,
            restorePoints = unused<RestorePointStore>(),
            acknowledgements = unused<AckStore>(),
        )

        assertEquals(0, runner.activeJobs.value)

        runner.job(workspace.id, "Inspect", checkLinks = false) {
            observedDuringJob = runner.activeJobs.value
        }

        assertEquals(1, observedDuringJob)
        assertEquals(0, runner.activeJobs.value)
        assertEquals(1, releases)

        assertFailsWith<IllegalStateException> {
            runner.job<Unit>(workspace.id, "Fail", checkLinks = false) {
                assertEquals(1, runner.activeJobs.value)
                error("boom")
            }
        }

        assertEquals(0, runner.activeJobs.value)
        assertEquals(2, releases)
    }

    private inline fun <reified T> unused(): T = fake { name, _ -> error("Unexpected $name") }

    private inline fun <reified T> fake(crossinline call: (String, Array<out Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            call(method.name, args.orEmpty())
        } as T
}
