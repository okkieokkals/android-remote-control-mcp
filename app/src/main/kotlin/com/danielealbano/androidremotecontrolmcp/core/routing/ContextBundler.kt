package com.danielealbano.androidremotecontrolmcp.core.routing

import com.danielealbano.androidremotecontrolmcp.core.safety.SafetySettingsProvider
import javax.inject.Inject

/**
 * Reads the screen, UI tree, foreground package, and clipboard into a [PushBundle].
 *
 * A disabled accessibility service still produces a bundle: screenshot and tree stay null and a note
 * is stored on [PushBundle.screenTreeText]. A foreground package on the blocked-app list is not
 * captured. Clipboard and screenshot failures become null. Nothing here is logged with its contents.
 */
interface ScreenSnapshotSource {
    fun isAccessibilityEnabled(): Boolean

    fun foregroundPackage(): String?

    suspend fun screenshotJpegBase64(): String?

    fun compactUiTree(): String?
}

fun interface ClipboardSource {
    fun readText(): String?
}

sealed interface ContextCapture {
    data class Ready(
        val bundle: PushBundle,
    ) : ContextCapture

    data class Blocked(
        val packageName: String,
    ) : ContextCapture
}

private const val MAX_TREE_CHARS: Int = 24_000
private const val MAX_CLIP_CHARS: Int = 8_000
private const val MAX_PROMPT_CHARS: Int = 8_000

class ContextBundler
    @Inject
    constructor(
        private val screen: ScreenSnapshotSource,
        private val clipboard: ClipboardSource,
        private val safetySettings: SafetySettingsProvider,
        private val logger: PushLogger,
    ) {
        /**
         * Foreground package when it is on the blocked list.
         * Does not read the screenshot, the UI tree, or the clipboard.
         */
        suspend fun blockedPackageOrNull(actionId: String): String? {
            val blockedPackages = safetySettings.readSafetyState().second
            val foreground = runCatching { screen.foregroundPackage() }.getOrNull()
            if (foreground != null && foreground in blockedPackages) {
                logger.info("blocked foreground=$foreground action=$actionId; not capturing")
                return foreground
            }
            return null
        }

        /**
         * Share-sheet context: foreground package and an accessibility note.
         * Does not capture the screen or the device clipboard. The shared text and images are attached
         * by the caller.
         */
        suspend fun shareShell(actionId: String): ContextCapture {
            blockedPackageOrNull(actionId)?.let { return ContextCapture.Blocked(it) }
            val accessibilityOn = runCatching { screen.isAccessibilityEnabled() }.getOrDefault(false)
            val foreground = runCatching { screen.foregroundPackage() }.getOrNull()
            if (!accessibilityOn) {
                logger.info("accessibility service not enabled; share without screen action=$actionId")
            }
            val note = if (accessibilityOn) null else "note:accessibility service is not enabled"
            return ContextCapture.Ready(
                PushBundle(
                    actionId = actionId,
                    foregroundApp = foreground,
                    screenTreeText = note,
                    screenshotBase64Jpeg = null,
                    clipboardText = null,
                    userPrompt = null,
                ),
            )
        }

        /**
         * Returns [ContextCapture.Blocked] before any screenshot, tree, or clipboard read when the
         * foreground package is on the blocked list.
         */
        suspend fun capture(
            actionId: String,
            userPrompt: String?,
        ): ContextCapture {
            blockedPackageOrNull(actionId)?.let { return ContextCapture.Blocked(it) }

            val accessibilityOn = runCatching { screen.isAccessibilityEnabled() }.getOrDefault(false)
            val foreground = runCatching { screen.foregroundPackage() }.getOrNull()
            if (!accessibilityOn) {
                logger.info("accessibility service not enabled; partial bundle action=$actionId")
            }

            val screenshot =
                if (accessibilityOn) {
                    runCatching { screen.screenshotJpegBase64() }.getOrNull()
                } else {
                    null
                }
            val tree =
                if (accessibilityOn) {
                    runCatching { screen.compactUiTree() }.getOrNull()
                } else {
                    null
                }
            val clip =
                runCatching { clipboard.readText() }
                    .getOrNull()
                    ?.take(MAX_CLIP_CHARS)

            val notes = mutableListOf<String>()
            if (!accessibilityOn) notes += "note:accessibility service is not enabled"
            if (accessibilityOn && screenshot == null) notes += "note:screenshot unavailable"
            if (accessibilityOn && tree == null) notes += "note:ui tree unavailable"
            val treeText = mergeTree(notes, tree, MAX_TREE_CHARS)

            logger.info(
                "bundle action=$actionId fg=${foreground ?: "-"} a11y=$accessibilityOn " +
                    "shotChars=${screenshot?.length ?: 0} treeChars=${treeText?.length ?: 0} " +
                    "clipChars=${clip?.length ?: 0}",
            )
            return ContextCapture.Ready(
                PushBundle(
                    actionId = actionId,
                    foregroundApp = foreground,
                    screenTreeText = treeText,
                    screenshotBase64Jpeg = screenshot,
                    clipboardText = clip,
                    userPrompt = userPrompt?.take(MAX_PROMPT_CHARS),
                ),
            )
        }
    }

/** Notes first, then the compact tree. Oversized text is cut and marked. */
internal fun mergeTree(
    notes: List<String>,
    tree: String?,
    maxChars: Int,
): String? {
    val body =
        buildString {
            notes.forEach { appendLine(it) }
            if (!tree.isNullOrEmpty()) append(tree)
        }.trimEnd()
    if (body.isEmpty()) return null
    if (body.length <= maxChars) return body
    val marker = "\nnote:truncated"
    val keep = (maxChars - marker.length).coerceAtLeast(0)
    return body.take(keep) + marker
}
