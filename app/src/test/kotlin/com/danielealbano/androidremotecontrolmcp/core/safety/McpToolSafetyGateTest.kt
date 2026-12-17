package com.danielealbano.androidremotecontrolmcp.core.safety

import com.danielealbano.androidremotecontrolmcp.data.model.ServerLogEntry
import com.danielealbano.androidremotecontrolmcp.mcp.InFlightToolCalls
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ALL_TOOL_CATEGORIES
import com.danielealbano.androidremotecontrolmcp.mcp.tools.LoggedToolRegistrar
import com.danielealbano.androidremotecontrolmcp.testutil.RecordingServerLogRepository
import io.mockk.every
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.server.ClientConnection
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("McpToolSafetyGate")
class McpToolSafetyGateTest {
    private val readTools =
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
    private val shellTools = setOf("shell_exec", "shell_start", "shell_kill")

    @Test
    fun `every catalog tool is classified and an unknown name fails closed`() {
        val catalog = ALL_TOOL_CATEGORIES.flatMap { it.tools }.map { it.toolName }
        assertEquals(catalog.toSet().size, catalog.size)
        assertEquals(30, readTools.size)
        assertEquals(3, shellTools.size)
        assertEquals(emptySet<String>(), readTools - catalog.toSet())
        assertEquals(emptySet<String>(), shellTools - catalog.toSet())

        catalog.forEach { name ->
            val expected =
                when (name) {
                    in readTools -> ActionRisk.READ
                    in shellTools -> ActionRisk.ELEVATED_SHELL
                    else -> ActionRisk.WRITE_DEVICE_OR_UI
                }
            assertEquals(expected, riskOf(name), name)
        }
        assertEquals(ActionRisk.WRITE_DEVICE_OR_UI, riskOf("not_a_real_tool"))
        assertEquals(readTools, READ_TOOL_NAMES)
        assertEquals(shellTools, ELEVATED_SHELL_TOOL_NAMES)
    }

    @Test
    fun `target package comes only from the tools that name an app`() {
        assertEquals("a.b", targetPackageOf("open_app", json("package_id" to "a.b")))
        assertEquals("a.b", targetPackageOf("close_app", json("package_id" to "a.b")))
        assertEquals("a.b", targetPackageOf("open_uri", json("package_name" to "a.b")))
        assertEquals("a.b", targetPackageOf("send_intent", json("package" to "a.b")))
        assertEquals("a.b", targetPackageOf("send_intent", json("component" to "a.b/a.b.Ui")))
        assertEquals(null, targetPackageOf("tap", json("package_id" to "a.b")))
        assertEquals(null, targetPackageOf("open_app", null))
        assertEquals(null, targetPackageOf("send_intent", json("component" to "")))
        val command = "echo secret-token " + "x".repeat(80)
        val summary =
            approvalSummary(
                "shell_exec",
                json("command" to command, "workdir" to "/tmp", "envs" to "TOKEN=abc"),
            )
        assertTrue(summary.startsWith("shell_exec command="))
        assertTrue(summary.contains("workdir=/tmp"))
        assertFalse(summary.contains("TOKEN"))
        assertFalse(summary.contains("MCP tool"))
        assertFalse(summary.contains("x".repeat(70)))
        assertEquals(
            "open_app package=com.example.notes",
            approvalSummary("open_app", json("package_id" to "com.example.notes")),
        )
        assertEquals(
            "download_from_url path=notes.txt host=files.example",
            approvalSummary(
                "download_from_url",
                json("path" to "notes.txt", "url" to "https://user:pw@files.example/a?token=1"),
            ),
        )
        assertEquals("tap", approvalSummary("tap", json("x" to "1")))
        assertEquals(
            setOf("com.example.notes", "com.bunq.android"),
            targetPackagesOf(
                "send_intent",
                json("package" to "com.example.notes", "component" to "com.bunq.android/com.bunq.android.Ui"),
            ),
        )
    }

    @Test
    fun `send_intent is blocked when the component package is blocked and the package is not`() =
        runTest {
            val blocked =
                invoke(
                    enforcing(SafetyMode.FULL_AUTO),
                    "send_intent",
                    arguments =
                        json(
                            "package" to "com.example.notes",
                            "component" to "com.bunq.android/com.bunq.android.MainActivity",
                        ),
                ) { ok("sent") }
            assertTrue(blocked.isError == true)
            assertEquals(
                "Safety gate denied (send_intent): Blocked while sensitive app (com.bunq.android) is targeted.",
                blocked.text(),
            )
        }

    @Test
    fun `pass through runs the handler`() =
        runTest {
            val result = invoke(McpToolSafetyGate.PASS_THROUGH, "tap") { ok("ran") }
            assertEquals("ran", result.text())
            assertFalse(result.isError == true)
        }

    @Test
    fun `registrar denies a write in read only and logs it failed`() =
        runTest {
            val log = RecordingServerLogRepository()
            var ran = false
            val result =
                invoke(enforcing(SafetyMode.READ_ONLY), "tap", log = log) {
                    ran = true
                    ok("ran")
                }
            assertFalse(ran)
            assertTrue(result.isError == true)
            assertEquals("Safety gate denied (tap): Blocked by READ_ONLY safety mode.", result.text())
            assertEquals(listOf("failed"), log.ofType(ServerLogEntry.Type.TOOL_CALL).map { it.message })
        }

    @Test
    fun `registrar allows a read in read only`() =
        runTest {
            val result = invoke(enforcing(SafetyMode.READ_ONLY), "get_clipboard") { ok("clip") }
            assertEquals("clip", result.text())
            assertFalse(result.isError == true)
        }

    @Test
    fun `registrar ask first allow runs the handler and deny does not`() =
        runTest {
            val settings = InMemorySafetySettings(initialMode = SafetyMode.ASK_FIRST)
            val gate = SafetyGateManager(settings)
            val safety = McpToolSafetyGate.enforcing(gate)

            var ran = false
            val allow =
                async {
                    invoke(safety, "tap") {
                        ran = true
                        ok("tapped")
                    }
                }
            runCurrent()
            gate.resolve(gate.pendingQueue.value.single().id, allow = true)
            assertEquals("tapped", allow.await().text())
            assertTrue(ran)

            ran = false
            val deny = async { invoke(safety, "swipe") { ok("nope") } }
            runCurrent()
            gate.resolve(gate.pendingQueue.value.single().id, allow = false)
            val denied = deny.await()
            assertTrue(denied.isError == true)
            assertEquals("Safety gate denied (swipe): Denied or timed out by user.", denied.text())
            assertFalse(ran)
        }

    @Test
    fun `registrar denies a blocked target and an unknown tool`() =
        runTest {
            val gate = enforcing(SafetyMode.FULL_AUTO)
            val blocked =
                invoke(gate, "open_app", arguments = json("package_id" to "com.bunq.android")) { ok("opened") }
            assertTrue(blocked.isError == true)
            assertEquals(
                "Safety gate denied (open_app): Blocked while sensitive app (com.bunq.android) is targeted.",
                blocked.text(),
            )

            val unknown = invoke(enforcing(SafetyMode.READ_ONLY), "made_up_tool") { ok("no") }
            assertEquals(
                "Safety gate denied (made_up_tool): Blocked by READ_ONLY safety mode.",
                unknown.text(),
            )
        }

    @Test
    fun `registrar ask first times out after 30 seconds`() =
        runTest {
            val settings = InMemorySafetySettings(initialMode = SafetyMode.ASK_FIRST)
            val gate = SafetyGateManager(settings)
            val waiting = async { invoke(McpToolSafetyGate.enforcing(gate), "tap") { ok("no") } }
            runCurrent()
            assertEquals(1, gate.pendingQueue.value.size)
            advanceTimeBy(MCP_APPROVAL_TIMEOUT_MS)
            runCurrent()
            assertEquals("Safety gate denied (tap): Denied or timed out by user.", waiting.await().text())
            assertTrue(gate.pendingQueue.value.isEmpty())
        }

    private fun enforcing(mode: SafetyMode): McpToolSafetyGate =
        McpToolSafetyGate.enforcing(SafetyGateManager(InMemorySafetySettings(initialMode = mode)))

    private suspend fun invoke(
        safety: McpToolSafetyGate,
        toolName: String,
        arguments: JsonObject = JsonObject(emptyMap()),
        log: RecordingServerLogRepository = RecordingServerLogRepository(),
        handler: suspend (CallToolRequest) -> CallToolResult,
    ): CallToolResult {
        val server =
            Server(
                Implementation(name = "test", version = "1"),
                ServerOptions(capabilities = ServerCapabilities(tools = ServerCapabilities.Tools(listChanged = false))),
            )
        LoggedToolRegistrar(
            server,
            log,
            inFlightToolCalls = InFlightToolCalls(),
            safetyGate = safety,
        ).addTool(toolName, "android_$toolName", "d", ToolSchema(), handler)
        val connection = mockk<ClientConnection>(relaxed = true).also { every { it.sessionId } returns "session" }
        val request = CallToolRequest(CallToolRequestParams(name = "android_$toolName", arguments = arguments))
        return server.tools.getValue("android_$toolName").handler(connection, request)
    }

    private fun ok(text: String) = CallToolResult(content = listOf(TextContent(text = text)))

    private fun CallToolResult.text(): String = (content.single() as TextContent).text

    private fun json(vararg pairs: Pair<String, String>): JsonObject =
        buildJsonObject {
            pairs.forEach { (key, value) -> put(key, value) }
        }
}
