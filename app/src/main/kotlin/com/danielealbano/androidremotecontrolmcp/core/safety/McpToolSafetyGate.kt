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

/**
 * Packages a tool call names explicitly. Foreground is resolved inside [SafetyGateManager].
 *
 * [send_intent] contributes both `package` and the package half of `component` (`substringBefore('/')`).
 * A benign package next to a blocked component is still blocked: Android can resolve the component explicitly.
 */
internal fun targetPackagesOf(
    toolName: String,
    arguments: JsonObject?,
): Set<String> {
    if (arguments == null) return emptySet()
    return when (toolName) {
        "open_app", "close_app" -> setOfNotNull(jsonString(arguments, "package_id"))
        "open_uri" -> setOfNotNull(jsonString(arguments, "package_name"))
        "send_intent" ->
            setOfNotNull(
                jsonString(arguments, "package"),
                jsonString(arguments, "component")?.substringBefore('/')?.takeIf { it.isNotBlank() },
            )
        else -> emptySet()
    }
}

/** First explicit package, for callers that only display one target. */
internal fun targetPackageOf(
    toolName: String,
    arguments: JsonObject?,
): String? = targetPackagesOf(toolName, arguments).firstOrNull()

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
                    summary = approvalSummary(toolName, request.arguments),
                    source = SOURCE_PC_MCP,
                    risk = riskOf(toolName),
                    timeoutMs = timeoutMs,
                    targetPackages = targetPackagesOf(toolName, request.arguments),
                )
            }
    }
}

private const val SUMMARY_ARG_CHARS: Int = 80

/**
 * Non-secret context for an approval card: target package, host, file path, and a short shell command.
 * Secrets, file contents, and environment values are left out.
 */
internal fun approvalSummary(
    toolName: String,
    arguments: JsonObject?,
): String {
    if (arguments == null) return toolName
    val parts = mutableListOf<String>()
    targetPackageOf(toolName, arguments)?.let { parts += "package=$it" }
    jsonString(arguments, "command")?.let { parts += "command=${it.take(SUMMARY_ARG_CHARS)}" }
    jsonString(arguments, "path")?.let { parts += "path=${it.take(SUMMARY_ARG_CHARS)}" }
    jsonString(arguments, "workdir")?.let { parts += "workdir=${it.take(SUMMARY_ARG_CHARS)}" }
    hostOf(jsonString(arguments, "url") ?: jsonString(arguments, "uri"))?.let { parts += "host=$it" }
    if (parts.isEmpty()) return toolName
    return "$toolName ${parts.joinToString(" ")}"
}

private fun hostOf(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val host = runCatching { java.net.URI(raw.trim()).host }.getOrNull()
    return host?.takeIf { it.isNotBlank() }
}

private fun jsonString(
    arguments: JsonObject,
    key: String,
): String? {
    val element = arguments[key] as? JsonPrimitive
    val text = element?.takeIf { it.isString }?.contentOrNull
    return text?.takeIf { it.isNotBlank() }
}
