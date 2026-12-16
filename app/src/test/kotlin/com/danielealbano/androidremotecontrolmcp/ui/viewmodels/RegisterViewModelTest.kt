package com.danielealbano.androidremotecontrolmcp.ui.viewmodels

import android.content.Context
import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.model.ServerStatus
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.services.mcp.McpServerService
import com.danielealbano.androidremotecontrolmcp.services.mcp.McpServerStarter
import com.danielealbano.androidremotecontrolmcp.ui.components.RegisterFailure
import com.danielealbano.androidremotecontrolmcp.ui.components.RegisterFlowState
import com.danielealbano.androidremotecontrolmcp.ui.components.RegisterTarget
import com.danielealbano.androidremotecontrolmcp.ui.components.ServerAction
import com.danielealbano.androidremotecontrolmcp.utils.PermissionUtils
import com.danielealbano.androidremotecontrolmcp.utils.textAsReceived
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
@DisplayName("RegisterViewModel")
class RegisterViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val config =
        MutableStateFlow(ServerConfig(oauthEnabled = true, publicUrlOverride = "https://phone.example.org"))
    private val server = MutableStateFlow<ServerStatus>(ServerStatus.Stopped)
    private val prepared = CompletableDeferred<Unit>()
    private lateinit var starter: McpServerStarter
    private lateinit var viewModel: RegisterViewModel

    private val target = RegisterTarget.GEMINI
    private val running =
        ServerStatus.Running(
            port = 8080,
            bindingAddress = "127.0.0.1",
            oauthEnabled = true,
            publicUrlOverride = "https://phone.example.org",
        )
    private val ready = RegisterFlowState.Ready(target, "https://phone.example.org/mcp")

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val repository = mockk<SettingsRepository>()
        every { repository.serverConfig } returns config
        mockkObject(McpServerService.Companion)
        every { McpServerService.serverStatus } returns server
        mockkObject(PermissionUtils)
        every { PermissionUtils.isAccessibilityServiceEnabled(any(), any()) } returns true
        starter = mockk()
        coEvery { starter.prepare(any(), any()) } coAnswers { prepared.await() }
        viewModel = RegisterViewModel(repository, starter, mockk<Context>())
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(PermissionUtils)
        unmockkObject(McpServerService.Companion)
        Dispatchers.resetMain()
    }

    @Test
    @DisplayName("a tap with a URL that can be registered is ready at once; close ends the flow")
    fun readyAtOnce() =
        runTest(testDispatcher) {
            server.value = running
            viewModel.register(target)
            assertEquals(ready, viewModel.flow.value)
            viewModel.close()
            assertEquals(null, viewModel.flow.value)
        }

    @Test
    @DisplayName("yes turns OAuth on and starts the server through the starter, then waits until the URL is ready")
    fun confirmStartsThenWaits() =
        runTest(testDispatcher) {
            config.value = config.value.copy(oauthEnabled = false)
            viewModel.register(target)
            assertEquals(RegisterFlowState.Asking(target, true, ServerAction.START), viewModel.flow.value)

            viewModel.confirm()
            coVerify(exactly = 1) { starter.prepare(true, true) }
            prepared.complete(Unit)
            config.value = config.value.copy(oauthEnabled = true)
            server.value = ServerStatus.Starting
            advanceUntilIdle()
            assertEquals(RegisterFlowState.Waiting(target), viewModel.flow.value)

            server.value = running
            advanceUntilIdle()
            assertEquals(ready, viewModel.flow.value)
        }

    @Test
    @DisplayName("a tap before the settings are read is ignored")
    fun tapBeforeSettingsIgnored() =
        runTest(testDispatcher) {
            val repository = mockk<SettingsRepository>()
            every { repository.serverConfig } returns MutableSharedFlow()
            val unread = RegisterViewModel(repository, starter, mockk<Context>())

            unread.register(target)
            assertEquals(null, unread.flow.value)
        }

    @Test
    @DisplayName("a start Android refuses ends the wait with its reason")
    fun refusedStart() =
        runTest(testDispatcher) {
            coEvery { starter.prepare(any(), any()) } throws IllegalStateException("not allowed in background")
            viewModel.register(target)
            viewModel.confirm()
            advanceUntilIdle()
            val refused = RegisterFailure.ServerFailed(textAsReceived("not allowed in background"))
            assertEquals(RegisterFlowState.Failed(target, refused), viewModel.flow.value)
        }

    @Test
    @DisplayName("without the accessibility service a needed start fails at once")
    fun accessibilityOff() =
        runTest(testDispatcher) {
            every { PermissionUtils.isAccessibilityServiceEnabled(any(), any()) } returns false
            viewModel.register(target)
            assertEquals(RegisterFlowState.Failed(target, RegisterFailure.AccessibilityOff), viewModel.flow.value)
            coVerify(exactly = 0) { starter.prepare(any(), any()) }
        }

    @Test
    @DisplayName("without a public URL override a tap does nothing")
    fun noOverride() =
        runTest(testDispatcher) {
            config.value = ServerConfig(oauthEnabled = true)
            viewModel.register(target)
            assertEquals(null, viewModel.flow.value)
        }
}
