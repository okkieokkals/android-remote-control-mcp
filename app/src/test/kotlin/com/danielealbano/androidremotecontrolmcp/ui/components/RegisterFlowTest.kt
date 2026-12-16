package com.danielealbano.androidremotecontrolmcp.ui.components

import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.model.ServerStatus
import com.danielealbano.androidremotecontrolmcp.utils.textAsReceived
import com.danielealbano.androidremotecontrolmcp.utils.uiText
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("RegisterFlow")
class RegisterFlowTest {
    private val target = RegisterTarget.CHATGPT
    private val readyConfig =
        ServerConfig(oauthEnabled = true, publicUrlOverride = "https://phone.example.org")
    private val oauthOff = readyConfig.copy(oauthEnabled = false)
    private val running =
        ServerStatus.Running(
            port = 8080,
            bindingAddress = "127.0.0.1",
            oauthEnabled = true,
            publicUrlOverride = "https://phone.example.org",
        )
    private val stopped = listOf(ServerStatus.Stopped, ServerStatus.Stopping, ServerStatus.Error("port in use"))

    private fun tap(
        config: ServerConfig,
        server: ServerStatus,
        accessibility: Boolean = true,
    ) = RegisterFlow.tap(target, RegisterSnapshot(config, server), accessibility)

    private fun waiting(
        server: ServerStatus,
        config: ServerConfig = readyConfig,
        serverWasUp: Boolean = false,
    ) = RegisterFlow.waiting(target, RegisterSnapshot(config, server), serverWasUp)

    private fun asking(
        enableOauth: Boolean,
        server: ServerAction,
    ) = RegisterFlowState.Asking(target, enableOauth, server)

    private val waitingState = RegisterFlowState.Waiting(target)

    @Test
    @DisplayName("a public URL that can be registered opens at once")
    fun readyOpensAtOnce() {
        assertEquals(RegisterFlowState.Ready(target, "https://phone.example.org/mcp"), tap(readyConfig, running))
    }

    @Test
    @DisplayName("without a public URL override there is nothing to register")
    fun noOverride() {
        assertEquals(null, tap(ServerConfig(oauthEnabled = true), running))
    }

    @Test
    @DisplayName("a server not running is to start, with OAuth turned on when off")
    fun stoppedServerAsksToStart() {
        stopped.forEach {
            assertEquals(asking(false, ServerAction.START), tap(readyConfig, it), it.toString())
            assertEquals(asking(true, ServerAction.START), tap(oauthOff, it), it.toString())
        }
    }

    @Test
    @DisplayName("a running server started with other settings is to restart")
    fun runningServerAsksToRestartOnlyWhenNeeded() {
        val otherOverride = readyConfig.copy(publicUrlOverride = "https://other.example.org")
        assertEquals(asking(false, ServerAction.RESTART), tap(otherOverride, running))
        val startedWithoutOauth = running.copy(oauthEnabled = false)
        assertEquals(asking(false, ServerAction.RESTART), tap(readyConfig, startedWithoutOauth))
        assertEquals(asking(true, ServerAction.NONE), tap(oauthOff, running))
    }

    @Test
    @DisplayName("a starting server is waited for, or restarted to turn OAuth on")
    fun startingServer() {
        assertEquals(waitingState, tap(readyConfig, ServerStatus.Starting))
        assertEquals(asking(true, ServerAction.RESTART), tap(oauthOff, ServerStatus.Starting))
    }

    @Test
    @DisplayName("without the accessibility service a start or restart fails")
    fun accessibilityOff() {
        val off = RegisterFlowState.Failed(target, RegisterFailure.AccessibilityOff)
        stopped.forEach { assertEquals(off, tap(readyConfig, it, accessibility = false), it.toString()) }
        assertEquals(off, tap(readyConfig.copy(publicUrlOverride = "https://other.example.org"), running, false))
        assertEquals(waitingState, tap(readyConfig, ServerStatus.Starting, accessibility = false))
        assertEquals(asking(true, ServerAction.NONE), tap(oauthOff, running, accessibility = false))
        assertEquals(
            RegisterFlowState.Ready(target, "https://phone.example.org/mcp"),
            tap(readyConfig, running, accessibility = false),
        )
    }

    @Test
    @DisplayName("the wait ends with the override URL, a server failure, or nothing after an outside stop")
    fun waitEnds() {
        assertEquals(RegisterFlowState.Ready(target, "https://phone.example.org/mcp"), waiting(running))
        assertEquals(
            RegisterFlowState.Failed(target, RegisterFailure.ServerFailed(textAsReceived("port in use"))),
            waiting(ServerStatus.Error("port in use")),
        )
        val unknown = uiText(R.string.server_error_unknown_start)
        assertEquals(
            RegisterFlowState.Failed(target, RegisterFailure.ServerFailed(unknown)),
            waiting(ServerStatus.Error("Unknown error starting server", unknown)),
        )
        assertEquals(null, waiting(ServerStatus.Stopped, serverWasUp = true))
        assertEquals(null, waiting(running, config = ServerConfig(oauthEnabled = true)))
        assertEquals(waitingState, waiting(ServerStatus.Stopped, serverWasUp = false))
        assertEquals(waitingState, waiting(ServerStatus.Starting))
    }

    @Test
    @DisplayName("the question and its yes button name what happens: OAuth, a start or a restart")
    fun questionAndConfirm() {
        val cases =
            listOf(
                asking(false, ServerAction.START) to (R.string.register_ask_start to R.string.register_action_start),
                asking(false, ServerAction.RESTART) to
                    (R.string.register_ask_restart to R.string.register_action_restart),
                asking(true, ServerAction.NONE) to (R.string.register_ask_oauth to R.string.register_action_oauth),
                asking(true, ServerAction.START) to
                    (R.string.register_ask_oauth_start to R.string.register_action_start),
                asking(true, ServerAction.RESTART) to
                    (R.string.register_ask_oauth_restart to R.string.register_action_restart),
            )
        cases.forEach { (asking, expected) ->
            assertEquals(expected.first, RegisterFlow.questionRes(asking), asking.toString())
            assertEquals(expected.second, RegisterFlow.confirmRes(asking), asking.toString())
        }
    }
}
