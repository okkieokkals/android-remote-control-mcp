@file:Suppress("FunctionNaming", "LongParameterList")

package com.danielealbano.androidremotecontrolmcp.ui.screens.switchboard

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyMode
import com.danielealbano.androidremotecontrolmcp.core.settings.DEFAULT_TARGET_AUTO
import com.danielealbano.androidremotecontrolmcp.core.settings.DEFAULT_TARGET_CLOUD
import com.danielealbano.androidremotecontrolmcp.core.settings.DEFAULT_TARGET_PC
import com.danielealbano.androidremotecontrolmcp.core.triggers.BuiltInAction
import com.danielealbano.androidremotecontrolmcp.core.triggers.TriggerSlot

@Composable
fun SafetyModeToggle(
    mode: SafetyMode,
    onSelect: (SafetyMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val modes = SafetyMode.entries
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        modes.forEachIndexed { index, item ->
            SegmentedButton(
                selected = mode == item,
                onClick = { onSelect(item) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                label = { Text(stringResource(safetyModeLabel(item))) },
            )
        }
    }
}

@Composable
fun DefaultTargetToggle(
    target: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options =
        listOf(
            DEFAULT_TARGET_AUTO to R.string.switchboard_target_auto,
            DEFAULT_TARGET_PC to R.string.switchboard_target_pc,
            DEFAULT_TARGET_CLOUD to R.string.switchboard_target_cloud,
        )
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = target == value,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                label = { Text(stringResource(label)) },
            )
        }
    }
}

@Composable
fun SavedTextField(
    label: String,
    value: String,
    onSave: (String) -> Unit,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
    singleLine: Boolean = true,
) {
    var text by remember { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    var edited by remember { mutableStateOf(false) }
    var revealed by remember { mutableStateOf(false) }
    val latestSave by rememberUpdatedState(onSave)
    val latestText by rememberUpdatedState(text)
    val latestEdited by rememberUpdatedState(edited)
    LaunchedEffect(value) {
        if (!focused) {
            text = value
            edited = false
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (latestEdited) latestSave(latestText)
        }
    }
    OutlinedTextField(
        value = text,
        onValueChange = {
            edited = true
            text = it
        },
        modifier =
            modifier
                .fillMaxWidth()
                .onFocusChanged { state ->
                    val now = state.isFocused
                    if (focused && !now && edited) onSave(text)
                    focused = now
                },
        label = { Text(label) },
        singleLine = singleLine,
        visualTransformation =
            if (secret && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions =
            KeyboardOptions(
                keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text,
                imeAction = ImeAction.Done,
            ),
        keyboardActions = KeyboardActions(onDone = { if (edited) onSave(text) }),
        trailingIcon =
            if (secret) {
                {
                    IconButton(onClick = { revealed = !revealed }) {
                        Icon(
                            imageVector = if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription =
                                stringResource(
                                    if (revealed) R.string.switchboard_hide_secret else R.string.switchboard_show_secret,
                                ),
                        )
                    }
                }
            } else {
                null
            },
    )
}

@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(text = text, style = MaterialTheme.typography.titleMedium, modifier = modifier)
}

@Composable
fun QuickActionRow(
    onPushScreen: () -> Unit,
    onClipboard: () -> Unit,
    onCycle: () -> Unit,
    onAssistant: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(onClick = onPushScreen, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.switchboard_action_push_screen_to_pc_short))
            }
            FilledTonalButton(onClick = onClipboard, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.switchboard_action_push_clipboard_to_pc_short))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(onClick = onCycle, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.switchboard_action_cycle_safety_mode_short))
            }
            FilledTonalButton(onClick = onAssistant, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.switchboard_action_open_control_assistant_short))
            }
        }
    }
}

@StringRes
fun safetyModeLabel(mode: SafetyMode): Int =
    when (mode) {
        SafetyMode.READ_ONLY -> R.string.switchboard_mode_read_only
        SafetyMode.ASK_FIRST -> R.string.switchboard_mode_ask_first
        SafetyMode.FULL_AUTO -> R.string.switchboard_mode_full_auto
    }

@StringRes
fun slotLabel(slot: String): Int =
    when (slot) {
        TriggerSlot.SHORTCUT_1 -> R.string.switchboard_slot_shortcut_1
        TriggerSlot.SHORTCUT_2 -> R.string.switchboard_slot_shortcut_2
        TriggerSlot.SHORTCUT_3 -> R.string.switchboard_slot_shortcut_3
        TriggerSlot.SHORTCUT_4 -> R.string.switchboard_slot_shortcut_4
        TriggerSlot.QS_TILE -> R.string.switchboard_slot_qs_tile
        TriggerSlot.ESSENTIAL_SINGLE -> R.string.switchboard_slot_essential_single
        TriggerSlot.ESSENTIAL_DOUBLE -> R.string.switchboard_slot_essential_double
        TriggerSlot.ESSENTIAL_TRIPLE -> R.string.switchboard_slot_essential_triple
        TriggerSlot.ESSENTIAL_LONG -> R.string.switchboard_slot_essential_long
        else -> R.string.switchboard_slot_unknown
    }

@StringRes
fun actionLabel(actionId: String): Int =
    when (BuiltInAction.fromId(actionId)) {
        BuiltInAction.PUSH_SCREEN_TO_PC -> R.string.switchboard_action_push_screen_to_pc
        BuiltInAction.PUSH_CLIPBOARD_TO_PC -> R.string.switchboard_action_push_clipboard_to_pc
        BuiltInAction.OPEN_CONTROL_ASSISTANT -> R.string.switchboard_action_open_control_assistant
        BuiltInAction.CYCLE_SAFETY_MODE -> R.string.switchboard_action_cycle_safety_mode
        BuiltInAction.CUSTOM_PROMPT_PUSH -> R.string.switchboard_action_custom_prompt_push
        null -> R.string.switchboard_action_unknown
    }

val MappableSlots: List<String> =
    listOf(
        TriggerSlot.SHORTCUT_1,
        TriggerSlot.SHORTCUT_2,
        TriggerSlot.SHORTCUT_3,
        TriggerSlot.SHORTCUT_4,
        TriggerSlot.QS_TILE,
        TriggerSlot.ESSENTIAL_SINGLE,
        TriggerSlot.ESSENTIAL_DOUBLE,
        TriggerSlot.ESSENTIAL_TRIPLE,
        TriggerSlot.ESSENTIAL_LONG,
    )
