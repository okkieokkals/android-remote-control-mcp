@file:Suppress("FunctionNaming", "LongMethod")

package com.danielealbano.androidremotecontrolmcp.ui.screens.switchboard

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.core.triggers.BuiltInAction
import com.danielealbano.androidremotecontrolmcp.services.accessibility.McpAccessibilityService
import com.danielealbano.androidremotecontrolmcp.ui.viewmodels.SwitchboardViewModel
import com.danielealbano.androidremotecontrolmcp.ui.viewmodels.normalizePackageName
import com.danielealbano.androidremotecontrolmcp.utils.PermissionUtils

private data class PermissionSnapshot(
    val accessibility: Boolean,
    val notifications: Boolean,
    val writeSecureSettings: Boolean,
    val writeSettings: Boolean,
)

@Composable
fun MappingsPane(
    viewModel: SwitchboardViewModel,
    modifier: Modifier = Modifier,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permissions = rememberPermissionSnapshot()
    val lanePing by viewModel.lanePing.collectAsStateWithLifecycle()
    var packageDraft by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SectionTitle(stringResource(R.string.switchboard_safety_mode))
        SafetyModeToggle(mode = settings.safetyMode, onSelect = viewModel::setSafetyMode)
        SectionTitle(stringResource(R.string.switchboard_mappings_slots))
        SettingSwitch(
            title = stringResource(R.string.switchboard_essential_key_enabled),
            checked = settings.essentialKeyEnabled,
            onCheckedChange = viewModel::setEssentialKeyEnabled,
        )
        SettingSwitch(
            title = stringResource(R.string.switchboard_ignore_when_locked),
            checked = settings.ignoreWhenLocked,
            onCheckedChange = viewModel::setIgnoreWhenLocked,
        )
        Text(
            text = stringResource(R.string.switchboard_mappings_essential_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MappableSlots.forEach { slot ->
            SlotEditor(
                slot = slot,
                actionId = settings.triggerSlots[slot].orEmpty(),
                template = settings.promptTemplates[slot].orEmpty(),
                onAction = { viewModel.setSlot(slot, it) },
                onTemplate = { viewModel.setPromptTemplate(slot, it) },
            )
        }
        SectionTitle(stringResource(R.string.switchboard_mappings_endpoints))
        SectionTitle(stringResource(R.string.switchboard_default_target))
        DefaultTargetToggle(target = settings.defaultTarget, onSelect = viewModel::setDefaultTarget)
        SavedTextField(
            label = stringResource(R.string.switchboard_pc_url),
            value = settings.pcEndpointUrl,
            onSave = viewModel::setPcEndpointUrl,
        )
        SavedTextField(
            label = stringResource(R.string.switchboard_pc_token),
            value = settings.pcBearerToken,
            onSave = viewModel::setPcBearerToken,
            secret = true,
        )
        SavedTextField(
            label = stringResource(R.string.switchboard_cloud_url),
            value = settings.cloudApiUrl,
            onSave = viewModel::setCloudApiUrl,
        )
        SavedTextField(
            label = stringResource(R.string.switchboard_cloud_key),
            value = settings.cloudApiKey,
            onSave = viewModel::setCloudApiKey,
            secret = true,
        )
        SavedTextField(
            label = stringResource(R.string.switchboard_cloud_model),
            value = settings.cloudModel,
            onSave = viewModel::setCloudModel,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = viewModel::pingPc) {
                Text(stringResource(R.string.switchboard_ping_pc))
            }
            OutlinedButton(onClick = viewModel::pingCloud) {
                Text(stringResource(R.string.switchboard_ping_cloud))
            }
        }
        if (lanePing.isNotBlank()) {
            Text(lanePing, style = MaterialTheme.typography.bodyMedium)
        }
        SectionTitle(stringResource(R.string.switchboard_blocked_apps))
        settings.blockedPackages.sorted().forEach { pkg ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(pkg, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                IconButton(onClick = { viewModel.removeBlockedPackage(pkg) }) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.switchboard_blocked_remove, pkg))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = packageDraft,
                onValueChange = { packageDraft = it },
                modifier = Modifier.weight(1f),
                label = { Text(stringResource(R.string.switchboard_blocked_hint)) },
                singleLine = true,
            )
            OutlinedButton(
                onClick = {
                    if (normalizePackageName(packageDraft) != null) {
                        viewModel.addBlockedPackage(packageDraft)
                        packageDraft = ""
                    }
                },
            ) {
                Text(stringResource(R.string.switchboard_blocked_add))
            }
        }
        SectionTitle(stringResource(R.string.switchboard_permissions))
        PermissionRow(
            title = stringResource(R.string.switchboard_permission_accessibility),
            granted = permissions.accessibility,
            onOpen = { openSettings(context, Settings.ACTION_ACCESSIBILITY_SETTINGS) },
        )
        PermissionRow(
            title = stringResource(R.string.switchboard_permission_notifications),
            granted = permissions.notifications,
            onOpen = {
                openSettings(context, Settings.ACTION_APP_NOTIFICATION_SETTINGS) { intent ->
                    intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            },
        )
        PermissionRow(
            title = stringResource(R.string.switchboard_permission_write_secure),
            granted = permissions.writeSecureSettings,
            hint = stringResource(R.string.switchboard_permission_secure_hint),
            onOpen = {
                val uri = Uri.fromParts("package", context.packageName, null)
                openSettings(context, Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)
            },
        )
        PermissionRow(
            title = stringResource(R.string.switchboard_permission_write_settings),
            granted = permissions.writeSettings,
            hint = stringResource(R.string.switchboard_permission_write_settings_hint),
            onOpen = {
                openSettings(context, Settings.ACTION_MANAGE_WRITE_SETTINGS) { intent ->
                    intent.data = Uri.parse("package:${context.packageName}")
                }
            },
        )
        val grantSnippet = adbGrantSnippet(context.packageName)
        SelectionContainer {
            Text(
                text = grantSnippet,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        OutlinedButton(
            onClick = {
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard.setPrimaryClip(ClipData.newPlainText("adb", grantSnippet))
                copied = true
            },
        ) {
            Text(
                stringResource(
                    if (copied) R.string.switchboard_adb_grant_copied else R.string.switchboard_adb_grant_copy,
                ),
            )
        }
    }
}

private fun adbGrantSnippet(packageName: String): String =
    "adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS\n" +
        "adb shell appops set $packageName WRITE_SETTINGS allow"

@Composable
private fun SettingSwitch(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth().toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.minimumInteractiveComponentSize(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlotEditor(
    slot: String,
    actionId: String,
    template: String,
    onAction: (String) -> Unit,
    onTemplate: (String) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(slotLabel(slot)), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BuiltInAction.entries.forEach { action ->
                    FilterChip(
                        selected = actionId == action.id,
                        onClick = { onAction(action.id) },
                        label = { Text(stringResource(actionLabel(action.id))) },
                    )
                }
                if (actionId.isNotBlank() && BuiltInAction.fromId(actionId) == null) {
                    FilterChip(selected = true, onClick = {}, label = { Text(actionId) })
                }
            }
            if (actionId == BuiltInAction.CUSTOM_PROMPT_PUSH.id) {
                SavedTextField(
                    label = stringResource(R.string.switchboard_mappings_prompt),
                    value = template,
                    onSave = onTemplate,
                    singleLine = false,
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    granted: Boolean,
    onOpen: () -> Unit,
    hint: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    text =
                        stringResource(
                            if (granted) R.string.switchboard_permission_granted else R.string.switchboard_permission_missing,
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
            OutlinedButton(onClick = onOpen) {
                Text(stringResource(R.string.switchboard_permission_open_settings))
            }
        }
        if (hint != null) {
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun rememberPermissionSnapshot(): PermissionSnapshot {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var snapshot by remember { mutableStateOf(readPermissions(context)) }
    DisposableEffect(lifecycle, context) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) snapshot = readPermissions(context)
            }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return snapshot
}

private fun readPermissions(context: Context): PermissionSnapshot =
    PermissionSnapshot(
        accessibility = PermissionUtils.isAccessibilityServiceEnabled(context, McpAccessibilityService::class.java),
        notifications = PermissionUtils.isNotificationPermissionGranted(context),
        writeSecureSettings =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_SECURE_SETTINGS,
            ) == PackageManager.PERMISSION_GRANTED,
        writeSettings = Settings.System.canWrite(context),
    )

private fun openSettings(
    context: Context,
    action: String,
    data: Uri? = null,
    extras: (Intent) -> Unit = {},
) {
    val intent =
        Intent(action, data).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            extras(this)
        }
    runCatching { context.startActivity(intent) }
}
