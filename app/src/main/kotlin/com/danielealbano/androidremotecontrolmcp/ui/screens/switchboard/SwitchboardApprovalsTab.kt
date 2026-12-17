@file:Suppress("FunctionNaming")

package com.danielealbano.androidremotecontrolmcp.ui.screens.switchboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.core.assistant.ActivityLog
import com.danielealbano.androidremotecontrolmcp.core.safety.ApprovalChoice
import com.danielealbano.androidremotecontrolmcp.core.safety.PendingApproval
import com.danielealbano.androidremotecontrolmcp.core.safety.toCardState
import com.danielealbano.androidremotecontrolmcp.ui.viewmodels.SwitchboardViewModel
import kotlinx.coroutines.delay

@Composable
fun ApprovalsPane(
    viewModel: SwitchboardViewModel,
    modifier: Modifier = Modifier,
) {
    val pending by viewModel.pending.collectAsStateWithLifecycle()
    val activity by viewModel.activity.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(pending.isNotEmpty()) {
        while (pending.isNotEmpty()) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (pending.isEmpty()) {
            Text(stringResource(R.string.switchboard_approvals_empty), style = MaterialTheme.typography.bodyLarge)
        } else {
            pending.forEach { approval ->
                ApprovalCard(
                    approval = approval,
                    nowMs = now,
                    onChoice = { choice -> viewModel.resolve(approval.id, choice) },
                )
            }
        }
        SectionTitle(stringResource(R.string.switchboard_feed_title))
        if (activity.isEmpty()) {
            Text(stringResource(R.string.switchboard_feed_empty), style = MaterialTheme.typography.bodyMedium)
        } else {
            activity.asReversed().forEach { line ->
                val kind =
                    stringResource(
                        if (line.kind == ActivityLog.KIND_TOOL) {
                            R.string.switchboard_log_tool
                        } else {
                            R.string.switchboard_log_push
                        },
                    )
                Text(
                    text = "$kind · ${line.message}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
internal fun ApprovalCard(
    approval: PendingApproval,
    nowMs: Long,
    onChoice: (ApprovalChoice) -> Unit,
) {
    val card = approval.toCardState(nowMs)
    val remaining =
        if (card.timedOut) {
            stringResource(R.string.switchboard_approval_timed_out)
        } else {
            stringResource(R.string.switchboard_approval_remaining, ((card.remainingMs + 999) / 1000).toInt())
        }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(card.title, style = MaterialTheme.typography.titleMedium)
            Text(card.summary, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = "${card.source} · $remaining",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onChoice(ApprovalChoice.ALLOW) }) {
                    Text(stringResource(R.string.safety_approval_allow))
                }
                OutlinedButton(onClick = { onChoice(ApprovalChoice.DENY) }) {
                    Text(stringResource(R.string.safety_approval_deny))
                }
            }
        }
    }
}
