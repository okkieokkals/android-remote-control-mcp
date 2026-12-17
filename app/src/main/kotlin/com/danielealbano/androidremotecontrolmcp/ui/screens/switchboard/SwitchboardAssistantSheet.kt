@file:Suppress("FunctionNaming")

package com.danielealbano.androidremotecontrolmcp.ui.screens.switchboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.ui.viewmodels.AssistantChatLine
import com.danielealbano.androidremotecontrolmcp.ui.viewmodels.SwitchboardViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwitchboardAssistantSheet(viewModel: SwitchboardViewModel) {
    val open by viewModel.assistantOpen.collectAsStateWithLifecycle()
    if (!open) return
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val busy by viewModel.assistantBusy.collectAsStateWithLifecycle()
    val chat by viewModel.chat.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = viewModel::dismissAssistant,
        sheetState = sheetState,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.switchboard_assistant_title), style = MaterialTheme.typography.titleLarge)
            if (settings.cloudApiKey.isBlank()) {
                Text(
                    text = stringResource(R.string.switchboard_assistant_no_key),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(chat, key = { it.key }) { line ->
                    ChatLine(line)
                }
            }
            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = viewModel::setDraft,
                    modifier = Modifier.weight(1f),
                    label = { Text(stringResource(R.string.switchboard_assistant_hint)) },
                    enabled = !busy,
                )
                IconButton(onClick = viewModel::sendAssistant, enabled = !busy && draft.isNotBlank()) {
                    Icon(
                        Icons.Default.Send,
                        contentDescription = stringResource(R.string.switchboard_assistant_send),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatLine(line: AssistantChatLine) {
    val text =
        when (line) {
            is AssistantChatLine.User -> line.text
            is AssistantChatLine.Reply -> line.text
            is AssistantChatLine.MissingKey -> stringResource(R.string.switchboard_assistant_no_key)
            is AssistantChatLine.Failure -> line.text
        }
    val color =
        when (line) {
            is AssistantChatLine.User -> MaterialTheme.colorScheme.onSurface
            is AssistantChatLine.Reply -> MaterialTheme.colorScheme.primary
            is AssistantChatLine.MissingKey, is AssistantChatLine.Failure -> MaterialTheme.colorScheme.error
        }
    Text(text = text, color = color, style = MaterialTheme.typography.bodyMedium)
}
