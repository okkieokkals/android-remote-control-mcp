package com.danielealbano.androidremotecontrolmcp.core.safety

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Approval cards")
class ApprovalCardStateTest {
    @Test
    fun `a pending approval maps onto a card and the choice selects allow or deny`() {
        val approval =
            PendingApproval(
                id = "approval-1",
                title = "Change Phone Setting",
                summary = "Set Android system.screen_brightness = 25",
                source = SOURCE_ASSISTANT,
                risk = ActionRisk.WRITE_DEVICE_OR_UI,
                createdAtMs = 1_000L,
                timeoutMs = 45_000L,
            )
        val card = approval.toCardState(nowMs = 11_000L)
        assertEquals(approval.id, card.id)
        assertEquals(approval.title, card.title)
        assertEquals(approval.summary, card.summary)
        assertEquals(SOURCE_ASSISTANT, card.source)
        assertEquals(ActionRisk.WRITE_DEVICE_OR_UI, card.risk)
        assertEquals(35_000L, card.remainingMs)
        assertFalse(card.timedOut)
        assertTrue(ApprovalChoice.ALLOW.allows())
        assertFalse(ApprovalChoice.DENY.allows())

        val expired = approval.toCardState(nowMs = 46_000L)
        assertEquals(0L, expired.remainingMs)
        assertTrue(expired.timedOut)
    }
}
