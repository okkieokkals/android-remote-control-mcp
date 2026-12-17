package com.danielealbano.androidremotecontrolmcp.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danielealbano.androidremotecontrolmcp.core.assistant.ActivityLog
import com.danielealbano.androidremotecontrolmcp.core.assistant.ActivityLogLine
import com.danielealbano.androidremotecontrolmcp.core.assistant.AssistantReply
import com.danielealbano.androidremotecontrolmcp.core.assistant.AssistantSession
import com.danielealbano.androidremotecontrolmcp.core.assistant.SwitchboardAssistant
import com.danielealbano.androidremotecontrolmcp.core.routing.DispatchResult
import com.danielealbano.androidremotecontrolmcp.core.routing.DualLaneDispatcher
import com.danielealbano.androidremotecontrolmcp.core.routing.pcHealthUrl
import com.danielealbano.androidremotecontrolmcp.core.safety.ApprovalChoice
import com.danielealbano.androidremotecontrolmcp.core.safety.PendingApproval
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyGateManager
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyMode
import com.danielealbano.androidremotecontrolmcp.core.safety.allows
import com.danielealbano.androidremotecontrolmcp.core.settings.SwitchboardSettings
import com.danielealbano.androidremotecontrolmcp.core.settings.SwitchboardSettingsRepository
import com.danielealbano.androidremotecontrolmcp.core.triggers.ActionDispatcher
import com.danielealbano.androidremotecontrolmcp.core.triggers.TriggerEffects
import com.danielealbano.androidremotecontrolmcp.data.model.ServerStatus
import com.danielealbano.androidremotecontrolmcp.services.mcp.McpServerService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

sealed interface AssistantChatLine {
    val key: Long

    data class User(
        override val key: Long,
        val text: String,
    ) : AssistantChatLine

    data class Reply(
        override val key: Long,
        val text: String,
    ) : AssistantChatLine

    data class MissingKey(
        override val key: Long,
    ) : AssistantChatLine

    data class Failure(
        override val key: Long,
        val text: String,
    ) : AssistantChatLine
}

@HiltViewModel
class SwitchboardViewModel
    @Inject
    constructor(
        private val settingsRepository: SwitchboardSettingsRepository,
        private val gate: SafetyGateManager,
        private val actions: ActionDispatcher,
        private val dispatcher: DualLaneDispatcher,
        private val assistant: SwitchboardAssistant,
        private val session: AssistantSession,
        private val effects: TriggerEffects,
        activityLog: ActivityLog,
    ) : ViewModel() {
        val settings: StateFlow<SwitchboardSettings> = settingsRepository.settings
        val pending: StateFlow<List<PendingApproval>> = gate.pendingQueue
        val activity: StateFlow<List<ActivityLogLine>> = activityLog.lines

        private val lineIds = AtomicLong(1)

        private val _serverStatus = MutableStateFlow(McpServerService.serverStatus.value)
        val serverStatus: StateFlow<ServerStatus> = _serverStatus.asStateFlow()

        private val _assistantOpen = MutableStateFlow(false)
        val assistantOpen: StateFlow<Boolean> = _assistantOpen.asStateFlow()

        private val _draft = MutableStateFlow("")
        val draft: StateFlow<String> = _draft.asStateFlow()

        private val assistantBusyState = MutableStateFlow(false)
        val assistantBusy: StateFlow<Boolean> = assistantBusyState.asStateFlow()

        private val _chat = MutableStateFlow<List<AssistantChatLine>>(emptyList())
        val chat: StateFlow<List<AssistantChatLine>> = _chat.asStateFlow()

        private val _lanePing = MutableStateFlow("")
        val lanePing: StateFlow<String> = _lanePing.asStateFlow()

        init {
            viewModelScope.launch {
                McpServerService.serverStatus.collect { _serverStatus.value = it }
            }
            viewModelScope.launch {
                session.request.collect { request ->
                    if (request == null) return@collect
                    _assistantOpen.value = true
                    if (!request.prompt.isNullOrBlank()) _draft.value = request.prompt
                    session.acknowledge(request.id)
                }
            }
        }

        fun setDraft(value: String) {
            _draft.value = value
        }

        fun openAssistant() {
            _assistantOpen.value = true
        }

        fun dismissAssistant() {
            _assistantOpen.value = false
        }

        fun clearChat() {
            _chat.value = emptyList()
        }

        fun pingPc() {
            val snapshot = settings.value
            pingLane(pc = true, url = snapshot.pcEndpointUrl, token = snapshot.pcBearerToken)
        }

        fun pingCloud() {
            val snapshot = settings.value
            pingLane(pc = false, url = snapshot.cloudApiUrl, token = snapshot.cloudApiKey)
        }

        private fun pingLane(
            pc: Boolean,
            url: String,
            token: String,
        ) {
            val label = if (pc) "PC" else "Cloud"
            if (url.isBlank()) {
                _lanePing.value = "$label URL is blank."
                return
            }
            val target =
                if (pc) {
                    runCatching { pcHealthUrl(url) }.getOrElse {
                        _lanePing.value = "PC URL is not a valid http(s) URL."
                        return
                    }
                } else {
                    url.trim()
                }
            viewModelScope.launch {
                _lanePing.value = "Pinging $label…"
                _lanePing.value = pingMessage(label, dispatcher.pingHttp(target, token))
            }
        }

        fun runAction(actionId: String) {
            actions.dispatch(actionId)
        }

        fun setSafetyMode(mode: SafetyMode) {
            viewModelScope.launch {
                settingsRepository.setSafetyMode(mode)
                effects.refreshSafetyTile()
            }
        }

        fun setEssentialKeyEnabled(enabled: Boolean) {
            viewModelScope.launch { settingsRepository.setEssentialKeyEnabled(enabled) }
        }

        fun setIgnoreWhenLocked(ignore: Boolean) {
            viewModelScope.launch { settingsRepository.setIgnoreWhenLocked(ignore) }
        }

        fun resolve(
            id: String,
            choice: ApprovalChoice,
        ) {
            gate.resolve(id, choice.allows())
        }

        fun setSlot(
            slot: String,
            actionId: String,
        ) {
            viewModelScope.launch { settingsRepository.mapTrigger(slot, actionId) }
        }

        fun setPromptTemplate(
            slot: String,
            template: String,
        ) {
            viewModelScope.launch { settingsRepository.setPromptTemplate(slot, template) }
        }

        fun setPcEndpointUrl(url: String) {
            viewModelScope.launch { settingsRepository.setPcEndpointUrl(url) }
        }

        fun setPcBearerToken(token: String) {
            viewModelScope.launch { settingsRepository.setPcBearerToken(token) }
        }

        fun setCloudApiUrl(url: String) {
            viewModelScope.launch { settingsRepository.setCloudApiUrl(url) }
        }

        fun setCloudApiKey(key: String) {
            viewModelScope.launch { settingsRepository.setCloudApiKey(key) }
        }

        fun setCloudModel(model: String) {
            viewModelScope.launch { settingsRepository.setCloudModel(model) }
        }

        fun setDefaultTarget(target: String) {
            viewModelScope.launch { settingsRepository.setDefaultTarget(target) }
        }

        fun addBlockedPackage(raw: String) {
            val name = normalizePackageName(raw) ?: return
            viewModelScope.launch {
                val current = settingsRepository.readSnapshot().blockedPackages
                settingsRepository.setBlockedPackages(current + name)
            }
        }

        fun removeBlockedPackage(name: String) {
            viewModelScope.launch {
                val current = settingsRepository.readSnapshot().blockedPackages
                settingsRepository.setBlockedPackages(current - name)
            }
        }

        fun sendAssistant() {
            val text = _draft.value.trim()
            if (text.isEmpty() || assistantBusyState.value) return
            _draft.value = ""
            _chat.update { it + AssistantChatLine.User(lineIds.getAndIncrement(), text) }
            viewModelScope.launch {
                assistantBusyState.value = true
                val reply =
                    runCatching { assistant.ask(text) }.getOrElse { error ->
                        AssistantReply.Failed(error.javaClass.simpleName)
                    }
                val line =
                    when (reply) {
                        is AssistantReply.Message -> AssistantChatLine.Reply(lineIds.getAndIncrement(), reply.text)
                        AssistantReply.MissingCloudKey -> AssistantChatLine.MissingKey(lineIds.getAndIncrement())
                        is AssistantReply.Failed -> AssistantChatLine.Failure(lineIds.getAndIncrement(), reply.message)
                    }
                _chat.update { it + line }
                assistantBusyState.value = false
            }
        }
    }

private fun pingMessage(
    label: String,
    result: DispatchResult,
): String =
    when (result) {
        is DispatchResult.DeliveredToPc -> "$label reachable (HTTP ${result.httpStatus})."
        is DispatchResult.CloudResponse -> "$label reachable (HTTP ${result.httpStatus})."
        is DispatchResult.Error -> "$label: ${result.message}"
    }

/** Package names only. Blank and whitespace are rejected. */
fun normalizePackageName(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
    return trimmed
}
