package com.danielealbano.androidremotecontrolmcp.core.assistant

import android.provider.Settings
import com.danielealbano.androidremotecontrolmcp.core.safety.InMemorySafetySettings
import com.danielealbano.androidremotecontrolmcp.core.safety.SOURCE_ASSISTANT
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyGateManager
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyMode
import com.danielealbano.androidremotecontrolmcp.core.triggers.TriggerEffects
import kotlinx.coroutines.async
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

@DisplayName("PhoneControlTools")
class PhoneControlToolsTest {
    @Test
    fun `read only allows ordinary app settings and denies endpoint and mode escalation`() =
        runTest {
            val store = MemoryAppSettings()
            val log = ActivityLog()
            val tiles = CountingTiles()
            val tools = tools(SafetyMode.READ_ONLY, store, log = log, tiles = tiles)
            val secret = "https://pc.example/ingest?token=sk-supersecret"
            val blocked =
                tools.executeTool(
                    "set_app_setting",
                    buildJsonObject {
                        put("key", "pc_endpoint")
                        put("value", secret)
                    },
                )
            assertTrue(blocked.contains("READ_ONLY"))
            assertEquals(null, store.endpoint)
            val badUrl =
                tools.executeTool(
                    "set_app_setting",
                    buildJsonObject {
                        put("key", "cloud_api_url")
                        put("value", "ftp://files.example")
                    },
                )
            assertTrue(badUrl.contains("http"))
            val mode =
                tools.executeTool(
                    "set_app_setting",
                    buildJsonObject {
                        put("key", "safety_mode")
                        put("value", "full_auto")
                    },
                )
            assertTrue(mode.contains("READ_ONLY"))
            assertEquals(null, store.mode)
            val same =
                tools.executeTool(
                    "set_app_setting",
                    buildJsonObject {
                        put("key", "safety_mode")
                        put("value", "READ_ONLY")
                    },
                )
            assertTrue(same.contains("\"ok\":true"))
            assertEquals(1, tiles.refreshes)
            tools.executeTool(
                "set_app_setting",
                buildJsonObject {
                    put("key", "essential_key_enabled")
                    put("value", "true")
                },
            )
            assertEquals(true, store.essential)
            tools.executeTool(
                "set_app_setting",
                buildJsonObject {
                    put("key", "trigger_map:shortcut_1")
                    put("value", "push_clipboard_to_pc")
                },
            )
            assertEquals("push_clipboard_to_pc", store.triggers["shortcut_1"])
            assertTrue(log.lines.value.none { it.message.contains("sk-supersecret") || it.message.contains(secret) })
            log.append(ActivityLog.KIND_PUSH, "Authorization Bearer sk-live-secret")
            assertTrue(log.lines.value.none { it.message.contains("sk-live-secret") })
        }

    @Test
    fun `read only denies device writes and does not touch android settings`() =
        runTest {
            val writer = RecordingWriter()
            val tools = tools(SafetyMode.READ_ONLY, writer = writer)
            val result = tools.executeTool("set_android_setting", brightness("25"))
            assertTrue(result.contains("READ_ONLY"))
            assertTrue(writer.calls.isEmpty())
        }

    @Test
    fun `ask first queues an assistant approval and writes only after allow`() =
        runTest {
            val writer = RecordingWriter()
            val gate = gate(SafetyMode.ASK_FIRST)
            val tools = tools(gate, MemoryAppSettings(), writer, ActivityLog())
            val waiting = async { tools.executeTool("set_android_setting", brightness("64")) }
            runCurrent()
            val pending = gate.pendingQueue.value.single()
            assertEquals(SOURCE_ASSISTANT, pending.source)
            assertEquals("Change Phone Setting", pending.title)
            gate.resolve(pending.id, allow = false)
            assertTrue(waiting.await().contains("Denied"))
            assertTrue(writer.calls.isEmpty())

            val allowed = async { tools.executeTool("set_android_setting", brightness("64")) }
            runCurrent()
            gate.resolve(
                gate.pendingQueue
                    .value
                    .single()
                    .id,
                allow = true,
            )
            assertTrue(allowed.await().contains("\"ok\":true"))
            assertEquals(listOf(Triple("system", Settings.System.SCREEN_BRIGHTNESS, "64")), writer.calls)
        }

    @Test
    fun `full auto writes an allowlisted setting without a card`() =
        runTest {
            val writer = RecordingWriter()
            val gate = gate(SafetyMode.FULL_AUTO)
            val tools = tools(gate, MemoryAppSettings(), writer, ActivityLog())
            val result = tools.executeTool("set_android_setting", brightness("10"))
            assertTrue(result.contains("\"ok\":true"))
            assertTrue(gate.pendingQueue.value.isEmpty())
            assertEquals(1, writer.calls.size)
        }

    @Test
    fun `a missing secure-settings grant is a clear error`() =
        runTest {
            val thrown = RecordingWriter(failure = SecurityException("Permission denied"))
            val denied = tools(SafetyMode.FULL_AUTO, writer = thrown).executeTool("set_android_setting", brightness("1"))
            assertTrue(denied.contains("WRITE_SETTINGS"))
            assertTrue(denied.contains("Permission denied"))
            val refused = RecordingWriter(result = false)
            val failed = tools(SafetyMode.FULL_AUTO, writer = refused).executeTool("set_android_setting", brightness("1"))
            assertTrue(failed.contains("WRITE_SETTINGS"))
            assertFalse(failed.contains("\"ok\":true"))
            val secure =
                tools(SafetyMode.FULL_AUTO, writer = refused).executeTool(
                    "set_android_setting",
                    buildJsonObject {
                        put("table", "secure")
                        put("key", "ui_night_mode")
                        put("value", "2")
                    },
                )
            assertTrue(secure.contains("WRITE_SECURE_SETTINGS"))
        }

    @Test
    fun `a setting off the allowlist is rejected before the gate`() =
        runTest {
            val gate = gate(SafetyMode.ASK_FIRST)
            val writer = RecordingWriter()
            val tools = tools(gate, MemoryAppSettings(), writer, ActivityLog())
            val result =
                tools.executeTool(
                    "set_android_setting",
                    buildJsonObject {
                        put("table", "secure")
                        put("key", "install_non_market_apps")
                        put("value", "1")
                    },
                )
            assertTrue(result.contains("allowlist"))
            assertTrue(gate.pendingQueue.value.isEmpty())
            assertTrue(writer.calls.isEmpty())
        }

    @Test
    fun `global keys are written through the global table after approval`() =
        runTest {
            val writer = RecordingWriter()
            val gate = gate(SafetyMode.ASK_FIRST)
            val tools = tools(gate, MemoryAppSettings(), writer, ActivityLog())
            val waiting =
                async {
                    tools.executeTool(
                        "set_android_setting",
                        buildJsonObject {
                            put("table", "secure")
                            put("key", "low_power")
                            put("value", "1")
                        },
                    )
                }
            runCurrent()
            gate.resolve(gate.pendingQueue.value.single().id, allow = true)
            assertTrue(waiting.await().contains("\"table\":\"global\""))
            assertEquals(listOf(Triple("global", "low_power", "1")), writer.calls)
        }

    private fun tools(
        mode: SafetyMode,
        store: MemoryAppSettings = MemoryAppSettings(),
        writer: RecordingWriter = RecordingWriter(),
        log: ActivityLog = ActivityLog(),
        tiles: TriggerEffects = CountingTiles(),
    ): PhoneControlTools = tools(gate(mode), store, writer, log, tiles)

    private fun tools(
        gate: SafetyGateManager,
        store: MemoryAppSettings,
        writer: RecordingWriter,
        log: ActivityLog,
        tiles: TriggerEffects = CountingTiles(),
    ): PhoneControlTools = PhoneControlTools(store, gate, writer, log, tiles)

    private fun gate(mode: SafetyMode): SafetyGateManager = SafetyGateManager(InMemorySafetySettings(mode))

    private fun brightness(value: String): JsonObject =
        buildJsonObject {
            put("table", "system")
            put("key", Settings.System.SCREEN_BRIGHTNESS)
            put("value", value)
        }
}

private class CountingTiles : TriggerEffects {
    var refreshes: Int = 0

    override fun report(
        message: String,
        warn: Boolean,
        toastMessage: String?,
    ) = Unit

    override fun refreshSafetyTile() {
        refreshes += 1
    }
}

private class MemoryAppSettings : AppSettingsStore {
    var mode: SafetyMode? = null
    var current: SafetyMode = SafetyMode.READ_ONLY
    var endpoint: String? = null
    var essential: Boolean? = null
    val triggers = mutableMapOf<String, String>()

    override suspend fun currentSafetyMode(): SafetyMode = current

    override suspend fun setSafetyMode(mode: SafetyMode) {
        this.mode = mode
        current = mode
    }

    override suspend fun setPcEndpoint(url: String) {
        endpoint = url
    }

    override suspend fun setCloudApiUrl(url: String) = Unit

    override suspend fun setCloudApiKey(key: String) = Unit

    override suspend fun setPcBearerToken(token: String) = Unit

    override suspend fun setEssentialKeyEnabled(enabled: Boolean) {
        essential = enabled
    }

    override suspend fun mapTrigger(
        slot: String,
        actionId: String,
    ) {
        triggers[slot] = actionId
    }
}

private class RecordingWriter(
    private val failure: Throwable? = null,
    private val result: Boolean = true,
) : AndroidSettingWriter {
    val calls = mutableListOf<Triple<String, String, String>>()

    override fun put(
        table: String,
        key: String,
        value: String,
    ): Boolean {
        calls += Triple(table, key, value)
        failure?.let { throw it }
        return result
    }
}
