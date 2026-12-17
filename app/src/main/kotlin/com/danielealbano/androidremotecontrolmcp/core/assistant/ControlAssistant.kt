package com.danielealbano.androidremotecontrolmcp.core.assistant

import com.danielealbano.androidremotecontrolmcp.core.routing.DispatchResult
import com.danielealbano.androidremotecontrolmcp.core.routing.redactPushLog
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Tool-calling loop against an OpenAI-compatible chat endpoint.
 * [complete] receives schemas that have already been passed through [sanitize].
 */
class ControlAssistant(
    private val tools: PhoneControlTools,
    private val complete: suspend (messages: JsonArray, tools: JsonArray) -> DispatchResult,
    private val sanitize: (JsonElement) -> JsonElement,
    private val cloudKeyPresent: () -> Boolean,
    private val maxIterations: Int = MAX_ASSISTANT_ITERATIONS,
    private val toolSchemas: JsonArray = phoneControlToolSchemas(),
) {
    suspend fun ask(userText: String): AssistantReply {
        if (!cloudKeyPresent()) return AssistantReply.MissingCloudKey
        val sanitized =
            sanitize(toolSchemas) as? JsonArray
                ?: return AssistantReply.Failed("Tool schema was not an array.")
        val history = mutableListOf<JsonElement>()
        history +=
            buildJsonObject {
                put("role", "system")
                put("content", ASSISTANT_SYSTEM_PROMPT)
            }
        history +=
            buildJsonObject {
                put("role", "user")
                put("content", userText)
            }
        repeat(maxIterations) {
            when (val result = complete(JsonArray(history.toList()), sanitized)) {
                is DispatchResult.CloudResponse -> {
                    val turn =
                        parseModelTurn(result.rawJson)
                            ?: return AssistantReply.Failed("The cloud reply was not a chat completion.")
                    if (turn.toolCalls.isEmpty()) {
                        val text = turn.content.ifBlank { "No reply." }
                        return AssistantReply.Message(text)
                    }
                    history += turn.rawMessage
                    turn.toolCalls.forEach { call ->
                        val output = tools.executeTool(call.name, call.arguments)
                        history += toolResultMessage(call.id, output)
                    }
                }

                is DispatchResult.Error -> {
                    return AssistantReply.Failed(redactPushLog(result.message))
                }

                is DispatchResult.DeliveredToPc -> {
                    return AssistantReply.Failed("Unexpected PC response.")
                }
            }
        }
        return AssistantReply.Failed("Stopped after $maxIterations tool rounds without a final reply.")
    }
}
