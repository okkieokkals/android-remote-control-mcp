package com.danielealbano.androidremotecontrolmcp.mcp

import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import io.ktor.http.RequestConnectionPoint
import io.ktor.http.headersOf
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.origin
import io.ktor.server.request.ApplicationRequest
import io.ktor.util.Attributes
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("ApplicationCall.clientIp")
class ClientIpSourceTest {
    @BeforeEach
    fun setUp() {
        mockkStatic("io.ktor.server.plugins.OriginConnectionPointKt")
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic("io.ktor.server.plugins.OriginConnectionPointKt")
    }

    /** The headers default to spoofed values, what any client can send. */
    private fun call(
        source: ClientIpSource? = null,
        cfConnectingIp: String? = SPOOFED_CF,
        xForwardedFor: List<String>? = listOf(SPOOFED_XFF),
        remoteAddress: String = LOOPBACK,
    ): ApplicationCall {
        val pairs = mutableListOf<Pair<String, List<String>>>()
        cfConnectingIp?.let { pairs += "CF-Connecting-IP" to listOf(it) }
        xForwardedFor?.let { pairs += "X-Forwarded-For" to it }

        val request = mockk<ApplicationRequest>()
        every { request.headers } returns headersOf(*pairs.toTypedArray())
        val connectionPoint = mockk<RequestConnectionPoint>()
        every { connectionPoint.remoteAddress } returns remoteAddress
        every { request.origin } returns connectionPoint

        val attributes = Attributes()
        source?.let { attributes.put(ClientIpSourceKey, it) }
        return mockk {
            every { this@mockk.request } returns request
            every { this@mockk.attributes } returns attributes
        }
    }

    @Test
    @DisplayName("a call no listener marked trusts no header")
    fun unmarkedTrustsNoHeader() {
        assertEquals(LOOPBACK, call().clientIp())
    }

    @Test
    @DisplayName("SOCKET_PEER trusts no header")
    fun socketPeerTrustsNoHeader() {
        assertEquals(LOOPBACK, call(ClientIpSource.SOCKET_PEER).clientIp())
    }

    @Test
    @DisplayName("a peer that is not loopback is the client itself, whatever the headers say")
    fun anotherPeerIsTheClient() {
        assertEquals(LAN_PEER, call(ClientIpSource.SOCKET_PEER, remoteAddress = LAN_PEER).clientIp())
    }

    private companion object {
        const val LOOPBACK = "127.0.0.1"
        const val LAN_PEER = "192.168.1.20"
        const val REAL = "203.0.113.10"
        const val SPOOFED_CF = "198.51.100.6"
        const val SPOOFED_XFF = "198.51.100.7"
    }
}
