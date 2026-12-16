package com.danielealbano.androidremotecontrolmcp.mcp

import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.plugins.origin
import io.ktor.util.AttributeKey

/**
 * What a listener trusts for the address of the client behind a request. With the cloud tunnels gone, every
 * listener trusts the socket peer: a header the client can set must not become the address shown on the OAuth
 * approval screen.
 */
enum class ClientIpSource {
    /** The socket peer. Nothing in front of this listener sets a header that can be trusted. */
    SOCKET_PEER,
    ;

    companion object {
        fun of(config: ServerConfig): ClientIpSource = SOCKET_PEER
    }
}

internal val ClientIpSourceKey = AttributeKey<ClientIpSource>("ClientIpSource")

/** Sets what [clientIp] trusts on every request of this listener. Runs before anything can read the address. */
fun Application.markClientIpSource(source: ClientIpSource) {
    intercept(ApplicationCallPipeline.Setup) { call.attributes.put(ClientIpSourceKey, source) }
}

/** The socket peer of this request, or null when the listener did not report one. */
fun ApplicationCall.clientIp(): String? {
    attributes.getOrNull(ClientIpSourceKey)
    return request.origin.remoteAddress.takeIf { it.isNotEmpty() }
}
