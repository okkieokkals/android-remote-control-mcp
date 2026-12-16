package com.danielealbano.androidremotecontrolmcp.core.safety

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.danielealbano.androidremotecontrolmcp.McpNotificationChannels
import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.utils.PermissionUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Heads-up Allow / Deny notification for one [PendingApproval].
 *
 * The notification times out on its own ([NotificationCompat.Builder.setTimeoutAfter]) so a dead process does not
 * leave a stale prompt. Swiping it away sends the same deny broadcast as the Deny action. Tapping after the process
 * has restarted is a no-op in [SafetyGateManager.resolve].
 */
@Singleton
class SafetyApprovalNotifier
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val requestCodes = ConcurrentHashMap<String, Int>()
        private val nextRequestCode = AtomicInteger(0)

        fun canNotify(): Boolean {
            val manager = NotificationManagerCompat.from(context)
            val importance =
                manager.getNotificationChannel(McpNotificationChannels.SAFETY_APPROVAL_CHANNEL_ID)?.importance
            return PermissionUtils.isNotificationPermissionGranted(context) &&
                manager.areNotificationsEnabled() &&
                importance != null &&
                importance != NotificationManager.IMPORTANCE_NONE
        }

        fun post(
            approval: PendingApproval,
            timeoutMs: Long,
        ) {
            if (!canNotify()) return
            NotificationManagerCompat.from(context).notify(approval.id, NOTIFICATION_ID, build(approval, timeoutMs))
        }

        fun cancel(id: String) {
            NotificationManagerCompat.from(context).cancel(id, NOTIFICATION_ID)
        }

        private fun build(
            approval: PendingApproval,
            timeoutMs: Long,
        ): Notification {
            val deny = decisionIntent(approval.id, allow = false)
            return NotificationCompat
                .Builder(context, McpNotificationChannels.SAFETY_APPROVAL_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_safety_approval)
                .setContentTitle(approval.title)
                .setContentText(approval.summary)
                .setStyle(NotificationCompat.BigTextStyle().bigText(approval.summary))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setOngoing(true)
                .setTimeoutAfter(timeoutMs)
                .setDeleteIntent(deny)
                .setAutoCancel(false)
                .addAction(action(approval.id, allow = true))
                .addAction(action(approval.id, allow = false))
                .build()
        }

        private fun action(
            id: String,
            allow: Boolean,
        ): NotificationCompat.Action {
            val label = context.getString(if (allow) R.string.safety_approval_allow else R.string.safety_approval_deny)
            return NotificationCompat.Action
                .Builder(R.drawable.ic_safety_approval, label, decisionIntent(id, allow))
                .setAuthenticationRequired(true)
                .build()
        }

        private fun decisionIntent(
            id: String,
            allow: Boolean,
        ): PendingIntent {
            val intent =
                Intent(context, SafetyApprovalReceiver::class.java)
                    .putExtra(SafetyApprovalIntents.EXTRA_APPROVAL_ID, id)
                    .putExtra(SafetyApprovalIntents.EXTRA_ALLOW, allow)
            return PendingIntent.getBroadcast(
                context,
                requestCode(id, allow),
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

        private fun requestCode(
            id: String,
            allow: Boolean,
        ): Int = requestCodes.computeIfAbsent("$id:$allow") { nextRequestCode.incrementAndGet() }

        private companion object {
            const val NOTIFICATION_ID = 0
        }
    }
