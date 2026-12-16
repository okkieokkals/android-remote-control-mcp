package com.danielealbano.androidremotecontrolmcp.mcp

import android.util.Log
import com.danielealbano.androidremotecontrolmcp.BuildConfig
import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.model.ServerLogEntry
import com.danielealbano.androidremotecontrolmcp.data.repository.ServerLogRepository
import com.danielealbano.androidremotecontrolmcp.data.repository.logAuthFailure
import com.danielealbano.androidremotecontrolmcp.mcp.oauth.OAuthAccessValidator
import com.danielealbano.androidremotecontrolmcp.mcp.oauth.OAuthRouteDeps
import com.danielealbano.androidremotecontrolmcp.mcp.oauth.OAuthServerDeps
import com.danielealbano.androidremotecontrolmcp.mcp.oauth.installOAuthRoutes
import com.danielealbano.androidremotecontrolmcp.services.sharing.EphemeralFileLinkService
import com.danielealbano.androidremotecontrolmcp.utils.NetworkUtils
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.engine.sslConnector
import io.ktor.server.netty.Netty
import io.ktor.server.netty.NettyApplicationEngine
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.security.KeyStore
import java.util.concurrent.atomic.AtomicBoolean

/** TLS material for the HTTPS listener; null when HTTPS is disabled or no certificate is loaded. */
class HttpsMaterial(
    val keyStore: KeyStore,
    val keyStorePassword: CharArray,
)

/**
 * Ktor-based MCP server (HTTP by default, optional HTTPS).
 *
 * Configures and runs an embedded Netty server with:
 * - HTTP by default, optional HTTPS when enabled in settings
 * - JSON content negotiation (required by SDK's StreamableHttpServerTransport)
 * - Global bearer token authentication
 * - MCP Streamable HTTP transport at `/mcp` (JSON-only mode, no SSE)
 *
 * @param config The server configuration (port, binding address, bearer token).
 * @param httpsMaterial TLS material for the HTTPS listener; null when HTTPS is disabled or no certificate is loaded.
 * @param mcpSdkServer The MCP SDK Server instance with registered tools.
 * @param ephemeralFileLinkService Backs the unauthenticated `/s/{token}` capability-link route.
 * @param oauth The OAuth authorization-server collaborators (used only when `config.oauthEnabled`).
 * @param serverLog Disk-backed server log sink (auth-failure and, via collaborators, OAuth events).
 * @param inFlightToolCalls The running tool calls `notifications/cancelled` cancels; MUST be the instance the tools
 *   are registered with.
 */
class McpServer(
    private val config: ServerConfig,
    private val httpsMaterial: HttpsMaterial?,
    private val mcpSdkServer: io.modelcontextprotocol.kotlin.sdk.server.Server,
    private val ephemeralFileLinkService: EphemeralFileLinkService,
    private val oauth: OAuthServerDeps,
    private val serverLog: ServerLogRepository,
    private val inFlightToolCalls: InFlightToolCalls,
) {
    @Volatile
    private var server: EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>? = null

    /** Test seam: runs between the bind probes and the start of the listeners. */
    internal var afterBindProbes: () -> Unit = {}
    private val running = AtomicBoolean(false)

    private val accessValidator = OAuthAccessValidator(oauth.jwtTokenService, oauth.oauthClientRepository, serverLog)

    /**
     * Starts the server. Non-blocking — the server runs on its own threads.
     */
    @Suppress("TooGenericExceptionCaught")
    fun start() {
        if (!running.compareAndSet(false, true)) {
            Log.w(TAG, "Server is already running, ignoring start request")
            return
        }

        Log.i(TAG, "Starting MCP server on ${NetworkUtils.urlHost(config.bindHost)}:${config.port}")

        // A port taken between its probe and the bind fails naming the address too
        fun EmbeddedServer<*, *>.listen(
            host: String,
            port: Int,
        ) {
            try {
                start(wait = false)
            } catch (e: IOException) {
                throw NetworkUtils.cannotListen(host, port, e)
            }
        }

        try {
            // A bind failure fails the start at once, with the address in the message: a Netty engine that cannot bind
            // takes seconds to shut its event loops down, and reports a bare "Address already in use"
            NetworkUtils.requireCanListen(config.bindHost, config.port)
            afterBindProbes()
            server =
                if (config.httpsEnabled && httpsMaterial != null) {
                    createHttpsServer()
                } else {
                    createHttpServer(config.bindHost, config.port)
                }

            server?.listen(config.bindHost, config.port)
            Log.i(TAG, "MCP server started successfully")
        } catch (e: Exception) {
            stopListeners(0, 0)
            running.set(false)
            Log.e(TAG, "Failed to start MCP server", e)
            throw e
        }
    }

    private fun stopListeners(
        gracePeriodMillis: Long,
        timeoutMillis: Long,
    ) {
        server?.stop(gracePeriodMillis, timeoutMillis)
        server = null
    }

    /**
     * Stops the server gracefully, waiting for in-flight requests.
     *
     * @param gracePeriodMillis Grace period before force-stopping connections.
     * @param timeoutMillis Maximum time to wait for shutdown.
     */
    fun stop(
        gracePeriodMillis: Long = DEFAULT_GRACE_PERIOD_MS,
        timeoutMillis: Long = DEFAULT_TIMEOUT_MS,
    ) {
        if (!running.compareAndSet(true, false)) {
            Log.w(TAG, "Server is not running, ignoring stop request")
            return
        }

        Log.i(TAG, "Stopping MCP server (grace=${gracePeriodMillis}ms, timeout=${timeoutMillis}ms)")
        try {
            runBlocking { withTimeout(timeoutMillis) { mcpSdkServer.close() } }
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            Log.w(TAG, "MCP SDK server close did not complete within ${timeoutMillis}ms", e)
        }
        stopListeners(gracePeriodMillis, timeoutMillis)
        Log.i(TAG, "MCP server stopped")
    }

    fun isRunning(): Boolean = running.get()

    private fun createHttpServer(
        host: String,
        port: Int,
    ): EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration> =
        embeddedServer(
            factory = Netty,
            port = port,
            host = host,
            module = { configureApplication(ClientIpSource.of(config)) },
        )

    private fun createHttpsServer(): EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration> {
        val material = requireNotNull(httpsMaterial) { "HttpsMaterial must not be null when HTTPS is enabled" }
        return embeddedServer(
            factory = Netty,
            configure = {
                sslConnector(
                    keyStore = material.keyStore,
                    keyAlias = CertificateManager.KEY_ALIAS,
                    keyStorePassword = { material.keyStorePassword },
                    privateKeyPassword = { material.keyStorePassword },
                ) {
                    host = config.bindHost
                    port = config.port
                }
            },
            module = { configureApplication(ClientIpSource.SOCKET_PEER) },
        )
    }

    private fun io.ktor.server.application.Application.configureApplication(clientIpSource: ClientIpSource) {
        captureHttp2Authority()
        markClientIpSource(clientIpSource)

        // Base plugins in the canonical order (ContentNegotiation → CORS → auth). CORS MUST precede
        // auth so browser preflight OPTIONS (no Authorization header) are answered by CORS instead of
        // being failed closed by auth. The order lives in installMcpBasePlugins so it stays consistent
        // between production and the integration tests.
        //
        // Combined MCP authentication: static bearer OR issued OAuth access token (dual-accept).
        // Excludes /health, the unauthenticated OAuth endpoints, the /.well-known/ namespace, and the
        // /s/ capability route. Exact paths are used for the OAuth endpoints (not prefixes) so sibling
        // routes are not silently exempted.
        installMcpBasePlugins {
            bearerTokenEnabled = config.bearerTokenEnabled
            expectedToken = config.bearerToken
            oauthEnabled = config.oauthEnabled
            baseUrlOf = { effectiveBaseUrl(it, config.publicUrlOverride) }
            validateOAuthToken = { token, resource -> accessValidator.validate(token, resource) }
            excludedPaths = setOf("/health", "/register", "/token", "/authorize", "/authorize/status")
            excludedPathPrefixes = setOf(EphemeralFileLinkService.PATH_PREFIX, "/.well-known/")
            onAuthFailure = { serverLog.logAuthFailure(it) }
        }

        // Health check endpoint — unauthenticated, installed before MCP routes.
        // BearerTokenAuthPlugin skips paths matching "/health" (no auth required).
        routing {
            get("/health") {
                call.respondText(
                    """{"status":"healthy","version":"${BuildConfig.VERSION_NAME}"}""",
                    ContentType.Application.Json,
                    HttpStatusCode.OK,
                )
            }

            // Capability-link download route — unauthenticated; the token is the credential.
            // Serves the registered blob bytes with its content-type; 404 for unknown/expired tokens.
            // Never log the token or URL.
            get("${EphemeralFileLinkService.PATH_PREFIX}{token}") {
                val entry = ephemeralFileLinkService.resolve(call.parameters["token"].orEmpty())
                if (entry == null) {
                    call.respond(HttpStatusCode.NotFound)
                } else {
                    // A sharing app may supply a malformed MIME; fall back to octet-stream rather than 500.
                    call.respondBytes(entry.bytes, contentTypeOrOctetStream(entry.mimeType), HttpStatusCode.OK)
                }
            }

            // OAuth authorization-server endpoints — mounted only when OAuth is enabled (so the
            // metadata/endpoints are absent otherwise). All are unauthenticated (excluded above).
            if (config.oauthEnabled) {
                installOAuthRoutes(
                    OAuthRouteDeps(
                        oauth = oauth,
                        publicUrlOverride = config.publicUrlOverride,
                        serverLog = serverLog,
                    ),
                )
            }
        }

        // MCP Stateless Streamable HTTP transport at /mcp, plus the per-request base-URL element
        // scoped to that route. See installMcpStatelessTransport for the rationale.
        installMcpStatelessTransport(
            publicUrlOverride = config.publicUrlOverride,
            inFlightToolCalls = inFlightToolCalls,
        ) {
            mcpSdkServer
        }
    }

    companion object {
        private const val TAG = "MCP:McpServer"
        private const val DEFAULT_GRACE_PERIOD_MS = 1000L
        private const val DEFAULT_TIMEOUT_MS = 5000L
    }
}
