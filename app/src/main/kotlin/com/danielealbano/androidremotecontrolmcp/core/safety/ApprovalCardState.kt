package com.danielealbano.androidremotecontrolmcp.core.safety

/** What the in-app approval card shows for one [PendingApproval]. */
data class ApprovalCardState(
    val id: String,
    val title: String,
    val summary: String,
    val source: String,
    val risk: ActionRisk,
    val remainingMs: Long,
    val timedOut: Boolean,
)

/** Allow and Deny on the card. Both call [SafetyGateManager.resolve]. */
enum class ApprovalChoice {
    ALLOW,
    DENY,
}

fun ApprovalChoice.allows(): Boolean = this == ApprovalChoice.ALLOW

/** Remaining time uses the approval's own timeout, which defaults to 45 seconds. */
fun PendingApproval.toCardState(nowMs: Long): ApprovalCardState {
    val deadline = createdAtMs + timeoutMs
    val remaining = (deadline - nowMs).coerceAtLeast(0L)
    return ApprovalCardState(
        id = id,
        title = title,
        summary = summary,
        source = source,
        risk = risk,
        remainingMs = remaining,
        timedOut = nowMs >= deadline,
    )
}
