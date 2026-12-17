package com.danielealbano.androidremotecontrolmcp.core.routing

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.danielealbano.androidremotecontrolmcp.core.settings.SwitchboardSettingsRepository
import com.danielealbano.androidremotecontrolmcp.core.triggers.TriggerEffects
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@DisplayName("ContextBundler")
class ContextBundlerTest {
    @TempDir
    lateinit var tempDir: File

    @Test
    fun `a disabled accessibility service still bundles clipboard and a note`() =
        runTest(UnconfinedTestDispatcher()) {
            val screen = FakeScreen(enabled = false, pkg = null)
            val clipboard = FakeClipboard("copied")
            val bundler = bundler(screen, clipboard, blocked = emptySet())

            val captured = bundler.capture("push_screen_to_pc", "summarize")

            val ready = captured as ContextCapture.Ready
            assertEquals(0, screen.shots)
            assertEquals(0, screen.trees)
            assertEquals(1, clipboard.reads)
            assertNull(ready.bundle.screenshotBase64Jpeg)
            assertTrue(ready.bundle.screenTreeText!!.contains("accessibility service is not enabled"))
            assertEquals("copied", ready.bundle.clipboardText)
            assertEquals("summarize", ready.bundle.userPrompt)
            assertTrue(logs().none { it.contains("copied") })
        }

    @Test
    fun `an enabled service fills screenshot tree package and clipboard`() =
        runTest(UnconfinedTestDispatcher()) {
            val screen = FakeScreen()
            val bundler = bundler(screen, FakeClipboard("copied"), blocked = emptySet())

            val ready = bundler.capture("custom_prompt_push", null) as ContextCapture.Ready

            assertEquals(1, screen.shots)
            assertEquals(1, screen.trees)
            assertEquals("com.example.app", ready.bundle.foregroundApp)
            assertEquals("jpeg-bytes", ready.bundle.screenshotBase64Jpeg)
            assertEquals("compact-tree", ready.bundle.screenTreeText)
            assertEquals("copied", ready.bundle.clipboardText)
        }

    @Test
    fun `a blocked foreground app is not captured or read`() =
        runTest(UnconfinedTestDispatcher()) {
            val screen = FakeScreen(pkg = "com.example.bank")
            val clipboard = FakeClipboard("secret-clip")
            val bundler = bundler(screen, clipboard, blocked = setOf("com.example.bank"))

            val captured = bundler.capture("push_screen_to_pc", "summarize")

            assertTrue(captured is ContextCapture.Blocked)
            assertEquals("com.example.bank", (captured as ContextCapture.Blocked).packageName)
            assertEquals(0, screen.shots)
            assertEquals(0, screen.trees)
            assertEquals(0, clipboard.reads)
        }

    @Test
    fun `clipboard and screenshot failures stay null and do not throw`() =
        runTest(UnconfinedTestDispatcher()) {
            val screen = FakeScreen(shot = null, tree = null, failShot = true)
            val bundler = bundler(screen, FakeClipboard(throwOnRead = true), blocked = emptySet())

            val ready = bundler.capture("push_clipboard_to_pc", "x") as ContextCapture.Ready

            assertNull(ready.bundle.screenshotBase64Jpeg)
            assertNull(ready.bundle.clipboardText)
            val treeText = checkNotNull(ready.bundle.screenTreeText)
            assertTrue(treeText.contains("screenshot unavailable"))
            assertTrue(treeText.contains("ui tree unavailable"))
        }

    @Test
    fun `share shell does not read the screen or the clipboard`() =
        runTest(UnconfinedTestDispatcher()) {
            val screen = FakeScreen(enabled = false)
            val clipboard = FakeClipboard("secret-clip")
            val bundler = bundler(screen, clipboard, blocked = emptySet())

            val ready = bundler.shareShell("share_sheet") as ContextCapture.Ready

            assertEquals(0, screen.shots)
            assertEquals(0, screen.trees)
            assertEquals(0, clipboard.reads)
            assertNull(ready.bundle.screenshotBase64Jpeg)
            assertTrue(ready.bundle.screenTreeText!!.contains("accessibility service is not enabled"))
        }

    @Test
    fun `mergeTree keeps notes and marks truncation`() {
        val merged = checkNotNull(mergeTree(listOf("note:one"), "abcdefghijklmnop", maxChars = 20))
        assertTrue(merged.startsWith("note:"))
        assertTrue(merged.endsWith("note:truncated"))
        assertEquals(20, merged.length)
    }

    @Test
    fun `inSampleSizeForWidth steps down by powers of two`() {
        assertEquals(1, inSampleSizeForWidth(720, 720))
        assertEquals(1, inSampleSizeForWidth(1000, 720))
        assertEquals(4, inSampleSizeForWidth(4000, 720))
        assertEquals(1, inSampleSizeForWidth(0, 720))
    }

    @Test
    fun `redactPushLog removes bearer tokens and key prefixes`() {
        val line = redactPushLog("Authorization Bearer super-secret-token and xai-abcdef123456 " + "z".repeat(400))
        assertFalse(line.contains("super-secret-token"))
        assertFalse(line.contains("xai-abcdef123456"))
        assertTrue(line.contains("Bearer [redacted]"))
        assertTrue(line.contains("[redacted]"))
        assertTrue(line.length <= 300)
    }

    @Test
    fun `a blocked push is not sent and the log omits secrets`() =
        runTest(UnconfinedTestDispatcher()) {
            val screen = FakeScreen(pkg = "com.example.bank")
            val clipboard = FakeClipboard("clipboard-secret-value")
            val logger = RecordingLogger()
            val repo = repository("blocked-push")
            repo.setBlockedPackages(setOf("com.example.bank"))
            repo.setPcBearerToken("super-secret-token")
            repo.setCloudApiKey("xai-super-secret-key")
            repo.setPcEndpointUrl("http://127.0.0.1:8787/ingest")
            val engine = MockEngine { error("should not send") }
            val client = HttpClient(engine) { install(HttpTimeout) }
            val effects = RecordingEffects()
            val push =
                SwitchboardPush(
                    bundler = ContextBundler(screen, clipboard, repo, logger),
                    dispatcher = DualLaneDispatcher(client),
                    settings = repo,
                    effects = effects,
                    logger = logger,
                    scope = backgroundScope,
                )

            push.pushBuiltIn("push_screen_to_pc", "summarize", "pc")

            client.close()
            assertEquals(0, engine.requestHistory.size)
            assertEquals(0, screen.shots)
            assertEquals(0, clipboard.reads)
            assertEquals(listOf("Blocked app, nothing sent"), effects.toasts)
            val text = logger.lines.joinToString("\n")
            assertFalse(text.contains("super-secret-token"))
            assertFalse(text.contains("xai-super-secret-key"))
            assertFalse(text.contains("clipboard-secret-value"))
            assertFalse(text.contains("summarize"))
        }

    private var recordedLogs = RecordingLogger()
    private var repoSeq = 0

    private fun logs(): List<String> = recordedLogs.lines

    private suspend fun TestScope.bundler(
        screen: FakeScreen,
        clipboard: FakeClipboard,
        blocked: Set<String>,
    ): ContextBundler {
        recordedLogs = RecordingLogger()
        val repo = repository("bundle")
        repo.setBlockedPackages(blocked)
        return ContextBundler(screen, clipboard, repo, recordedLogs)
    }

    private fun TestScope.repository(name: String): SwitchboardSettingsRepository {
        val store =
            PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { File(tempDir, "$name-${repoSeq++}.preferences_pb") },
            )
        return SwitchboardSettingsRepository(store, backgroundScope)
    }
}

private class FakeScreen(
    var enabled: Boolean = true,
    var pkg: String? = "com.example.app",
    var shot: String? = "jpeg-bytes",
    var tree: String? = "compact-tree",
    var failShot: Boolean = false,
) : ScreenSnapshotSource {
    var shots: Int = 0
    var trees: Int = 0

    override fun isAccessibilityEnabled(): Boolean = enabled

    override fun foregroundPackage(): String? = pkg

    override suspend fun screenshotJpegBase64(): String? {
        shots += 1
        if (failShot) error("screenshot failed")
        return shot
    }

    override fun compactUiTree(): String? {
        trees += 1
        return tree
    }
}

private class FakeClipboard(
    private val text: String? = null,
    private val throwOnRead: Boolean = false,
) : ClipboardSource {
    var reads: Int = 0

    override fun readText(): String? {
        reads += 1
        if (throwOnRead) error("clipboard denied")
        return text
    }
}

private class RecordingLogger : PushLogger {
    val lines = mutableListOf<String>()

    override fun info(message: String) {
        lines += message
    }

    override fun warn(message: String) {
        lines += message
    }
}

private class RecordingEffects : TriggerEffects {
    val toasts = mutableListOf<String>()

    override fun report(
        message: String,
        warn: Boolean,
        toastMessage: String?,
    ) {
        toasts += toastMessage ?: message
    }

    override fun refreshSafetyTile() = Unit
}
