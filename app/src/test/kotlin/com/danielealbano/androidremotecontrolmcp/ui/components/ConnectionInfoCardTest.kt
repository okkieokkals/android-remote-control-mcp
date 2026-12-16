package com.danielealbano.androidremotecontrolmcp.ui.components

import com.danielealbano.androidremotecontrolmcp.data.model.BindingAddress
import com.danielealbano.androidremotecontrolmcp.testutil.EnglishStrings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private val ENGLISH_FORMATS =
    ConnectionStringFormats(
        url = EnglishStrings.text("connection_text_url"),
        bearerToken = EnglishStrings.text("connection_text_bearer_token"),
    )

/** Unit tests for the connection card's address and copy-all string. */
class ConnectionInfoCardTest {
    private fun buildServerUrl(
        scheme: String,
        displayAddress: String,
        port: Int,
    ): String = "$scheme://$displayAddress:$port/mcp"

    @Test
    fun `serverUrl includes mcp suffix`() {
        val url = buildServerUrl("http", "127.0.0.1", 8080)
        assertTrue(url.endsWith("/mcp"), "URL should end with /mcp but was: $url")
        assertEquals("http://127.0.0.1:8080/mcp", url)
    }

    @Test
    fun `serverUrl includes mcp suffix with https`() {
        val url = buildServerUrl("https", "192.168.1.100", 8443)
        assertTrue(url.endsWith("/mcp"), "URL should end with /mcp but was: $url")
        assertEquals("https://192.168.1.100:8443/mcp", url)
    }

    @Test
    fun `the display address follows the binding address`() {
        assertEquals("127.0.0.1", connectionDisplayAddress(BindingAddress.LOCALHOST, "127.0.0.1", "192.168.1.20"))
        assertEquals("192.168.1.20", connectionDisplayAddress(BindingAddress.NETWORK, "0.0.0.0", "192.168.1.20"))
        assertEquals("10.0.0.9", connectionDisplayAddress(BindingAddress.SPECIFIC, "10.0.0.9", "192.168.1.20"))
    }

    @Test
    fun `no address for a refused Specific IP or a device without one`() {
        assertNull(connectionDisplayAddress(BindingAddress.SPECIFIC, "", "192.168.1.20", true))
        assertNull(connectionDisplayAddress(BindingAddress.SPECIFIC, "phone.local", null, true))
        assertNull(connectionDisplayAddress(BindingAddress.NETWORK, "0.0.0.0", null))
        // Localhost needs no device address, and only a Specific IP is ever refused
        assertEquals("127.0.0.1", connectionDisplayAddress(BindingAddress.LOCALHOST, "127.0.0.1", null))
        assertEquals("192.168.1.20", connectionDisplayAddress(BindingAddress.NETWORK, "0.0.0.0", "192.168.1.20", true))
    }

    @Test
    fun `the connection string is the URL and the bearer token`() {
        assertEquals(
            "URL: http://127.0.0.1:8080/mcp\nBearer Token: test-token-123",
            buildConnectionString("http://127.0.0.1:8080/mcp", "test-token-123", ENGLISH_FORMATS),
        )
        assertEquals(
            "URL: http://127.0.0.1:8080/mcp",
            buildConnectionString("http://127.0.0.1:8080/mcp", "", ENGLISH_FORMATS),
        )
        assertEquals("Bearer Token: tok", buildConnectionString(null, "tok", ENGLISH_FORMATS))
        assertFalse(buildConnectionString("http://127.0.0.1:8080/mcp", "tok", ENGLISH_FORMATS).contains("********"))
    }

    @Test
    fun `the server URL brackets an IPv6 address`() {
        assertEquals("http://192.168.1.20:8080/mcp", connectionServerUrl("192.168.1.20", 8080, httpsEnabled = false))
        assertEquals("https://[2001:db8::20]:8443/mcp", connectionServerUrl("2001:db8::20", 8443, httpsEnabled = true))
    }
}
