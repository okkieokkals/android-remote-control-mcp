package com.danielealbano.androidremotecontrolmcp.core.safety

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

object SafetyApprovalIntents {
    const val EXTRA_APPROVAL_ID = "io.github.okkieokkals.switchboard.extra.APPROVAL_ID"
    const val EXTRA_ALLOW = "io.github.okkieokkals.switchboard.extra.ALLOW"
}

/**
 * Allow / Deny actions on the safety-approval notification.
 *
 * Not exported. The manifest entry lives in `switchboard-manifest-additions.xml` until glue merges it; a receiver
 * that is not in the manifest cannot be registered from code in a way that survives process death, so this class
 * does not call [Context.registerReceiver].
 */
@AndroidEntryPoint
class SafetyApprovalReceiver : BroadcastReceiver() {
    @Inject
    lateinit var gate: SafetyGateManager

    @Inject
    lateinit var notifier: SafetyApprovalNotifier

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val id = intent.getStringExtra(SafetyApprovalIntents.EXTRA_APPROVAL_ID) ?: return
        // Missing extra fails closed: treat it as deny.
        val allow = intent.getBooleanExtra(SafetyApprovalIntents.EXTRA_ALLOW, false)
        gate.resolve(id, allow)
        notifier.cancel(id)
    }
}
