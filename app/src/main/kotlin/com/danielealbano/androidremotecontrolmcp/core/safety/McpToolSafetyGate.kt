package com.danielealbano.androidremotecontrolmcp.core.safety

import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Phase 1 MCP approval wait. The gate's own default stays 45 s for non-MCP callers. */
internal const val MCP_APPROVAL_TIMEOUT_MS: Long = 30_000L

/**
 * Read-only MCP tools. Anything not listed here or in [ELEVATED_SHELL_TOOL_NAMES] is [ActionRisk.WRITE_DEVICE_OR_UI].
 * [ActionRisk.WRITE_APP_SETTING] is reserved for on-phone assistant tools and is never inferred from an MCP name.
 */
internal val READ_TOOL_NAMES: Set<String> =
    setOf(
        "get_screen_state",
        "get_node_screenshots",
        "find_nodes",
        "get_clipboard",
        "wait_for_node",
        "wait_for_idle",
        "get_node_details",
        "list_storage_locations",
        "list_files",
        "read_file",
        "list_apps",
        "list_cameras",
        "list_camera_photo_resolutions",
        "list_camera_video_resolutions",
        "notification_list",
        "get_location",
        "get_shared_content",
        "shell_list",
        "shell_output",
        "list_contact_accounts",
        "search_contacts",
        "get_contact",
        "list_contact_groups",
        "list_phone_accounts",
        "get_sim_phone_numbers",
        "get_call_state",
        "search_call_log",
        "list_calendars",
        "search_calendar_events",
        "get_calendar_event",
    )

internal val ELEVATED_SHELL_TOOL_NAMES: Set<String> = setOf("shell_exec", "shell_start", "shell_kill")

internal fun riskOf(toolName: String): ActionRisk =
    when (toolName) {
        in READ_TOOL_NAMES -> ActionRisk.READ
        in ELEVATED_SHELL_TOOL_NAMES -> ActionRisk.ELEVATED_SHELL
        else -> ActionRisk.WRITE_DEVICE_OR_UI
    }

/** Package a tool call names explicitly. Foreground is resolved inside [SafetyGateManager]. */
internal fun targetPackageOf(
    toolName: String,
    arguments: JsonObject?,
): String? {
    if (arguments == null) return null
    return when (toolName) {
        "open_app", "close_app" -> jsonString(arguments, "package_id")
        "open_uri" -> jsonString(arguments, "package_name")
        "send_intent" ->
            jsonString(arguments, "package")
                ?: jsonString(arguments, "component")?.substringBefore('/')?.takeIf { it.isNotBlank() }
        else -> null
    }
}

internal fun deniedToolResult(
    toolName: String,
    reason: String,
): CallToolResult =
    CallToolResult(
        content = listOf(TextContent(text = "Safety gate denied ($toolName): $reason")),
        isError = true,
    )

/**
 * Asks [SafetyGateManager] before an MCP tool runs.
 *
 * [PASS_THROUGH] does not read the request. Registrars built by existing tests keep that default so a call behaves
 * as it did before the gate existed.
 */
class McpToolSafetyGate internal constructor(
    private val enabled: Boolean,
    private val decide: suspend (toolName: String, request: CallToolRequest) -> GateDecision,
) {
    suspend fun check(
        toolName: String,
        request: CallToolRequest,
        proceed: suspend () -> CallToolResult,
    ): CallToolResult {
        if (!enabled) return proceed()
        return when (val decision = decide(toolName, request)) {
            GateDecision.Allowed -> proceed()
            is GateDecision.Denied -> deniedToolResult(toolName, decision.reason)
        }
    }

    companion object {
        val PASS_THROUGH: McpToolSafetyGate =
            McpToolSafetyGate(enabled = false) { _, _ -> GateDecision.Allowed }

        fun enforcing(
            gate: SafetyGateManager,
            timeoutMs: Long = MCP_APPROVAL_TIMEOUT_MS,
        ): McpToolSafetyGate =
            McpToolSafetyGate(enabled = true) { toolName, request ->
                gate.evaluate(
                    title = toolName,
                    summary = "MCP tool $toolName",
                    source = SOURCE_PC_MCP,
                    risk = riskOf(toolName),
                    timeoutMs = timeoutMs,
                    targetPackageOverride = targetPackageOf(toolName, request.arguments),
                )
            }
    }
}

private fun jsonString(
    arguments: JsonObject,
    key: String,
): String? {
    val element = arguments[key] as? JsonPrimitive ?: return null
    if (!element.isString) return null
    return element.contentOrNull?.takeIf { it.isNotBlank() }
}
