package com.danielealbano.androidremotecontrolmcp.services.mcp

import android.content.Intent
import com.danielealbano.androidremotecontrolmcp.data.model.ServerStatus
import io.mockk.every
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.spyk
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/**
 * Tests for [AdbServiceTrampolineActivity].
 *
 * The ADB command contract (extra key and action values) is pinned by the constant tests; the action dispatch
 * is exercised through [AdbServiceTrampolineActivity.handle] on a spy (the mockable `Activity` is never created
 * through the framework). The lifecycle wrapper itself (`onCreate` + `finish`) is verified via on-device testing.
 */
@DisplayName("AdbServiceTrampolineActivity")
class AdbServiceTrampolineActivityTest {
    @Test
    fun `EXTRA_ACTION has expected value`() {
        assertEquals("action", AdbServiceTrampolineActivity.EXTRA_ACTION)
    }

    @Test
    fun `ACTION_VALUE_START has expected value`() {
        assertEquals("start", AdbServiceTrampolineActivity.ACTION_VALUE_START)
    }

    @Test
    fun `ACTION_VALUE_STOP has expected value`() {
        assertEquals("stop", AdbServiceTrampolineActivity.ACTION_VALUE_STOP)
    }

    @Nested
    @DisplayName("handle")
    inner class Handle {
        private val activity = spyk<AdbServiceTrampolineActivity>()

        private fun withStatus(status: ServerStatus) {
            mockkObject(McpServerService.Companion)
            every { McpServerService.serverStatus } returns MutableStateFlow(status)
        }

        private fun prepare(status: ServerStatus = ServerStatus.Stopped) {
            every { activity.startForegroundService(any()) } returns null
            mockkConstructor(Intent::class)
            every { anyConstructed<Intent>().setAction(any()) } answers { self as Intent }
            withStatus(status)
        }

        @AfterEach
        fun tearDown() {
            unmockkAll()
        }

        @Test
        fun `handle start starts the server service`() {
            prepare()

            activity.handle(AdbServiceTrampolineActivity.ACTION_VALUE_START)

            verify { anyConstructed<Intent>().setAction(McpServerService.ACTION_START) }
            verify(exactly = 1) { activity.startForegroundService(any()) }
        }

        @Test
        fun `handle stop stops the server service`() {
            prepare()

            activity.handle(AdbServiceTrampolineActivity.ACTION_VALUE_STOP)

            verify { anyConstructed<Intent>().setAction(McpServerService.ACTION_STOP) }
            verify(exactly = 1) { activity.startForegroundService(any()) }
        }
    }
}
