package com.danielealbano.androidremotecontrolmcp.core.safety

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Who asked. Shown on the approval card; it does not change the decision. */
const val SOURCE_PC_MCP: String = "PC_MCP"

/** On-phone control assistant. A label only; the gate does not branch on it. */
const val SOURCE_ASSISTANT: String = "ASSISTANT"

/** Default Ask First wait. The in-app card counts down from this unless a call overrides it. */
const val DEFAULT_APPROVAL_TIMEOUT_MS: Long = 45_000L

enum class SafetyMode {
    READ_ONLY,
    ASK_FIRST,
    FULL_AUTO,
    ;

    /** Order the in-app segmented toggle documents. External triggers use [nextRestricted]. */
    fun next(): SafetyMode =
        when (this) {
            READ_ONLY -> ASK_FIRST
            ASK_FIRST -> FULL_AUTO
            FULL_AUTO -> READ_ONLY
        }

    /**
     * Shortcut, Quick Settings, Essential Key, and exported `RUN_ACTION` cycle.
     * Never enters [FULL_AUTO]. [FULL_AUTO] steps down to [READ_ONLY].
     */
    fun nextRestricted(): SafetyMode =
        when (this) {
            READ_ONLY -> ASK_FIRST
            ASK_FIRST, FULL_AUTO -> READ_ONLY
        }

    /** Tile subtitle and the cycle toast. The log line keeps the enum name. */
    fun displayName(): String =
        when (this) {
            READ_ONLY -> "Read-Only"
            ASK_FIRST -> "Ask First"
            FULL_AUTO -> "Full Auto"
        }

    companion object {
        /** Stored as the enum name. Missing or unknown values stay Ask First. */
        fun fromStored(raw: String?): SafetyMode = entries.firstOrNull { it.name == raw } ?: ASK_FIRST
    }
}

enum class ActionRisk { READ, WRITE_APP_SETTING, WRITE_DEVICE_OR_UI, ELEVATED_SHELL }

/**
 * Packages the gate blocks for UI and screen actions.
 *
 * Authenticators, password managers, and payment apps. Settings is absent so a control session can still inspect
 * the system UI. [WRITE_APP_SETTING] is the only risk that may run while one of these is in front.
 */
val DEFAULT_BLOCKED_PACKAGES: Set<String> =
    setOf(
        "com.google.android.apps.authenticator2",
        "com.x8bit.bitwarden",
        "com.ing.mobile",
        "nl.rabomobiel",
        "com.abnamro.nl.mobile.payments",
        "com.bunq.android",
        "com.paypal.android.p2pmobile",
    )

data class PendingApproval(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val summary: String,
    val source: String,
    val risk: ActionRisk,
    val createdAtMs: Long = System.currentTimeMillis(),
    val timeoutMs: Long = DEFAULT_APPROVAL_TIMEOUT_MS,
)

sealed interface GateDecision {
    data object Allowed : GateDecision

    data class Denied(
        val reason: String,
    ) : GateDecision
}

/**
 * Blocks sensitive apps, then enforces [SafetyMode], and suspends Ask First (and elevated shell in Full Auto) until
 * [resolve] or the timeout passed to [evaluate].
 *
 * The wait lives only in memory. If the process dies, the deferred is gone and a later tap is a no-op, which denies
 * the call. [onApprovalDismissed] runs when the wait ends so the notification can be cancelled; the notification's
 * own timeout is a second backstop.
 */
class SafetyGateManager(
    private val settings: SafetySettingsProvider,
    private val getForegroundPackage: () -> String? = { null },
    private val onNotifyApprovalNeeded: (PendingApproval, Long) -> Unit = { _, _ -> },
    private val onApprovalDismissed: (String) -> Unit = {},
    private val canRequestApproval: () -> Boolean = { true },
    private val appUiInForeground: () -> Boolean = { false },
) {
    private val pendingDeferreds = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val _pendingQueue = MutableStateFlow<List<PendingApproval>>(emptyList())
    val pendingQueue: StateFlow<List<PendingApproval>> = _pendingQueue.asStateFlow()

    @Suppress("ReturnCount")
    suspend fun evaluate(
        title: String,
        summary: String,
        source: String,
        risk: ActionRisk,
        timeoutMs: Long = DEFAULT_APPROVAL_TIMEOUT_MS,
        targetPackageOverride: String? = null,
        targetPackages: Collection<String> = emptyList(),
    ): GateDecision {
        val (mode, blocked) = settings.readSafetyState()
        val foreground = blockedPackage(getForegroundPackage(), blocked)
        val target =
            sequence {
                if (!targetPackageOverride.isNullOrBlank()) yield(targetPackageOverride)
                yieldAll(targetPackages)
            }.firstNotNullOfOrNull { blockedPackage(it, blocked) }
        if (risk != ActionRisk.WRITE_APP_SETTING) {
            if (foreground != null) {
                return GateDecision.Denied("Blocked while sensitive app ($foreground) is in foreground.")
            }
            if (target != null) {
                return GateDecision.Denied("Blocked while sensitive app ($target) is targeted.")
            }
        }

        return when (mode) {
            SafetyMode.READ_ONLY -> {
                if (risk == ActionRisk.READ || risk == ActionRisk.WRITE_APP_SETTING) {
                    GateDecision.Allowed
                } else {
                    GateDecision.Denied("Blocked by READ_ONLY safety mode.")
                }
            }

            SafetyMode.FULL_AUTO -> {
                if (risk == ActionRisk.ELEVATED_SHELL) {
                    requestUserApproval(title, summary, source, risk, timeoutMs)
                } else {
                    GateDecision.Allowed
                }
            }

            SafetyMode.ASK_FIRST -> {
                if (risk == ActionRisk.READ) {
                    GateDecision.Allowed
                } else {
                    requestUserApproval(title, summary, source, risk, timeoutMs)
                }
            }
        }
    }

    /** Called by the in-app approval card or [SafetyApprovalReceiver]. Unknown ids are a no-op. */
    fun resolve(
        approvalId: String,
        allow: Boolean,
    ) {
        pendingDeferreds.remove(approvalId)?.complete(allow)
        _pendingQueue.update { queue -> queue.filterNot { it.id == approvalId } }
    }

    private fun blockedPackage(
        candidate: String?,
        blocked: Set<String>,
    ): String? {
        if (candidate.isNullOrBlank()) return null
        return candidate.takeIf { it in blocked }
    }

    private suspend fun requestUserApproval(
        title: String,
        summary: String,
        source: String,
        risk: ActionRisk,
        timeoutMs: Long,
    ): GateDecision {
        val notificationsOn = canRequestApproval()
        val inApp = appUiInForeground()
        if (!notificationsOn && !inApp) {
            return GateDecision.Denied("Safety approval notifications are disabled.")
        }
        val request =
            PendingApproval(
                title = title,
                summary = summary,
                source = source,
                risk = risk,
                timeoutMs = timeoutMs,
            )
        val deferred = CompletableDeferred<Boolean>()
        pendingDeferreds[request.id] = deferred
        _pendingQueue.update { it + request }

        val approved =
            try {
                if (notificationsOn) onNotifyApprovalNeeded(request, timeoutMs)
                withTimeoutOrNull(timeoutMs) { deferred.await() } ?: false
            } finally {
                pendingDeferreds.remove(request.id)
                _pendingQueue.update { queue -> queue.filterNot { it.id == request.id } }
                onApprovalDismissed(request.id)
            }

        return if (approved) GateDecision.Allowed else GateDecision.Denied("Denied or timed out by user.")
    }
}
