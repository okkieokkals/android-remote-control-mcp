package com.danielealbano.androidremotecontrolmcp.ui.components

import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.model.ServerStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("RegisterLinks")
class RegisterLinksTest {
    private val withOverride = ServerConfig(oauthEnabled = true, publicUrlOverride = "https://phone.example.org")
    private val running =
        ServerStatus.Running(
            port = 8080,
            bindingAddress = "127.0.0.1",
            oauthEnabled = true,
            publicUrlOverride = "https://phone.example.org",
        )

    @Test
    @DisplayName("Claude's link fills in the name and the URL, percent-encoded with %20 for spaces")
    fun claudeUrl() {
        assertEquals(
            "https://claude.ai/customize/connectors?modal=add-custom-connector" +
                "&connectorName=realme%20Note%2070T%20-%20Android%20Remote%20Control" +
                "&connectorUrl=https%3A%2F%2Fabc.d.arc-tunnel.io%2Fmcp",
            RegisterLinks.claudeUrl("realme Note 70T - Android Remote Control", "https://abc.d.arc-tunnel.io/mcp"),
        )
    }

    @Test
    @DisplayName("a phone name with reserved or non-ASCII characters stays one value in Claude's link")
    fun claudeUrlEncodesReservedCharacters() {
        val url = RegisterLinks.claudeUrl("A+B & C #1 ü", "https://abc.d.arc-tunnel.io/mcp")
        assertTrue(url.contains("&connectorName=A%2BB%20%26%20C%20%231%20%C3%BC&connectorUrl="), url)
    }

    @Test
    @DisplayName("each button opens its own page: Claude's filled-in dialog, ChatGPT's plugins, Gemini's connectors")
    fun linkPerTarget() {
        val mcpUrl = "https://abc.d.arc-tunnel.io/mcp"
        val name = "work - Android Remote Control"
        assertEquals(RegisterLinks.claudeUrl(name, mcpUrl), RegisterLinks.link(RegisterTarget.CLAUDE, mcpUrl) { name })
        assertEquals("https://chatgpt.com/plugins", RegisterLinks.link(RegisterTarget.CHATGPT, mcpUrl) { name })
        assertEquals(
            "https://gemini.google.com/customize/connectors",
            RegisterLinks.link(RegisterTarget.GEMINI, mcpUrl) { name },
        )
    }

    @Test
    @DisplayName("the connector name is asked for only by Claude's link")
    fun connectorNameOnlyForClaude() {
        var asked = 0
        val name = {
            asked++
            "work - Android Remote Control"
        }
        RegisterLinks.link(RegisterTarget.CHATGPT, "https://a/mcp", name)
        RegisterLinks.link(RegisterTarget.GEMINI, "https://a/mcp", name)
        assertEquals(0, asked)
        RegisterLinks.link(RegisterTarget.CLAUDE, "https://a/mcp", name)
        assertEquals(1, asked)
    }

    @Test
    @DisplayName("each service says the URL is copied (and where to paste it); with no app, that none opens it")
    fun copyAndMessages() {
        assertEquals(R.string.register_claude_steps, RegisterLinks.messageAfterOpen(RegisterTarget.CLAUDE, true))
        assertEquals(R.string.register_chatgpt_steps, RegisterLinks.messageAfterOpen(RegisterTarget.CHATGPT, true))
        assertEquals(R.string.register_gemini_steps, RegisterLinks.messageAfterOpen(RegisterTarget.GEMINI, true))
        RegisterTarget.entries.forEach {
            assertEquals(R.string.register_no_app, RegisterLinks.messageAfterOpen(it, opened = false), it.name)
        }
    }

    @Test
    @DisplayName("only the no-override card has a hint; a set override is handled by the buttons")
    fun hints() {
        assertEquals(listOf(R.string.register_card_no_tunnel), RegisterCardState.NoTunnel.hintsRes)
        val known = TunnelUrl.Known("https://a/mcp")
        val others =
            listOf(
                RegisterCardState.TunnelEnabled(TunnelUrl.Missing.SERVER_STOPPED, false, false),
                RegisterCardState.TunnelEnabled(TunnelUrl.Missing.WAITING, true, false),
                RegisterCardState.TunnelEnabled(known, oauthEnabled = true, restartNeeded = true),
                RegisterCardState.TunnelEnabled(known, oauthEnabled = false, restartNeeded = true),
                RegisterCardState.TunnelEnabled(known, oauthEnabled = true, restartNeeded = false),
            )
        others.forEach { assertEquals(emptyList<Int>(), it.hintsRes, it.toString()) }
        assertTrue(others.last().canRegister)
    }

    @Test
    @DisplayName("the connector name is the device slug when set, else the phone name, then the app name")
    fun connectorName() {
        assertEquals("work - Android Remote Control", RegisterLinks.connectorName("work", "realme Note 70T"))
        assertEquals("realme Note 70T - Android Remote Control", RegisterLinks.connectorName(" ", "realme Note 70T"))
    }

    @Test
    @DisplayName("the phone name is the system device name, else the manufacturer and the model")
    fun phoneName() {
        assertEquals("realme Note 70T", RegisterLinks.phoneName(" realme Note 70T ", "realme", "RMX5313"))
        assertEquals("realme RMX5313", RegisterLinks.phoneName(null, "realme", "RMX5313"))
        assertEquals("realme RMX5313", RegisterLinks.phoneName("", "realme", "RMX5313"))
        assertEquals("Google Pixel 8", RegisterLinks.phoneName(null, "Google", "Pixel 8"))
        assertEquals("Samsung Galaxy S24", RegisterLinks.phoneName(null, "samsung", "Samsung Galaxy S24"))
    }

    @Test
    @DisplayName("the links open in the default browser only when Android resolves to a browser")
    fun browserPackage() {
        val browsers = listOf("com.android.chrome", "org.mozilla.firefox")
        assertEquals("org.mozilla.firefox", RegisterLinks.browserPackage("org.mozilla.firefox", browsers))
        assertEquals(null, RegisterLinks.browserPackage("android", browsers))
        assertEquals(null, RegisterLinks.browserPackage(null, browsers))
    }

    @Test
    @DisplayName("without a public URL override the card only asks for one")
    fun noOverride() {
        assertEquals(RegisterCardState.NoTunnel, RegisterLinks.cardState(ServerConfig(), running))
    }

    @Test
    @DisplayName("the MCP URL is the normalized public URL override, with /mcp")
    fun overrideUrl() {
        val config = ServerConfig(oauthEnabled = true, publicUrlOverride = " https://Phone.example.org/ ")
        val started = running.copy(publicUrlOverride = "https://phone.example.org")
        val state = RegisterLinks.cardState(config, started) as RegisterCardState.TunnelEnabled
        assertEquals(TunnelUrl.Known("https://phone.example.org/mcp"), state.url)
        assertEquals("https://phone.example.org/mcp", state.mcpUrl)
        assertTrue(state.canRegister)
        assertFalse(state.restartNeeded)
    }

    @Test
    @DisplayName("a stopped or starting server has no URL to register yet")
    fun missingUrl() {
        listOf(ServerStatus.Stopped, ServerStatus.Stopping, ServerStatus.Error("x")).forEach {
            val state = RegisterLinks.cardState(withOverride, it) as RegisterCardState.TunnelEnabled
            assertEquals(TunnelUrl.Missing.SERVER_STOPPED, state.url, it.toString())
            assertFalse(state.canRegister)
        }
        val starting = RegisterLinks.cardState(withOverride, ServerStatus.Starting) as RegisterCardState.TunnelEnabled
        assertEquals(TunnelUrl.Missing.WAITING, starting.url)
        assertFalse(starting.canRegister)
    }

    @Test
    @DisplayName("a running server started with another OAuth toggle or override needs a restart first")
    fun restartNeeded() {
        fun stateOf(
            config: ServerConfig,
            server: ServerStatus,
        ) = RegisterLinks.cardState(config, server) as RegisterCardState.TunnelEnabled
        val oauthTurnedOn = stateOf(withOverride, running.copy(oauthEnabled = false))
        assertTrue(oauthTurnedOn.restartNeeded)
        assertFalse(oauthTurnedOn.canRegister)
        assertTrue(stateOf(withOverride.copy(publicUrlOverride = "https://new.example.org"), running).restartNeeded)
        val same = ServerConfig(oauthEnabled = true, publicUrlOverride = "HTTPS://Phone.example.org/")
        assertFalse(stateOf(same, running).restartNeeded)
        assertFalse(stateOf(withOverride, ServerStatus.Starting).restartNeeded)
        assertTrue(stateOf(withOverride, running).canRegister)
    }

    @Test
    @DisplayName("with OAuth off a known URL cannot be registered yet")
    fun oauthOff() {
        val config = withOverride.copy(oauthEnabled = false)
        val state = RegisterLinks.cardState(config, running.copy(oauthEnabled = false))
        val expected = RegisterCardState.TunnelEnabled(TunnelUrl.Known("https://phone.example.org/mcp"), false, false)
        assertEquals(expected, state)
        assertFalse((state as RegisterCardState.TunnelEnabled).canRegister)
    }
}
