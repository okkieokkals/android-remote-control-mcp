package com.danielealbano.androidremotecontrolmcp.core.safety

import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.io.File

@DisplayName("SafetyGateManager")
class SafetyGateManagerTest {
    @Test
    fun `safety mode cycles read only, ask first, full auto`() {
        assertEquals(SafetyMode.ASK_FIRST, SafetyMode.READ_ONLY.next())
        assertEquals(SafetyMode.FULL_AUTO, SafetyMode.ASK_FIRST.next())
        assertEquals(SafetyMode.READ_ONLY, SafetyMode.FULL_AUTO.next())
        assertEquals(SafetyMode.ASK_FIRST, SafetyMode.READ_ONLY.nextRestricted())
        assertEquals(SafetyMode.READ_ONLY, SafetyMode.ASK_FIRST.nextRestricted())
        assertEquals(SafetyMode.READ_ONLY, SafetyMode.FULL_AUTO.nextRestricted())
    }

    @Test
    fun `in memory defaults are ask first and the sensitive apps`() {
        val settings = InMemorySafetySettings()
        assertEquals(SafetyMode.ASK_FIRST, settings.safetyMode.value)
        assertEquals(DEFAULT_BLOCKED_PACKAGES, settings.blockedPackages.value)
        assertFalse("com.android.settings" in DEFAULT_BLOCKED_PACKAGES)
    }

    @Test
    fun `read only allows reads and app settings and denies device writes and shell`() =
        runTest {
            val gate = gate(SafetyMode.READ_ONLY)
            assertEquals(GateDecision.Allowed, gate.evaluate("r", "r", SOURCE_PC_MCP, ActionRisk.READ))
            assertEquals(
                GateDecision.Allowed,
                gate.evaluate("s", "s", SOURCE_ASSISTANT, ActionRisk.WRITE_APP_SETTING),
            )
            assertEquals(
                GateDecision.Denied("Blocked by READ_ONLY safety mode."),
                gate.evaluate("w", "w", SOURCE_PC_MCP, ActionRisk.WRITE_DEVICE_OR_UI),
            )
            assertEquals(
                GateDecision.Denied("Blocked by READ_ONLY safety mode."),
                gate.evaluate("e", "e", SOURCE_PC_MCP, ActionRisk.ELEVATED_SHELL),
            )
            assertTrue(gate.pendingQueue.value.isEmpty())
        }

    @Test
    fun `ask first allows reads and waits for everything else`() =
        runTest {
            val gate = gate(SafetyMode.ASK_FIRST)
            assertEquals(GateDecision.Allowed, gate.evaluate("r", "r", SOURCE_PC_MCP, ActionRisk.READ))
            assertTrue(gate.pendingQueue.value.isEmpty())

            val waiting =
                async {
                    gate.evaluate("tap", "MCP tool tap", SOURCE_PC_MCP, ActionRisk.WRITE_DEVICE_OR_UI)
                }
            runCurrent()
            assertEquals(1, gate.pendingQueue.value.size)
            gate.resolve(gate.pendingQueue.value.single().id, allow = false)
            assertEquals(GateDecision.Denied("Denied or timed out by user."), waiting.await())
        }

    @Test
    fun `full auto allows device writes and still asks for elevated shell`() =
        runTest {
            val gate = gate(SafetyMode.FULL_AUTO)
            assertEquals(
                GateDecision.Allowed,
                gate.evaluate("tap", "tap", SOURCE_PC_MCP, ActionRisk.WRITE_DEVICE_OR_UI),
            )

            val waiting =
                async {
                    gate.evaluate("shell", "shell", SOURCE_PC_MCP, ActionRisk.ELEVATED_SHELL, timeoutMs = 30_000L)
                }
            runCurrent()
            val id = gate.pendingQueue.value.single().id
            gate.resolve(id, allow = true)
            assertEquals(GateDecision.Allowed, waiting.await())
            assertTrue(gate.pendingQueue.value.isEmpty())
        }

    @Test
    fun `ask first allow clears the queue`() =
        runTest {
            val gate = gate(SafetyMode.ASK_FIRST)
            val waiting =
                async {
                    gate.evaluate("tap", "tap the button", SOURCE_PC_MCP, ActionRisk.WRITE_APP_SETTING)
                }
            runCurrent()
            val pending = gate.pendingQueue.value.single()
            assertEquals("tap", pending.title)
            assertEquals(SOURCE_PC_MCP, pending.source)
            assertEquals(ActionRisk.WRITE_APP_SETTING, pending.risk)
            gate.resolve(pending.id, allow = true)
            assertEquals(GateDecision.Allowed, waiting.await())
            assertTrue(gate.pendingQueue.value.isEmpty())
        }

    @Test
    fun `ask first deny clears the queue`() =
        runTest {
            val gate = gate(SafetyMode.ASK_FIRST)
            val waiting =
                async {
                    gate.evaluate("tap", "tap", SOURCE_PC_MCP, ActionRisk.WRITE_DEVICE_OR_UI, timeoutMs = 30_000L)
                }
            runCurrent()
            gate.resolve(gate.pendingQueue.value.single().id, allow = false)
            assertEquals(GateDecision.Denied("Denied or timed out by user."), waiting.await())
            assertTrue(gate.pendingQueue.value.isEmpty())
        }

    @Test
    fun `ask first times out as a deny and dismisses the approval`() =
        runTest {
            val dismissed = mutableListOf<String>()
            val gate = gate(SafetyMode.ASK_FIRST, onApprovalDismissed = { dismissed += it })
            val waiting =
                async {
                    gate.evaluate("tap", "tap", SOURCE_PC_MCP, ActionRisk.WRITE_DEVICE_OR_UI, timeoutMs = 30_000L)
                }
            runCurrent()
            val id = gate.pendingQueue.value.single().id
            advanceTimeBy(30_000)
            runCurrent()
            assertEquals(GateDecision.Denied("Denied or timed out by user."), waiting.await())
            assertEquals(listOf(id), dismissed)
            assertTrue(gate.pendingQueue.value.isEmpty())
        }

    @Test
    fun `the default wait is 45 seconds`() =
        runTest {
            val gate = gate(SafetyMode.ASK_FIRST)
            val waiting = async { gate.evaluate("tap", "tap", SOURCE_PC_MCP, ActionRisk.WRITE_DEVICE_OR_UI) }
            runCurrent()
            advanceTimeBy(44_000)
            runCurrent()
            assertEquals(1, gate.pendingQueue.value.size)
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(GateDecision.Denied("Denied or timed out by user."), waiting.await())
        }

    @Test
    fun `a blocked foreground app denies before the mode, except app settings`() =
        runTest {
            val gate = gate(SafetyMode.FULL_AUTO, foreground = "com.x8bit.bitwarden")
            assertEquals(
                GateDecision.Denied("Blocked while sensitive app (com.x8bit.bitwarden) is in foreground."),
                gate.evaluate("read", "read", SOURCE_PC_MCP, ActionRisk.READ),
            )
            assertEquals(
                GateDecision.Denied("Blocked while sensitive app (com.x8bit.bitwarden) is in foreground."),
                gate.evaluate("shell", "shell", SOURCE_PC_MCP, ActionRisk.ELEVATED_SHELL),
            )
            assertEquals(
                GateDecision.Allowed,
                gate.evaluate("setting", "setting", SOURCE_ASSISTANT, ActionRisk.WRITE_APP_SETTING),
            )
            assertTrue(gate.pendingQueue.value.isEmpty())
        }

    @Test
    fun `a blocked target package denies when the foreground app is not blocked`() =
        runTest {
            val gate = gate(SafetyMode.FULL_AUTO, foreground = "com.example.notes")
            assertEquals(
                GateDecision.Denied("Blocked while sensitive app (com.paypal.android.p2pmobile) is targeted."),
                gate.evaluate(
                    "open",
                    "open",
                    SOURCE_PC_MCP,
                    ActionRisk.WRITE_DEVICE_OR_UI,
                    targetPackageOverride = "com.paypal.android.p2pmobile",
                ),
            )
        }

    @Test
    fun `read only still allows an app setting while a sensitive app is in front`() =
        runTest {
            val gate = gate(SafetyMode.READ_ONLY, foreground = "com.ing.mobile")
            assertEquals(
                GateDecision.Allowed,
                gate.evaluate("setting", "setting", SOURCE_ASSISTANT, ActionRisk.WRITE_APP_SETTING),
            )
            assertEquals(
                GateDecision.Denied("Blocked while sensitive app (com.ing.mobile) is in foreground."),
                gate.evaluate("tap", "tap", SOURCE_PC_MCP, ActionRisk.WRITE_DEVICE_OR_UI),
            )
        }

    @Test
    fun `disabled approval notifications deny without waiting`() =
        runTest {
            var notified = false
            val gate =
                gate(
                    SafetyMode.ASK_FIRST,
                    onNotify = { _, _ -> notified = true },
                    canRequestApproval = { false },
                )
            assertEquals(
                GateDecision.Denied("Safety approval notifications are disabled."),
                gate.evaluate("tap", "tap", SOURCE_PC_MCP, ActionRisk.WRITE_DEVICE_OR_UI),
            )
            assertFalse(notified)
            assertTrue(gate.pendingQueue.value.isEmpty())
        }

    @Test
    fun `ask first with the app in front queues when notifications are off and times out`() =
        runTest {
            var notified = false
            val gate =
                SafetyGateManager(
                    settings = InMemorySafetySettings(SafetyMode.ASK_FIRST),
                    onNotifyApprovalNeeded = { _, _ -> notified = true },
                    canRequestApproval = { false },
                    appUiInForeground = { true },
                )
            val waiting =
                async {
                    gate.evaluate("tap", "tap", SOURCE_PC_MCP, ActionRisk.WRITE_DEVICE_OR_UI, timeoutMs = 1_000)
                }
            runCurrent()
            assertEquals(1, gate.pendingQueue.value.size)
            assertFalse(notified)
            advanceTimeBy(1_000)
            assertEquals(GateDecision.Denied("Denied or timed out by user."), waiting.await())
            assertTrue(gate.pendingQueue.value.isEmpty())
        }

    @Test
    fun `cancelling an ask first call removes it and dismisses the notification`() =
        runTest {
            val dismissed = mutableListOf<String>()
            val gate = gate(SafetyMode.ASK_FIRST, onApprovalDismissed = { dismissed += it })
            val job = launch { gate.evaluate("tap", "tap", SOURCE_PC_MCP, ActionRisk.WRITE_DEVICE_OR_UI) }
            runCurrent()
            val id = gate.pendingQueue.value.single().id
            job.cancel()
            runCurrent()
            assertTrue(gate.pendingQueue.value.isEmpty())
            assertEquals(listOf(id), dismissed)
        }

    @Test
    fun `resolve of an unknown id does nothing`() {
        val gate = gate(SafetyMode.ASK_FIRST)
        gate.resolve("missing", allow = true)
        assertTrue(gate.pendingQueue.value.isEmpty())
    }

    @Test
    fun `evaluate uses the hydrated read when the flow still has the default`() =
        runTest {
            val gate = SafetyGateManager(StaleUntilHydratedSettings())
            assertEquals(
                GateDecision.Denied("Blocked by READ_ONLY safety mode."),
                gate.evaluate("tap", "tap", SOURCE_PC_MCP, ActionRisk.WRITE_DEVICE_OR_UI),
            )
            assertTrue(gate.pendingQueue.value.isEmpty())
        }

    @Test
    fun `a throwing approval notification still clears the queue`() =
        runTest {
            val gate = gate(SafetyMode.ASK_FIRST, onNotify = { _, _ -> error("notifications revoked") })
            val decision =
                runCatching {
                    gate.evaluate("tap", "tap", SOURCE_PC_MCP, ActionRisk.WRITE_DEVICE_OR_UI)
                }
            assertTrue(decision.isFailure)
            assertTrue(gate.pendingQueue.value.isEmpty())
        }

    @Test
    fun `the mode is read on each call`() =
        runTest {
            val settings = InMemorySafetySettings(initialMode = SafetyMode.READ_ONLY)
            val gate = SafetyGateManager(settings)
            assertEquals(
                GateDecision.Denied("Blocked by READ_ONLY safety mode."),
                gate.evaluate("tap", "tap", SOURCE_PC_MCP, ActionRisk.WRITE_DEVICE_OR_UI),
            )
            settings.setSafetyMode(SafetyMode.FULL_AUTO)
            assertEquals(
                GateDecision.Allowed,
                gate.evaluate("tap", "tap", SOURCE_PC_MCP, ActionRisk.WRITE_DEVICE_OR_UI),
            )
        }

    @Test
    fun `manifest declares the approval receiver not exported`() {
        val file =
            listOf(
                File("src/main/AndroidManifest.xml"),
                File("app/src/main/AndroidManifest.xml"),
            ).first { it.isFile }
        val text = file.readText()
        val receiver =
            Regex(
                """<receiver\s+android:name="\.core\.safety\.SafetyApprovalReceiver"\s+android:exported="false"\s*/>""",
            )
        assertTrue(receiver.containsMatchIn(text)) { text }
    }

    private fun gate(
        mode: SafetyMode,
        foreground: String? = null,
        onNotify: (PendingApproval, Long) -> Unit = { _, _ -> },
        onApprovalDismissed: (String) -> Unit = {},
        canRequestApproval: () -> Boolean = { true },
    ): SafetyGateManager =
        SafetyGateManager(
            settings = InMemorySafetySettings(initialMode = mode),
            getForegroundPackage = { foreground },
            onNotifyApprovalNeeded = onNotify,
            onApprovalDismissed = onApprovalDismissed,
            canRequestApproval = canRequestApproval,
        )
}

/** Flow still shows the unhydrated default; the suspend read has the persisted mode. */
private class StaleUntilHydratedSettings : SafetySettingsProvider {
    override val safetyMode: StateFlow<SafetyMode> = MutableStateFlow(SafetyMode.ASK_FIRST)
    override val blockedPackages: StateFlow<Set<String>> = MutableStateFlow(DEFAULT_BLOCKED_PACKAGES)

    override suspend fun readSafetyState(): Pair<SafetyMode, Set<String>> =
        SafetyMode.READ_ONLY to DEFAULT_BLOCKED_PACKAGES
}
