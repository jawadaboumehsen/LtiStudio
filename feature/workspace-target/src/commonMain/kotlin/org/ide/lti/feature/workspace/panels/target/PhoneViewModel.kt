/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/kmp-project-template/blob/main/LICENSE
 */
package org.ide.lti.feature.workspace.panels.target

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.ide.lti.core.domain.workbench.PhoneFacts
import org.ide.lti.core.domain.workbench.PhoneMode
import org.ide.lti.core.domain.workbench.PhoneProbe
import org.ide.lti.core.domain.workbench.ProjectImage

@Immutable
data class PhoneUiState(
    val phones: List<PhoneFacts> = emptyList(),
    val serial: String? = null,
    val images: List<ProjectImage> = emptyList(),
    /** Paths of the images ticked for the plan. */
    val picked: Set<String> = emptySet(),
    val read: Boolean = false,
    val busy: String? = null,
    val error: String? = null,
) {
    val phone: PhoneFacts? get() = phones.firstOrNull { it.serial == serial }
}

/** The phone attached to WSL and the plan of what would go where; it reads and reboots, never writes. */
@Stable
class PhoneViewModel(private val probe: PhoneProbe? = null) : ViewModel() {
    private val _state = MutableStateFlow(PhoneUiState())
    val state: StateFlow<PhoneUiState> = _state.asStateFlow()
    private var workspace: String? = null
    private var job: Job? = null

    /** The card shows [workspaceId]: another workspace's images and picks go, and its read still running stops. */
    fun showFor(workspaceId: String) {
        if (workspace == workspaceId) return
        workspace = workspaceId
        job?.cancel()
        _state.update { PhoneUiState() }
    }

    fun read(workspaceId: String) = busy(workspaceId, "Reading the phone…") {
        val phones = probe!!.read(workspaceId)
        val images = probe.images(workspaceId)
        _state.update { s ->
            if (workspace != workspaceId) return@update s
            s.copy(
                phones = phones,
                serial = s.serial ?: phones.firstOrNull()?.serial,
                images = images,
                picked = s.picked.filter { p -> images.any { it.path == p } }.toSet(),
                read = true,
            )
        }
    }

    fun select(serial: String) = _state.update { it.copy(serial = serial) }

    fun toggle(path: String) = _state.update {
        it.copy(picked = if (path in it.picked) it.picked - path else it.picked + path)
    }

    fun reboot(workspaceId: String, to: PhoneMode) {
        showFor(workspaceId)
        val phone = _state.value.phone ?: return
        busy(workspaceId, "Rebooting to ${to.words} and waiting for it…") {
            val back = probe!!.reboot(workspaceId, phone, to)
            _state.update { s ->
                if (workspace != workspaceId) return@update s
                s.copy(
                    phones = back?.let { b -> s.phones.map { if (it.serial == b.serial) b else it } } ?: s.phones,
                    error = if (back == null) "The phone did not come back in ${to.words} within 90 seconds." else null,
                )
            }
        }
    }

    private fun busy(workspaceId: String, what: String, block: suspend () -> Unit) {
        showFor(workspaceId)
        if (probe == null || _state.value.busy != null) return
        _state.update { it.copy(busy = what, error = null) }
        job = viewModelScope.launch {
            // A job cancelled by showFor may end after the next one started: it must not touch that one's state.
            val self = coroutineContext.job
            fun current() = job === self
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (current()) _state.update { it.copy(error = e.message ?: e::class.simpleName) }
            } finally {
                if (current()) _state.update { it.copy(busy = null) }
            }
        }
    }
}
