package com.danielealbano.androidremotecontrolmcp.core.assistant

import android.provider.Settings
import com.danielealbano.androidremotecontrolmcp.core.routing.DispatchResult
import com.danielealbano.androidremotecontrolmcp.core.routing.DualLaneDispatcher
import com.danielealbano.androidremotecontrolmcp.core.safety.InMemorySafetySettings
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyGateManager
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyMode
import com.danielealbano.androidremotecontrolmcp.core.triggers.TriggerEffects
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Control assistant")
class ControlAssistantTest {
    @Test
    fun `tool calls run and their output is sent back for the final reply`() =
        runTest {
            val store = MemorySettings()
            val writer = MemoryWriter()
            val tools = phoneTools(store, writer)
            val seen = mutableListOf<JsonArray>()
            val sanitizer = DualLaneDispatcher(HttpClient(MockEngine { respond("") }))
            val replies =
                ArrayDeque(
                    listOf(
                        toolCallsResponse(
                            listOf(
                                Triple(
                                    "call-mode",
                                    "set_app_setting",
                                    """{"key":"safety_mode","value":"READ_ONLY"}""",
                                ),
                                Triple(
                                    "call-bright",
                                    "set_android_setting",
                                    """{"table":"system","key":"${Settings.System.SCREEN_BRIGHTNESS}","value":"25"}""",
                                ),
                            ),
                        ),
                        textResponse("Read-only, brightness 25."),
                    ),
                )
            val assistant =
                ControlAssistant(
                    tools = tools,
                    complete = { messages, schemas ->
                        seen += schemas
                        seenMessages += messages
                        DispatchResult.CloudResponse(replies.removeFirst())
                    },
                    sanitize = sanitizer::sanitizeSchemaForXai,
                    cloudKeyPresent = { true },
                )
            assertTrue(phoneControlToolSchemas().toString().contains("\"pattern\""))
            val reply = assistant.ask("Switch to read-only and lower brightness")
            assertEquals(AssistantReply.Message("Read-only, brightness 25."), reply)
            assertEquals(SafetyMode.READ_ONLY, store.mode)
            assertEquals(Settings.System.SCREEN_BRIGHTNESS, writer.keys.single())
            assertEquals("25", writer.values.single())
            assertTrue(seen.all { !it.toString().contains("\"pattern\"") })
            assertTrue(seenMessages.last().toString().contains("\"role\":\"tool\""))
            assertTrue(seenMessages.last().toString().contains("safety_mode"))
        }

    @Test
    fun `the loop stops after the iteration cap`() =
        runTest {
            var calls = 0
            val assistant =
                ControlAssistant(
                    tools = phoneTools(MemorySettings(), MemoryWriter()),
                    complete = { _, _ ->
                        calls += 1
                        DispatchResult.CloudResponse(
                            toolCallsResponse(
                                listOf(Triple("call-1", "set_app_setting", """{"key":"essential_key_enabled","value":"true"}""")),
                            ),
                        )
                    },
                    sanitize = { it },
                    cloudKeyPresent = { true },
                    maxIterations = 2,
                )
            val reply = assistant.ask("keep going")
            assertTrue(reply is AssistantReply.Failed)
            assertTrue((reply as AssistantReply.Failed).message.contains("2"))
            assertEquals(2, calls)
        }

    @Test
    fun `a missing cloud key does not call the model`() =
        runTest {
            var calls = 0
            val assistant =
                ControlAssistant(
                    tools = phoneTools(MemorySettings(), MemoryWriter()),
                    complete = { _, _ ->
                        calls += 1
                        DispatchResult.Error("should not run")
                    },
                    sanitize = { it },
                    cloudKeyPresent = { false },
                )
            assertEquals(AssistantReply.MissingCloudKey, assistant.ask("hello"))
            assertEquals(0, calls)
        }

    private val seenMessages = mutableListOf<JsonArray>()

    private fun phoneTools(
        store: MemorySettings,
        writer: MemoryWriter,
    ): PhoneControlTools =
        PhoneControlTools(
            store,
            SafetyGateManager(InMemorySafetySettings(SafetyMode.FULL_AUTO)),
            writer,
            ActivityLog(),
            object : TriggerEffects {
                override fun report(
                    message: String,
                    warn: Boolean,
                    toastMessage: String?,
                ) = Unit

                override fun refreshSafetyTile() = Unit
            },
        )
}

private class MemorySettings : AppSettingsStore {
    var mode: SafetyMode? = null
    var essential: Boolean? = null

    override suspend fun currentSafetyMode(): SafetyMode = mode ?: SafetyMode.READ_ONLY

    override suspend fun setSafetyMode(mode: SafetyMode) {
        this.mode = mode
    }

    override suspend fun setPcEndpoint(url: String) = Unit

    override suspend fun setCloudApiUrl(url: String) = Unit

    override suspend fun setCloudApiKey(key: String) = Unit

    override suspend fun setPcBearerToken(token: String) = Unit

    override suspend fun setEssentialKeyEnabled(enabled: Boolean) {
        essential = enabled
    }

    override suspend fun mapTrigger(
        slot: String,
        actionId: String,
    ) = Unit
}

private class MemoryWriter : AndroidSettingWriter {
    val keys = mutableListOf<String>()
    val values = mutableListOf<String>()

    override fun put(
        table: String,
        key: String,
        value: String,
    ): Boolean {
        keys += key
        values += value
        return true
    }
}

private fun textResponse(text: String): String =
    buildJsonObject {
        put(
            "choices",
            buildJsonArray {
                add(
                    buildJsonObject {
                        put(
                            "message",
                            buildJsonObject {
                                put("role", "assistant")
                                put("content", text)
                            },
                        )
                    },
                )
            },
        )
    }.toString()

private fun toolCallsResponse(calls: List<Triple<String, String, String>>): String =
    buildJsonObject {
        put(
            "choices",
            buildJsonArray {
                add(
                    buildJsonObject {
                        put(
                            "message",
                            buildJsonObject {
                                put("role", "assistant")
                                put("content", JsonNull)
                                put(
                                    "tool_calls",
                                    buildJsonArray {
                                        calls.forEach { (id, name, arguments) ->
                                            add(
                                                buildJsonObject {
                                                    put("id", id)
                                                    put("type", "function")
                                                    put(
                                                        "function",
                                                        buildJsonObject {
                                                            put("name", name)
                                                            put("arguments", arguments)
                                                        },
                                                    )
                                                },
                                            )
                                        }
                                    },
                                )
                            },
                        )
                    },
                )
            },
        )
    }.toString()
