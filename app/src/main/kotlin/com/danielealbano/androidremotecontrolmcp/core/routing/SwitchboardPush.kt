package com.danielealbano.androidremotecontrolmcp.core.routing

import com.danielealbano.androidremotecontrolmcp.core.settings.DEFAULT_CLOUD_API_URL
import com.danielealbano.androidremotecontrolmcp.core.settings.DEFAULT_CLOUD_MODEL
import com.danielealbano.androidremotecontrolmcp.core.settings.DEFAULT_TARGET_CLOUD
import com.danielealbano.androidremotecontrolmcp.core.settings.DEFAULT_TARGET_PC
import com.danielealbano.androidremotecontrolmcp.core.settings.SwitchboardSettings
import com.danielealbano.androidremotecontrolmcp.core.settings.SwitchboardSettingsRepository
import com.danielealbano.androidremotecontrolmcp.core.triggers.TriggerEffects
import com.danielealbano.androidremotecontrolmcp.di.SwitchboardScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Built-in push actions the registry runs. Share-sheet pushes call [SwitchboardPush] directly. */
interface ScreenPush {
    suspend fun pushBuiltIn(
        actionId: String,
        prompt: String?,
        target: String?,
    )
}

private const val MAX_SHARE_IMAGES: Int = 4
private const val TOAST_SENT_PC: String = "Sent to PC"
private const val TOAST_SENT_CLOUD: String = "Sent to cloud"
private const val TOAST_FAILED: String = "Push failed"
private const val TOAST_PC_UNREACHABLE: String = "PC unreachable"
private const val TOAST_NO_KEY: String = "No cloud API key"
private const val TOAST_BLOCKED: String = "Blocked app, nothing sent"

/**
 * Builds a bundle and runs [DualLaneDispatcher] off the caller's thread when asked to enqueue.
 *
 * [pushBuiltIn] is called from [com.danielealbano.androidremotecontrolmcp.core.triggers.ActionRegistry],
 * which already runs on [SwitchboardScope], so [com.danielealbano.androidremotecontrolmcp.core.triggers.ShortcutTriggerActivity]
 * can finish immediately. Logs use [SWITCHBOARD_PUSH_TAG] and never include tokens or captured text.
 */
@Singleton
class SwitchboardPush
    @Inject
    constructor(
        private val bundler: ContextBundler,
        private val dispatcher: DualLaneDispatcher,
        private val settings: SwitchboardSettingsRepository,
        private val effects: TriggerEffects,
        private val logger: PushLogger,
        @SwitchboardScope private val scope: CoroutineScope,
    ) : ScreenPush {
        override suspend fun pushBuiltIn(
            actionId: String,
            prompt: String?,
            target: String?,
        ) {
            runCatching { pushCaptured(actionId, prompt, target) }
                .onFailure { error -> reportCrash(error) }
        }

        /** Network work for a share-sheet payload. Safe to call and then finish the activity. */
        fun enqueueShare(
            text: String?,
            imageJpegBase64: List<String>,
        ) {
            val images = imageJpegBase64.filter { it.isNotBlank() }
            if (text.isNullOrBlank() && images.isEmpty()) return
            scope.launch {
                runCatching { pushShare(text, images) }
                    .onFailure { error -> reportCrash(error) }
            }
        }

        private suspend fun pushCaptured(
            actionId: String,
            prompt: String?,
            target: String?,
        ) {
            when (val captured = bundler.capture(actionId, prompt)) {
                is ContextCapture.Blocked -> {
                    logger.warn("route=none status=- elapsedMs=0 error=blocked_foreground pkg=${captured.packageName}")
                    effects.report(
                        "push $actionId blocked",
                        warn = true,
                        toastMessage = TOAST_BLOCKED,
                    )
                }

                is ContextCapture.Ready -> {
                    dispatchAndReport(
                        captured.bundle,
                        target?.takeIf { it.isNotBlank() },
                    )
                }
            }
        }

        private suspend fun pushShare(
            text: String?,
            images: List<String>,
        ) {
            val kept = images.take(MAX_SHARE_IMAGES)
            if (images.size > kept.size) {
                logger.info("share images kept=${kept.size} dropped=${images.size - kept.size}")
            }
            when (val shell = bundler.shareShell(SHARE_SHEET_ACTION_ID)) {
                is ContextCapture.Blocked -> {
                    logger.warn("route=none status=- elapsedMs=0 error=blocked_foreground pkg=${shell.packageName}")
                    effects.report("share blocked", warn = true, toastMessage = TOAST_BLOCKED)
                }

                is ContextCapture.Ready -> {
                    val batches = if (kept.isEmpty()) listOf<String?>(null) else kept.map { it }
                    val started = System.nanoTime()
                    var last: DispatchResult? = null
                    batches.forEachIndexed { index, image ->
                        val prompt =
                            buildString {
                                if (!text.isNullOrBlank() && index == 0) append(text)
                                if (kept.size > 1) {
                                    if (isNotEmpty()) append('\n')
                                    append("Shared image ${index + 1} of ${kept.size}")
                                }
                            }.ifBlank { null }
                        val bundle =
                            shell.bundle.copy(
                                screenshotBase64Jpeg = image,
                                userPrompt = prompt,
                            )
                        last = dispatchOnly(bundle, forceLane = null)
                    }
                    val elapsedMs = (System.nanoTime() - started) / 1_000_000L
                    last?.let { report(SHARE_SHEET_ACTION_ID, it, elapsedMs) }
                }
            }
        }

        private suspend fun dispatchAndReport(
            bundle: PushBundle,
            forceLane: String?,
        ) {
            val started = System.nanoTime()
            val result = dispatchOnly(bundle, forceLane)
            val elapsedMs = (System.nanoTime() - started) / 1_000_000L
            report(bundle.actionId, result, elapsedMs)
        }

        private suspend fun dispatchOnly(
            bundle: PushBundle,
            forceLane: String?,
        ): DispatchResult {
            val snapshot = settings.readSnapshot()
            val lane = resolveForceLane(forceLane, snapshot.defaultTarget)
            return dispatcher.pushBundle(bundle, snapshot.toRoutingConfig(), lane)
        }

        private fun report(
            actionId: String,
            result: DispatchResult,
            elapsedMs: Long,
        ) {
            when (result) {
                is DispatchResult.DeliveredToPc -> {
                    logger.info("route=pc status=${result.httpStatus} elapsedMs=$elapsedMs action=$actionId")
                    effects.report("push $actionId route=pc", toastMessage = TOAST_SENT_PC)
                }

                is DispatchResult.CloudResponse -> {
                    logger.info("route=cloud status=${result.httpStatus} elapsedMs=$elapsedMs action=$actionId")
                    effects.report("push $actionId route=cloud", toastMessage = TOAST_SENT_CLOUD)
                }

                is DispatchResult.Error -> {
                    logger.warn(
                        "route=${result.route ?: "-"} status=${result.httpStatus ?: "-"} " +
                            "elapsedMs=$elapsedMs action=$actionId error=${result.message}",
                    )
                    effects.report(
                        "push $actionId failed",
                        warn = true,
                        toastMessage = toastFor(result),
                    )
                }
            }
        }

        private fun reportCrash(error: Throwable) {
            logger.warn("route=- status=- elapsedMs=0 error=${error.javaClass.simpleName}")
            effects.report("push failed", warn = true, toastMessage = TOAST_FAILED)
        }
    }

private fun toastFor(error: DispatchResult.Error): String =
    when {
        error.message.contains("no cloud API key") -> TOAST_NO_KEY
        error.message.contains("unreachable") -> TOAST_PC_UNREACHABLE
        error.httpStatus != null -> "Push failed (HTTP ${error.httpStatus})"
        else -> TOAST_FAILED
    }

/** Explicit lane wins. auto and blank stay null so the dispatcher keeps its probe-then-cloud path. */
internal fun resolveForceLane(
    explicit: String?,
    defaultTarget: String,
): String? {
    val requested = explicit?.takeIf { it.isNotBlank() }
    if (requested != null) return requested
    return when (defaultTarget) {
        DEFAULT_TARGET_PC, DEFAULT_TARGET_CLOUD -> defaultTarget
        else -> null
    }
}

internal fun SwitchboardSettings.toRoutingConfig(): RoutingConfig =
    RoutingConfig(
        pcEndpointUrl = pcEndpointUrl,
        pcBearerToken = pcBearerToken,
        cloudApiBaseUrl = cloudApiUrl.ifBlank { DEFAULT_CLOUD_API_URL },
        cloudApiKey = cloudApiKey,
        cloudModel = cloudModel.ifBlank { DEFAULT_CLOUD_MODEL },
    )
