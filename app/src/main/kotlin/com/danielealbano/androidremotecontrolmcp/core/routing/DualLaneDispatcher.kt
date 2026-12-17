package com.danielealbano.androidremotecontrolmcp.core.routing

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * PC-first probe, direct Grok/xAI fallback, and the xAI JSON schema sanitizer.
 *
 * Canonical shape from SPEC-FULL.md section 3.C. Package and result fields used for logging
 * (`httpStatus`, `route`) are the only additions. A probe that does not answer within 350 ms,
 * or answers outside HTTP 200–499, is unreachable. `forceLane = "pc"` then returns an error
 * and does not call the cloud. An HTTP error from a reachable PC does not fall back either.
 */
@Serializable
data class PushBundle(
    val actionId: String,
    val foregroundApp: String?,
    val screenTreeText: String?,
    val screenshotBase64Jpeg: String?,
    val clipboardText: String?,
    val userPrompt: String?,
)

data class RoutingConfig(
    val pcEndpointUrl: String,
    val pcBearerToken: String,
    val cloudApiBaseUrl: String = "https://api.x.ai/v1/chat/completions",
    val cloudApiKey: String,
    val cloudModel: String = "grok-4-fast-non-reasoning",
)

sealed interface DispatchResult {
    data class DeliveredToPc(
        val body: String,
        val httpStatus: Int = 200,
    ) : DispatchResult

    data class CloudResponse(
        val rawJson: String,
        val httpStatus: Int = 200,
    ) : DispatchResult

    data class Error(
        val message: String,
        val httpStatus: Int? = null,
        val route: String? = null,
    ) : DispatchResult
}

/** How long the PC `/health` probe may take before the lane is treated as down. */
const val PC_PROBE_TIMEOUT_MS: Long = 350L

/** Cloud error bodies kept on the result. Logs truncate further. */
private const val CLOUD_ERROR_BODY_CHARS: Int = 400

class DualLaneDispatcher(
    private val http: HttpClient,
    private val json: Json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        },
) {
    /** Recursively strips "pattern" and "format" keys so xAI/Grok tool calling never throws HTTP 400. */
    fun sanitizeSchemaForXai(element: JsonElement): JsonElement =
        when (element) {
            is JsonObject -> {
                JsonObject(
                    element
                        .filterKeys { it != "pattern" && it != "format" }
                        .mapValues { (_, value) -> sanitizeSchemaForXai(value) },
                )
            }

            is JsonArray -> {
                JsonArray(element.map { sanitizeSchemaForXai(it) })
            }

            else -> {
                element
            }
        }

    suspend fun pushBundle(
        bundle: PushBundle,
        config: RoutingConfig,
        forceLane: String? = null,
    ): DispatchResult {
        if (forceLane != "cloud" && config.pcEndpointUrl.isNotBlank()) {
            val pcReachable = isPcReachable(config.pcEndpointUrl, config.pcBearerToken)
            if (pcReachable) {
                return runCatching {
                    val response =
                        http.post(config.pcEndpointUrl) {
                            header(HttpHeaders.Authorization, "Bearer ${config.pcBearerToken}")
                            contentType(ContentType.Application.Json)
                            setBody(json.encodeToString(PushBundle.serializer(), bundle))
                        }
                    pcResult(response)
                }.getOrElse { DispatchResult.Error("PC push failed: ${it.message}", route = "pc") }
            } else if (forceLane == "pc") {
                return DispatchResult.Error("PC endpoint unreachable (probe timed out).", route = "pc")
            }
        }

        if (config.cloudApiKey.isBlank()) {
            return DispatchResult.Error("PC unreachable and no cloud API key configured.", route = "none")
        }

        return callCloudChat(bundle, config, tools = null)
    }

    /** Sends an on-phone Assistant prompt with sanitized local control tools. */
    suspend fun callCloudChat(
        bundle: PushBundle,
        config: RoutingConfig,
        tools: JsonArray?,
    ): DispatchResult =
        runCatching {
            val userContent =
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("type", "text")
                            put(
                                "text",
                                buildString {
                                    appendLine("Action: ${bundle.actionId}")
                                    bundle.foregroundApp?.let { appendLine("Active App: $it") }
                                    bundle.userPrompt?.let { appendLine("User Request: $it") }
                                    bundle.clipboardText?.let { appendLine("Clipboard: $it") }
                                    bundle.screenTreeText?.let { appendLine("Screen Context:\n$it") }
                                },
                            )
                        },
                    )
                    bundle.screenshotBase64Jpeg?.let { b64 ->
                        add(
                            buildJsonObject {
                                put("type", "image_url")
                                put(
                                    "image_url",
                                    buildJsonObject {
                                        put("url", "data:image/jpeg;base64,$b64")
                                    },
                                )
                            },
                        )
                    }
                }

            val payload =
                buildJsonObject {
                    put("model", config.cloudModel)
                    put(
                        "messages",
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("role", "system")
                                    put(
                                        "content",
                                        "You are a concise Android phone control assistant. " +
                                            "Use provided tools for settings changes.",
                                    )
                                },
                            )
                            add(
                                buildJsonObject {
                                    put("role", "user")
                                    put("content", userContent)
                                },
                            )
                        },
                    )
                    if (tools != null) {
                        put("tools", sanitizeSchemaForXai(tools))
                        put("tool_choice", "auto")
                    }
                }

            val response =
                http.post(config.cloudApiBaseUrl) {
                    header(HttpHeaders.Authorization, "Bearer ${config.cloudApiKey}")
                    contentType(ContentType.Application.Json)
                    setBody(payload.toString())
                }
            val body = response.bodyAsText()
            if (response.status.isSuccess()) {
                DispatchResult.CloudResponse(body, response.status.value)
            } else {
                DispatchResult.Error(
                    "Cloud API HTTP ${response.status.value}: ${body.take(CLOUD_ERROR_BODY_CHARS)}",
                    httpStatus = response.status.value,
                    route = "cloud",
                )
            }
        }.getOrElse { DispatchResult.Error("Cloud call failed: ${it.message}", route = "cloud") }

    /**
     * Multi-turn chat completion for the on-phone assistant.
     * Tool schemas are sanitized again here so a caller cannot skip the xAI strip.
     */
    suspend fun completeChat(
        messages: JsonArray,
        tools: JsonElement?,
        config: RoutingConfig,
    ): DispatchResult =
        runCatching {
            val payload =
                buildJsonObject {
                    put("model", config.cloudModel)
                    put("messages", messages)
                    if (tools != null) {
                        put("tools", sanitizeSchemaForXai(tools))
                        put("tool_choice", "auto")
                    }
                }
            val response =
                http.post(config.cloudApiBaseUrl) {
                    header(HttpHeaders.Authorization, "Bearer ${config.cloudApiKey}")
                    contentType(ContentType.Application.Json)
                    setBody(payload.toString())
                }
            val body = response.bodyAsText()
            if (response.status.isSuccess()) {
                DispatchResult.CloudResponse(body, response.status.value)
            } else {
                DispatchResult.Error(
                    "Cloud API HTTP ${response.status.value}: ${body.take(CLOUD_ERROR_BODY_CHARS)}",
                    httpStatus = response.status.value,
                    route = "cloud",
                )
            }
        }.getOrElse { DispatchResult.Error("Cloud call failed: ${it.message}", route = "cloud") }

    private suspend fun pcResult(response: HttpResponse): DispatchResult =
        if (response.status.isSuccess()) {
            DispatchResult.DeliveredToPc(response.bodyAsText(), response.status.value)
        } else {
            DispatchResult.Error(
                "PC endpoint returned HTTP ${response.status.value}",
                httpStatus = response.status.value,
                route = "pc",
            )
        }

    private suspend fun isPcReachable(
        endpointUrl: String,
        token: String,
    ): Boolean {
        val healthUrl = endpointUrl.substringBeforeLast("/") + "/health"
        return withTimeoutOrNull(PC_PROBE_TIMEOUT_MS) {
            runCatching {
                val res =
                    http.get(healthUrl) {
                        header(HttpHeaders.Authorization, "Bearer $token")
                        timeout {
                            connectTimeoutMillis = PC_PROBE_TIMEOUT_MS
                            requestTimeoutMillis = PC_PROBE_TIMEOUT_MS
                            socketTimeoutMillis = PC_PROBE_TIMEOUT_MS
                        }
                    }
                // Any valid HTTP answer means the host is awake. 5xx is not.
                res.status.value in 200..499
            }.getOrDefault(false)
        } ?: false
    }
}
