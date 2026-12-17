package com.danielealbano.androidremotecontrolmcp.core.routing

import android.view.accessibility.AccessibilityWindowInfo
import com.danielealbano.androidremotecontrolmcp.services.accessibility.AccessibilityServiceProvider
import com.danielealbano.androidremotecontrolmcp.services.accessibility.AccessibilityTreeLock
import com.danielealbano.androidremotecontrolmcp.services.accessibility.AccessibilityTreeParser
import com.danielealbano.androidremotecontrolmcp.services.accessibility.CompactTreeFormatter
import com.danielealbano.androidremotecontrolmcp.services.accessibility.MultiWindowResult
import com.danielealbano.androidremotecontrolmcp.services.accessibility.WindowData
import com.danielealbano.androidremotecontrolmcp.services.screencapture.ScreenCaptureProvider
import javax.inject.Inject

/** Longest edge of a pushed screenshot. Width is capped near 720 px; quality is 70. */
internal const val PUSH_SCREENSHOT_MAX_WIDTH: Int = 720
internal const val PUSH_SCREENSHOT_MAX_HEIGHT: Int = 1280
internal const val PUSH_SCREENSHOT_QUALITY: Int = 70

/**
 * Screenshot and compact UI tree from the running [com.danielealbano.androidremotecontrolmcp.services.accessibility.McpAccessibilityService].
 *
 * Uses the same capture and tree helpers as the MCP screen tools. The read holds [AccessibilityTreeLock]
 * so it does not tear a concurrent tool traversal, and it does not replace the MCP node cache.
 */
class AccessibilityScreenSource
    @Inject
    constructor(
        private val accessibility: AccessibilityServiceProvider,
        private val screenCapture: ScreenCaptureProvider,
        private val treeParser: AccessibilityTreeParser,
        private val formatter: CompactTreeFormatter,
    ) : ScreenSnapshotSource {
        override fun isAccessibilityEnabled(): Boolean = accessibility.isReady()

        override fun foregroundPackage(): String? {
            if (!accessibility.isReady()) return null
            accessibility.getCurrentPackageName()?.let { return it }
            val root = accessibility.getRootNode() ?: return null
            return try {
                root.packageName?.toString()
            } finally {
                @Suppress("DEPRECATION")
                root.recycle()
            }
        }

        override suspend fun screenshotJpegBase64(): String? {
            if (!accessibility.isReady()) return null
            val captured =
                screenCapture.captureScreenshot(
                    quality = PUSH_SCREENSHOT_QUALITY,
                    maxWidth = PUSH_SCREENSHOT_MAX_WIDTH,
                    maxHeight = PUSH_SCREENSHOT_MAX_HEIGHT,
                )
            return captured.getOrNull()?.data
        }

        override fun compactUiTree(): String? {
            if (!accessibility.isReady()) return null
            return runCatching {
                synchronized(AccessibilityTreeLock.monitor) { readCompactTreeLocked() }
            }.getOrNull()
        }

        @Suppress("LongMethod")
        private fun readCompactTreeLocked(): String? {
            val windows = accessibility.getAccessibilityWindows()
            if (windows.isNotEmpty()) {
                try {
                    val currentPackage = accessibility.getCurrentPackageName()
                    val currentActivity = accessibility.getCurrentActivityName()
                    val parsed = mutableListOf<WindowData>()
                    for (window in windows) {
                        val root = window.root ?: continue
                        try {
                            root.refresh()
                            val packageName = root.packageName?.toString()
                            val tree = treeParser.parseTree(root, "root_w${window.id}", nodeMap = null)
                            val activityName =
                                if (
                                    window.isFocused &&
                                    window.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
                                    packageName == currentPackage
                                ) {
                                    currentActivity
                                } else {
                                    null
                                }
                            parsed +=
                                WindowData(
                                    windowId = window.id,
                                    windowType = AccessibilityTreeParser.mapWindowType(window.type),
                                    packageName = packageName,
                                    title = window.title?.toString(),
                                    activityName = activityName,
                                    layer = window.layer,
                                    focused = window.isFocused,
                                    tree = tree,
                                )
                        } finally {
                            @Suppress("DEPRECATION")
                            root.recycle()
                        }
                    }
                    if (parsed.isEmpty()) return null
                    return formatter.formatMultiWindow(
                        MultiWindowResult(windows = parsed, degraded = false),
                        accessibility.getScreenInfo(),
                    )
                } finally {
                    for (window in windows) {
                        @Suppress("DEPRECATION")
                        window.recycle()
                    }
                }
            }

            val root = accessibility.getRootNode() ?: return null
            return try {
                root.refresh()
                val tree = treeParser.parseTree(root)
                formatter.formatMultiWindow(
                    MultiWindowResult(
                        windows =
                            listOf(
                                WindowData(
                                    windowId = root.windowId,
                                    windowType = "application",
                                    packageName = root.packageName?.toString(),
                                    activityName = accessibility.getCurrentActivityName(),
                                    focused = true,
                                    tree = tree,
                                ),
                            ),
                        degraded = true,
                    ),
                    accessibility.getScreenInfo(),
                )
            } finally {
                @Suppress("DEPRECATION")
                root.recycle()
            }
        }
    }
