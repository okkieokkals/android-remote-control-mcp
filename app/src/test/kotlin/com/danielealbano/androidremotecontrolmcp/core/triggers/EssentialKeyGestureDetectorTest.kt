package com.danielealbano.androidremotecontrolmcp.core.triggers

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.Context
import android.view.KeyEvent
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.danielealbano.androidremotecontrolmcp.core.settings.SwitchboardSettingsRepository
import com.danielealbano.androidremotecontrolmcp.services.accessibility.ESSENTIAL_KEY_ACCESSIBILITY_FLAGS
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@DisplayName("Essential Key gestures")
class EssentialKeyGestureDetectorTest {
    @TempDir
    lateinit var tempDir: File

    @Test
    fun `single double and triple use the multi tap window`() =
        runTest {
            val gestures = mutableListOf<KeyGesture>()
            val detector = detector(gestures)
            tap(detector)
            advanceTimeBy(WINDOW_MS - 1)
            runCurrent()
            assertEquals(emptyList<KeyGesture>(), gestures)
            advanceTimeBy(1)
            runCurrent()
            assertEquals(listOf(KeyGesture.SINGLE), gestures)

            gestures.clear()
            tap(detector)
            tap(detector)
            advanceTimeBy(WINDOW_MS - 1)
            runCurrent()
            assertEquals(emptyList<KeyGesture>(), gestures)
            advanceTimeBy(1)
            runCurrent()
            assertEquals(listOf(KeyGesture.DOUBLE), gestures)

            gestures.clear()
            tap(detector)
            tap(detector)
            tap(detector)
            runCurrent()
            assertEquals(listOf(KeyGesture.TRIPLE), gestures)
            advanceTimeBy(WINDOW_MS)
            runCurrent()
            assertEquals(listOf(KeyGesture.TRIPLE), gestures)
        }

    @Test
    fun `a tap after the window is a new single`() =
        runTest {
            val gestures = mutableListOf<KeyGesture>()
            val detector = detector(gestures)
            tap(detector)
            advanceTimeBy(WINDOW_MS)
            runCurrent()
            tap(detector)
            advanceTimeBy(WINDOW_MS)
            runCurrent()
            assertEquals(listOf(KeyGesture.SINGLE, KeyGesture.SINGLE), gestures)
        }

    @Test
    fun `holding past the long press threshold fires once and the release is not a tap`() =
        runTest {
            val gestures = mutableListOf<KeyGesture>()
            val detector = detector(gestures)
            assertTrue(detector.handleKeyEvent(key(KeyEvent.ACTION_DOWN)))
            runCurrent()
            assertTrue(detector.handleKeyEvent(key(KeyEvent.ACTION_DOWN)))
            advanceTimeBy(LONG_MS - 1)
            runCurrent()
            assertEquals(emptyList<KeyGesture>(), gestures)
            advanceTimeBy(1)
            runCurrent()
            assertEquals(listOf(KeyGesture.LONG_PRESS), gestures)
            assertTrue(detector.handleKeyEvent(key(KeyEvent.ACTION_UP)))
            advanceTimeBy(WINDOW_MS)
            runCurrent()
            assertEquals(listOf(KeyGesture.LONG_PRESS), gestures)
        }

    @Test
    fun `a release before the long press threshold is a tap`() =
        runTest {
            val gestures = mutableListOf<KeyGesture>()
            val detector = detector(gestures)
            assertTrue(detector.handleKeyEvent(key(KeyEvent.ACTION_DOWN)))
            runCurrent()
            advanceTimeBy(LONG_MS - 1)
            runCurrent()
            assertTrue(detector.handleKeyEvent(key(KeyEvent.ACTION_UP)))
            runCurrent()
            advanceTimeBy(WINDOW_MS)
            runCurrent()
            assertEquals(listOf(KeyGesture.SINGLE), gestures)
        }

    @Test
    fun `disabled locked and other keys do not fire or get consumed`() =
        runTest {
            var enabled = false
            var locked = false
            val gestures = mutableListOf<KeyGesture>()
            val detector =
                detector(
                    gestures = gestures,
                    enabled = { enabled },
                    locked = { locked },
                    ignoreWhenLocked = { true },
                )
            assertFalse(detector.handleKeyEvent(key(KeyEvent.ACTION_DOWN)))
            assertFalse(detector.handleKeyEvent(key(KeyEvent.ACTION_UP)))
            advanceTimeBy(LONG_MS + WINDOW_MS)
            runCurrent()
            assertEquals(emptyList<KeyGesture>(), gestures)

            enabled = true
            locked = true
            assertFalse(detector.handleKeyEvent(key(KeyEvent.ACTION_DOWN)))
            assertFalse(detector.handleKeyEvent(key(KeyEvent.ACTION_UP)))
            advanceTimeBy(WINDOW_MS)
            runCurrent()
            assertEquals(emptyList<KeyGesture>(), gestures)

            locked = false
            assertFalse(detector.handleKeyEvent(key(KeyEvent.ACTION_DOWN, keyCode = KeyEvent.KEYCODE_VOLUME_UP)))
            assertFalse(detector.handleKeyEvent(key(KeyEvent.ACTION_DOWN, scanCode = 249)))
            assertFalse(
                detector.handleKeyEvent(
                    key(KeyEvent.ACTION_DOWN, keyCode = KeyEvent.KEYCODE_BACK, scanCode = ESSENTIAL_SCAN),
                ),
            )
            tap(detector)
            advanceTimeBy(WINDOW_MS)
            runCurrent()
            assertEquals(listOf(KeyGesture.SINGLE), gestures)
        }

    @Test
    fun `ignore when locked off still reports the gesture on the lock screen`() =
        runTest {
            val gestures = mutableListOf<KeyGesture>()
            val detector = detector(gestures, locked = { true }, ignoreWhenLocked = { false })
            tap(detector)
            advanceTimeBy(WINDOW_MS)
            runCurrent()
            assertEquals(listOf(KeyGesture.SINGLE), gestures)
        }

    @Test
    fun `locking during the tap window drops the pending gesture`() =
        runTest {
            var locked = false
            val gestures = mutableListOf<KeyGesture>()
            val detector = detector(gestures, locked = { locked }, ignoreWhenLocked = { true })
            tap(detector)
            locked = true
            advanceTimeBy(WINDOW_MS)
            runCurrent()
            assertEquals(emptyList<KeyGesture>(), gestures)
        }

    @Test
    fun `turning the feature off cancels a pending tap`() =
        runTest {
            var enabled = true
            val gestures = mutableListOf<KeyGesture>()
            val detector = detector(gestures, enabled = { enabled })
            tap(detector)
            enabled = false
            assertFalse(detector.handleKeyEvent(key(KeyEvent.ACTION_DOWN, keyCode = KeyEvent.KEYCODE_VOLUME_UP)))
            advanceTimeBy(WINDOW_MS)
            runCurrent()
            assertEquals(emptyList<KeyGesture>(), gestures)
        }

    @Test
    fun `a double press dispatches the essential double slot and logs the mapped action`() =
        runTest {
            val store =
                PreferenceDataStoreFactory.create(
                    scope = backgroundScope,
                    produceFile = { File(tempDir, "bridge.preferences_pb") },
                )
            val settings = SwitchboardSettingsRepository(store, backgroundScope)
            settings.setEssentialKeyEnabled(true)
            settings.settings.first { it.essentialKeyEnabled }
            val slots = mutableListOf<String>()
            val lines = mutableListOf<String>()
            val bridge =
                EssentialKeyBridge.attach(
                    context = mockk(relaxed = true),
                    scope = this,
                    settings = settings,
                    dispatcher =
                        object : ActionDispatcher {
                            override fun dispatch(
                                actionId: String,
                                extraPrompt: String?,
                                targetOverride: String?,
                            ) = Unit

                            override fun dispatchMappedSlot(
                                slot: String,
                                extraPrompt: String?,
                                targetOverride: String?,
                            ) {
                                slots += slot
                            }
                        },
                    deviceLocked = { false },
                    log = { lines += it },
                )
            assertTrue(bridge.handle(key(KeyEvent.ACTION_DOWN)))
            runCurrent()
            assertTrue(bridge.handle(key(KeyEvent.ACTION_UP)))
            runCurrent()
            assertTrue(bridge.handle(key(KeyEvent.ACTION_DOWN)))
            runCurrent()
            assertTrue(bridge.handle(key(KeyEvent.ACTION_UP)))
            runCurrent()
            advanceTimeBy(WINDOW_MS)
            advanceUntilIdle()
            assertEquals(listOf(TriggerSlot.ESSENTIAL_DOUBLE), slots)
            assertEquals(listOf("gesture=DOUBLE action=open_control_assistant"), lines)
            assertFalse(lines.single().contains("Bearer"))
        }

    @Test
    fun `gesture names map onto the four essential slots`() {
        assertEquals(TriggerSlot.ESSENTIAL_SINGLE, KeyGesture.SINGLE.essentialSlot())
        assertEquals(TriggerSlot.ESSENTIAL_DOUBLE, KeyGesture.DOUBLE.essentialSlot())
        assertEquals(TriggerSlot.ESSENTIAL_TRIPLE, KeyGesture.TRIPLE.essentialSlot())
        assertEquals(TriggerSlot.ESSENTIAL_LONG, KeyGesture.LONG_PRESS.essentialSlot())
        assertEquals(
            "gesture=LONG_PRESS action=custom_prompt_push",
            essentialKeyLogLine(KeyGesture.LONG_PRESS, "custom_prompt_push"),
        )
        assertEquals("gesture=SINGLE action=push_screen", essentialKeyLogLine(KeyGesture.SINGLE, "push_\nscreen"))
        assertEquals("gesture=SINGLE action=none", essentialKeyLogLine(KeyGesture.SINGLE, ""))
    }

    @Test
    fun `keyguardLocked follows KeyguardManager`() {
        val km = mockk<KeyguardManager>()
        val context = mockk<Context>()
        every { km.isKeyguardLocked } returns true
        every { context.getSystemService(Context.KEYGUARD_SERVICE) } returns km
        assertTrue(keyguardLocked(context))
        every { km.isKeyguardLocked } returns false
        assertFalse(keyguardLocked(context))
        every { context.getSystemService(Context.KEYGUARD_SERVICE) } returns null
        assertFalse(keyguardLocked(context))
    }

    @Test
    fun `accessibility flags keep the existing set and request key filtering`() {
        val flags = ESSENTIAL_KEY_ACCESSIBILITY_FLAGS
        assertTrue(flags and AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS != 0)
        assertTrue(flags and AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS != 0)
        assertTrue(flags and AccessibilityServiceInfo.FLAG_INPUT_METHOD_EDITOR != 0)
        assertTrue(flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS != 0)
        val xml =
            listOf(
                File("src/main/res/xml/accessibility_service_config.xml"),
                File("app/src/main/res/xml/accessibility_service_config.xml"),
            ).first { it.isFile }.readText()
        assertTrue(xml.contains("flagRequestFilterKeyEvents"))
        assertTrue(xml.contains("canRequestFilterKeyEvents=\"true\""))
        assertTrue(xml.contains("flagReportViewIds"))
        assertTrue(xml.contains("flagRetrieveInteractiveWindows"))
        assertTrue(xml.contains("flagInputMethodEditor"))
        assertTrue(xml.contains("canPerformGestures=\"true\""))
        assertTrue(xml.contains("canTakeScreenshot=\"true\""))
    }

    private fun TestScope.detector(
        gestures: MutableList<KeyGesture>,
        enabled: () -> Boolean = { true },
        locked: () -> Boolean = { false },
        ignoreWhenLocked: () -> Boolean = { true },
    ): EssentialKeyGestureDetector =
        EssentialKeyGestureDetector(
            context = mockk(relaxed = true),
            scope = this,
            isEnabled = enabled,
            ignoreWhenLocked = ignoreWhenLocked,
            onGesture = { gestures += it },
            multiTapWindowMs = WINDOW_MS,
            longPressThresholdMs = LONG_MS,
            deviceLocked = locked,
        )

    private fun TestScope.tap(detector: EssentialKeyGestureDetector) {
        assertTrue(detector.handleKeyEvent(key(KeyEvent.ACTION_DOWN)))
        runCurrent()
        assertTrue(detector.handleKeyEvent(key(KeyEvent.ACTION_UP)))
        runCurrent()
    }

    @Test
    fun `repeat, canceled, and an up without a down do not fire a tap`() =
        runTest {
            val gestures = mutableListOf<KeyGesture>()
            val detector = detector(gestures)
            assertTrue(detector.handleKeyEvent(key(KeyEvent.ACTION_UP)))
            assertTrue(detector.handleKeyEvent(key(KeyEvent.ACTION_DOWN, repeatCount = 2)))
            advanceTimeBy(WINDOW_MS)
            runCurrent()
            assertEquals(emptyList<KeyGesture>(), gestures)

            assertTrue(detector.handleKeyEvent(key(KeyEvent.ACTION_DOWN)))
            assertTrue(detector.handleKeyEvent(key(KeyEvent.ACTION_DOWN, repeatCount = 1)))
            assertTrue(detector.handleKeyEvent(key(KeyEvent.ACTION_UP, flags = KeyEvent.FLAG_CANCELED)))
            advanceTimeBy(WINDOW_MS)
            runCurrent()
            assertEquals(emptyList<KeyGesture>(), gestures)

            tap(detector)
            advanceTimeBy(WINDOW_MS)
            runCurrent()
            assertEquals(listOf(KeyGesture.SINGLE), gestures)
        }

    private fun key(
        action: Int,
        keyCode: Int = KeyEvent.KEYCODE_UNKNOWN,
        scanCode: Int = ESSENTIAL_SCAN,
        repeatCount: Int = 0,
        flags: Int = 0,
    ): KeyEvent {
        val event = mockk<KeyEvent>()
        every { event.action } returns action
        every { event.keyCode } returns keyCode
        every { event.scanCode } returns scanCode
        every { event.repeatCount } returns repeatCount
        every { event.flags } returns flags
        return event
    }

    private companion object {
        const val WINDOW_MS: Long = 320L
        const val LONG_MS: Long = 550L
        const val ESSENTIAL_SCAN: Int = 250
    }
}
