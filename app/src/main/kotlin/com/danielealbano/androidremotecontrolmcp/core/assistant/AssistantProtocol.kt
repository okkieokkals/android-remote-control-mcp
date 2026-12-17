package com.danielealbano.androidremotecontrolmcp.core.assistant

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** How many model rounds the assistant may take, including rounds that only return tool calls. */
const val MAX_ASSISTANT_ITERATIONS: Int = 4

const val ASSISTANT_SYSTEM_PROMPT: String =
    "You are a concise Android phone control assistant. Use provided tools for settings changes."

sealed interface AssistantReply {
    data class Message(
        val text: String,
    ) : AssistantReply

    data object MissingCloudKey : AssistantReply

    data class Failed(
        val message: String,
    ) : AssistantReply
}

internal data class ModelToolCall(
    val id: String,
    val name: String,
    val arguments: JsonObject,
)

internal data class ModelTurn(
    val content: String,
    val toolCalls: List<ModelToolCall>,
    val rawMessage: JsonObject,
)

private val replyJson = Json { ignoreUnknownKeys = true }

/** OpenAI / xAI tool list. Includes a pattern key so [sanitizeSchemaForXai] has something to strip. */
fun phoneControlToolSchemas(): JsonArray =
    buildJsonArray {
        add(
            functionTool(
                name = "set_app_setting",
                description = "Change a Switchboard app setting.",
                properties =
                    buildJsonObject {
                        put(
                            "key",
                            stringProperty(
                                "safety_mode, pc_endpoint, pc_endpoint_url, cloud_api_url, " +
                                    "pc_bearer_token, cloud_api_key, essential_key_enabled, or trigger_map:<slot>.",
                            ),
                        )
                        put("value", stringProperty("New value."))
                    },
                required = listOf("key", "value"),
            ),
        )
        add(
            functionTool(
                name = "set_android_setting",
                description = "Change an allowlisted Android system or secure setting.",
                properties =
                    buildJsonObject {
                        put("table", stringProperty("system or secure."))
                        put("key", stringProperty("Allowlisted setting name."))
                        put("value", stringProperty("New value."))
                    },
                required = listOf("key", "value"),
            ),
        )
    }

private fun functionTool(
    name: String,
    description: String,
    properties: JsonObject,
    required: List<String>,
): JsonObject =
    buildJsonObject {
        put("type", "function")
        put(
            "function",
            buildJsonObject {
                put("name", name)
                put("description", description)
                put(
                    "parameters",
                    buildJsonObject {
                        put("type", "object")
                        put("properties", properties)
                        put("required", JsonArray(required.map { JsonPrimitive(it) }))
                        put("additionalProperties", false)
                    },
                )
            },
        )
    }

/** `pattern` is intentional so the xAI sanitizer removes it before the request is sent. */
private fun stringProperty(description: String): JsonObject =
    buildJsonObject {
        put("type", "string")
        put("description", description)
        put("pattern", ".*")
    }

internal fun parseModelTurn(rawJson: String): ModelTurn? {
    val root =
        runCatching { replyJson.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
    val message =
        root["choices"]
            ?.let { it as? JsonArray }
            ?.firstOrNull()
            ?.let { it as? JsonObject }
            ?.get("message")
            ?.let { it as? JsonObject }
            ?: return null
    val calls =
        (message["tool_calls"] as? JsonArray).orEmpty().mapIndexedNotNull { index, element ->
            val call = element as? JsonObject ?: return@mapIndexedNotNull null
            val function = call["function"] as? JsonObject ?: return@mapIndexedNotNull null
            val name = function["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            ModelToolCall(
                id = call["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "call_$index",
                name = name,
                arguments = parseArguments(function["arguments"]),
            )
        }
    return ModelTurn(content = textContent(message["content"]), toolCalls = calls, rawMessage = message)
}

internal fun toolResultMessage(
    id: String,
    output: String,
): JsonObject =
    buildJsonObject {
        put("role", "tool")
        put("tool_call_id", id)
        put("content", output)
    }

private fun textContent(content: JsonElement?): String =
    when (content) {
        null, is JsonNull -> ""
        is JsonPrimitive -> content.contentOrNull.orEmpty()
        is JsonArray -> content.joinToString("\n") { textContent(it) }
        else -> content.toString()
    }

private fun parseArguments(element: JsonElement?): JsonObject =
    when (element) {
        is JsonObject -> {
            element
        }

        is JsonPrimitive -> {
            val parsed = runCatching { replyJson.parseToJsonElement(element.content) }.getOrNull()
            parsed as? JsonObject ?: JsonObject(emptyMap())
        }

        else -> {
            JsonObject(emptyMap())
        }
    }
