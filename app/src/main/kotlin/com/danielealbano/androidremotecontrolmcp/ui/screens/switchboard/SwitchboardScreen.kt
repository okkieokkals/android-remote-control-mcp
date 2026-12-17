@file:Suppress("FunctionNaming", "LongMethod")

package com.danielealbano.androidremotecontrolmcp.ui.screens.switchboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.core.triggers.BuiltInAction
import com.danielealbano.androidremotecontrolmcp.data.model.ServerStatus
import com.danielealbano.androidremotecontrolmcp.ui.viewmodels.SwitchboardViewModel

private enum class SwitchboardPane {
    Control,
    Approvals,
    Mappings,
}

@Composable
fun SwitchboardScreen(
    modifier: Modifier = Modifier,
    viewModel: SwitchboardViewModel = hiltViewModel(),
) {
    var paneIndex by rememberSaveable { mutableIntStateOf(SwitchboardPane.Control.ordinal) }
    val pane = SwitchboardPane.entries[paneIndex]
    val pending by viewModel.pending.collectAsStateWithLifecycle()
    val approvals =
        if (pending.isEmpty()) {
            stringResource(R.string.switchboard_tab_approvals)
        } else {
            stringResource(R.string.switchboard_tab_approvals) + " (${pending.size})"
        }
    val labels =
        listOf(
            stringResource(R.string.switchboard_tab_control),
            approvals,
            stringResource(R.string.switchboard_tab_mappings),
        )
    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            if (pane == SwitchboardPane.Control) {
                ExtendedFloatingActionButton(
                    onClick = viewModel::openAssistant,
                    icon = { Icon(Icons.Default.Chat, contentDescription = null) },
                    text = { Text(stringResource(R.string.switchboard_ask_assistant)) },
                )
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            PrimaryScrollableTabRow(selectedTabIndex = paneIndex) {
                labels.forEachIndexed { index, label ->
                    Tab(
                        selected = paneIndex == index,
                        onClick = { paneIndex = index },
                        text = { Text(label) },
                    )
                }
            }
            when (pane) {
                SwitchboardPane.Control -> ControlPane(viewModel, Modifier.fillMaxSize())
                SwitchboardPane.Approvals -> ApprovalsPane(viewModel, Modifier.fillMaxSize())
                SwitchboardPane.Mappings -> MappingsPane(viewModel, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun ControlPane(
    viewModel: SwitchboardViewModel,
    modifier: Modifier = Modifier,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val serverStatus by viewModel.serverStatus.collectAsStateWithLifecycle()
    Column(
        modifier =
            modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.switchboard_server_label), style = MaterialTheme.typography.titleMedium)
                Text(serverStatusLabel(serverStatus), style = MaterialTheme.typography.bodyLarge)
                if (serverStatus is ServerStatus.Error) {
                    Text(
                        text = (serverStatus as ServerStatus.Error).message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(stringResource(R.string.switchboard_safety_mode))
            SafetyModeToggle(mode = settings.safetyMode, onSelect = viewModel::setSafetyMode)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(stringResource(R.string.switchboard_quick_actions))
            QuickActionRow(
                onPushScreen = { viewModel.runAction(BuiltInAction.PUSH_SCREEN_TO_PC.id) },
                onClipboard = { viewModel.runAction(BuiltInAction.PUSH_CLIPBOARD_TO_PC.id) },
                onCycle = { viewModel.runAction(BuiltInAction.CYCLE_SAFETY_MODE.id) },
                onAssistant = { viewModel.runAction(BuiltInAction.OPEN_CONTROL_ASSISTANT.id) },
            )
        }
    }
}

@Composable
private fun serverStatusLabel(status: ServerStatus): String =
    when (status) {
        is ServerStatus.Running -> stringResource(R.string.switchboard_status_running, status.port)
        is ServerStatus.Stopped -> stringResource(R.string.switchboard_status_stopped)
        is ServerStatus.Starting -> stringResource(R.string.switchboard_status_starting)
        is ServerStatus.Stopping -> stringResource(R.string.switchboard_status_stopping)
        is ServerStatus.Error -> stringResource(R.string.switchboard_status_error)
    }
