package com.danielealbano.androidremotecontrolmcp.core.routing

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.io.IOException

@DisplayName("DualLaneDispatcher")
class DualLaneDispatcherTest {
    private val bundle =
        PushBundle(
            actionId = "push_screen_to_pc",
            foregroundApp = "com.example.app",
            screenTreeText = "tree-line",
            screenshotBase64Jpeg = "QUJD",
            clipboardText = "clip-text",
            userPrompt = "summarize",
        )

    @Test
    fun `sanitizeSchemaForXai strips pattern and format at every level and keeps other keys`() {
        val raw =
            buildJsonObject {
                put("type", "object")
                put("pattern", "^x")
                put("format", "email")
                put("description", "keep")
                put(
                    "properties",
                    buildJsonObject {
                        put(
                            "a",
                            buildJsonObject {
                                put("type", "string")
                                put("pattern", "nested")
                                put("minLength", 1)
                            },
                        )
                    },
                )
                put(
                    "items",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("format", "date")
                                put("type", "string")
                            },
                        )
                    },
                )
            }

        val clean = dispatcher(MockEngine { respond("unused") }).sanitizeSchemaForXai(raw).jsonObject

        assertFalse(clean.containsKey("pattern"))
        assertFalse(clean.containsKey("format"))
        assertEquals("keep", clean.getValue("description").jsonPrimitive.content)
        assertEquals("object", clean.getValue("type").jsonPrimitive.content)
        val property =
            clean
                .getValue("properties")
                .jsonObject
                .getValue("a")
                .jsonObject
        assertFalse(property.containsKey("pattern"))
        assertEquals("string", property.getValue("type").jsonPrimitive.content)
        assertEquals(
            1,
            property
                .getValue("minLength")
                .jsonPrimitive.content
                .toInt(),
        )
        val item = clean.getValue("items").jsonArray[0].jsonObject
        assertFalse(item.containsKey("format"))
        assertEquals("string", item.getValue("type").jsonPrimitive.content)
        assertTrue(raw.toString().contains("pattern"))
    }

    @Test
    fun `a reachable PC receives the bundle and cloud is not called`() =
        runBlocking {
            val engine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/health" -> respond("ok", HttpStatusCode.OK)
                        "/ingest" -> respond("""{"ok":true}""", HttpStatusCode.OK)
                        else -> respond("no", HttpStatusCode.NotFound)
                    }
                }
            val result = dispatcher(engine).pushBundle(bundle, config(), forceLane = null)

            assertTrue(result is DispatchResult.DeliveredToPc)
            assertEquals(200, (result as DispatchResult.DeliveredToPc).httpStatus)
            val paths = engine.requestHistory.map { it.url.encodedPath }
            assertEquals(listOf("/health", "/ingest"), paths)
            assertTrue(engine.requestHistory.all { it.headers[HttpHeaders.Authorization] == "Bearer test-pc-token" })
            assertTrue(
                engine.requestHistory
                    .last()
                    .bodyText()
                    .contains("\"actionId\":\"push_screen_to_pc\""),
            )
            assertTrue(
                engine.requestHistory
                    .last()
                    .bodyText()
                    .contains("QUJD"),
            )
        }

    @Test
    fun `a PC probe timeout falls back to cloud`() =
        runBlocking {
            val engine =
                MockEngine { request ->
                    if (request.url.encodedPath == "/health") {
                        delay(1_000)
                        respond("late", HttpStatusCode.OK)
                    } else {
                        respond("""{"id":"cloud"}""", HttpStatusCode.OK)
                    }
                }
            val result = dispatcher(engine).pushBundle(bundle, config(), null)

            assertTrue(result is DispatchResult.CloudResponse)
            assertEquals(
                "cloud.test",
                engine.requestHistory
                    .last()
                    .url.host,
            )
            assertTrue(engine.requestHistory.none { it.url.encodedPath == "/ingest" })
        }

    @Test
    fun `an unreachable PC falls back to cloud`() =
        runBlocking {
            val engine =
                MockEngine { request ->
                    if (request.url.encodedPath == "/health") {
                        throw IOException("connection refused")
                    }
                    respond("""{"id":"cloud"}""", HttpStatusCode.OK)
                }
            val result = dispatcher(engine).pushBundle(bundle, config(), null)

            assertTrue(result is DispatchResult.CloudResponse)
            assertEquals(listOf("cloud.test"), engine.requestHistory.map { it.url.host }.filter { it == "cloud.test" })
        }

    @Test
    fun `target pc does not fall back when the probe times out`() =
        runBlocking {
            val engine =
                MockEngine { request ->
                    if (request.url.encodedPath == "/health") {
                        delay(1_000)
                        respond("late", HttpStatusCode.OK)
                    } else {
                        respond("cloud", HttpStatusCode.OK)
                    }
                }
            val result = dispatcher(engine).pushBundle(bundle, config(), "pc")

            assertTrue(result is DispatchResult.Error)
            val error = result as DispatchResult.Error
            assertEquals("pc", error.route)
            assertTrue(error.message.contains("unreachable"))
            assertTrue(engine.requestHistory.none { it.url.host == "cloud.test" })
        }

    @Test
    fun `target pc does not fall back when the probe throws`() =
        runBlocking {
            val engine =
                MockEngine { request ->
                    if (request.url.encodedPath == "/health") throw IOException("down")
                    respond("cloud", HttpStatusCode.OK)
                }
            val result = dispatcher(engine).pushBundle(bundle, config(), "pc")

            assertTrue(result is DispatchResult.Error)
            assertEquals("pc", (result as DispatchResult.Error).route)
            assertTrue(engine.requestHistory.none { it.url.host == "cloud.test" })
        }

    @Test
    fun `a pathless pc url probes that host health and a blank pc target does not call cloud`() =
        runBlocking {
            assertEquals("http://127.0.0.1:8787/health", pcHealthUrl("http://127.0.0.1:8787"))
            assertEquals("http://127.0.0.1:8787/health", pcHealthUrl("http://127.0.0.1:8787/ingest"))
            assertEquals("http://127.0.0.1:8787/v1/health", pcHealthUrl("http://127.0.0.1:8787/v1/ingest"))
            val engine =
                MockEngine { request ->
                    if (request.url.encodedPath == "/health") {
                        respond("ok", HttpStatusCode.OK)
                    } else {
                        respond("""{"ok":true}""", HttpStatusCode.OK)
                    }
                }
            val result =
                dispatcher(engine).pushBundle(
                    bundle,
                    config().copy(pcEndpointUrl = "http://127.0.0.1:8787"),
                    null,
                )
            assertTrue(result is DispatchResult.DeliveredToPc)
            assertEquals("/health", engine.requestHistory.first().url.encodedPath)
            assertEquals(8787, engine.requestHistory.first().url.port)
            assertEquals(2, engine.requestHistory.size)

            val cloud = MockEngine { respond("cloud", HttpStatusCode.OK) }
            val blocked =
                dispatcher(cloud).pushBundle(
                    bundle,
                    config().copy(pcEndpointUrl = " "),
                    "pc",
                )
            assertTrue(blocked is DispatchResult.Error)
            assertEquals("pc", (blocked as DispatchResult.Error).route)
            assertTrue(blocked.message.contains("blank"))
            assertTrue(cloud.requestHistory.isEmpty())
        }

    @Test
    fun `target cloud skips the PC probe`() =
        runBlocking {
            val engine = MockEngine { respond("""{"id":"cloud"}""", HttpStatusCode.OK) }
            val result = dispatcher(engine).pushBundle(bundle, config(), "cloud")

            assertTrue(result is DispatchResult.CloudResponse)
            assertEquals(listOf("cloud.test"), engine.requestHistory.map { it.url.host })
        }

    @Test
    fun `a reachable PC that returns an error does not fall back to cloud`() =
        runBlocking {
            val engine =
                MockEngine { request ->
                    if (request.url.encodedPath == "/health") {
                        respond("ok", HttpStatusCode.OK)
                    } else {
                        respond("busy", HttpStatusCode.ServiceUnavailable)
                    }
                }
            val result = dispatcher(engine).pushBundle(bundle, config(), null)

            assertTrue(result is DispatchResult.Error)
            val error = result as DispatchResult.Error
            assertEquals("pc", error.route)
            assertEquals(503, error.httpStatus)
            assertTrue(engine.requestHistory.none { it.url.host == "cloud.test" })
        }

    @Test
    fun `cloud chat strips pattern from tools and sends the jpeg data url`() =
        runBlocking {
            val engine = MockEngine { respond("""{"id":"cloud"}""", HttpStatusCode.OK) }
            val tools =
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("name", "set_app_setting")
                            put("pattern", "nope")
                            put(
                                "parameters",
                                buildJsonObject {
                                    put("type", "object")
                                    put("format", "email")
                                    put("description", "keep")
                                },
                            )
                        },
                    )
                }
            val result =
                dispatcher(engine).callCloudChat(
                    bundle,
                    config().copy(cloudApiKey = "test-cloud-key"),
                    tools,
                )

            assertTrue(result is DispatchResult.CloudResponse)
            val posted = engine.requestHistory.single().bodyText()
            assertFalse(posted.contains("\"pattern\""))
            assertFalse(posted.contains("\"format\""))
            assertTrue(posted.contains("set_app_setting"))
            assertTrue(posted.contains("keep"))
            assertTrue(posted.contains("data:image/jpeg;base64,QUJD"))
            assertTrue(posted.contains("grok-test"))
            assertEquals(
                "Bearer test-cloud-key",
                engine.requestHistory.single().headers[HttpHeaders.Authorization],
            )
        }

    private fun config(): RoutingConfig =
        RoutingConfig(
            pcEndpointUrl = "http://127.0.0.1:8787/ingest",
            pcBearerToken = "test-pc-token",
            cloudApiBaseUrl = "https://cloud.test/v1/chat/completions",
            cloudApiKey = "test-cloud-key",
            cloudModel = "grok-test",
        )

    private fun dispatcher(engine: MockEngine): DualLaneDispatcher {
        val client =
            HttpClient(engine) {
                expectSuccess = false
                install(HttpTimeout)
            }
        return DualLaneDispatcher(client)
    }
}

private fun HttpRequestData.bodyText(): String =
    when (val content = body) {
        is TextContent -> content.text
        is ByteArrayContent -> content.bytes().decodeToString()
        else -> content.toString()
    }
