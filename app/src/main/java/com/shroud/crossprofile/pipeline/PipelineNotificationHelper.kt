package com.shroud.crossprofile.pipeline

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.shroud.crossprofile.CrossProfileApp
import com.shroud.crossprofile.MainActivity
import com.shroud.crossprofile.R

/**
 * Renders the dynamic Material 3 Expressive multi-dot progress notification for CrossProfile.
 * Each of the 8 dots represents one real stage of the identification pipeline:
 * 0: Capture screenshot
 * 1: Detect platform
 * 2: AI Call 1 (Name / Celebrity extraction)
 * 3: Open Brave Search
 * 4: Full-page scraping
 * 5: AI Call 2 (Username identification)
 * 6: Validate destination
 * 7: Launch profile / Multi-Results bubble
 */
object PipelineNotificationHelper {

    const val NOTIFICATION_ID = 4103
    private const val TOTAL_STEPS = 8

    private val DOT_IDS = intArrayOf(
        R.id.dot_0,
        R.id.dot_1,
        R.id.dot_2,
        R.id.dot_3,
        R.id.dot_4,
        R.id.dot_5,
        R.id.dot_6,
        R.id.dot_7
    )

    fun showStep(
        context: Context,
        activeStepIndex: Int, // 0..7
        title: String,
        detail: String,
        badgeText: String = "${(activeStepIndex + 1).coerceIn(1, TOTAL_STEPS)} / $TOTAL_STEPS",
        ongoing: Boolean = true,
        failed: Boolean = false,
        allComplete: Boolean = false,
        customContentIntent: PendingIntent? = null
    ) {
        val views = RemoteViews(context.packageName, R.layout.notification_pipeline_progress).apply {
            setTextViewText(R.id.notif_title, title)
            setTextViewText(R.id.notif_detail, detail)
            setTextViewText(R.id.notif_step_badge, badgeText)

            for (i in DOT_IDS.indices) {
                val res = when {
                    allComplete -> R.drawable.notif_dot_done
                    failed && i == activeStepIndex.coerceIn(0, TOTAL_STEPS - 1) -> R.drawable.notif_dot_error
                    i < activeStepIndex -> R.drawable.notif_dot_done
                    i == activeStepIndex -> R.drawable.notif_dot_active
                    else -> R.drawable.notif_dot_pending
                }
                setImageViewResource(DOT_IDS[i], res)
            }
        }

        val pi = customContentIntent ?: PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_NAVIGATE_TO, MainActivity.ROUTE_PROCESSING)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(context, CrossProfileApp.CHANNEL_PIPELINE)
            .setSmallIcon(R.drawable.ic_qs_crossprofile)
            .setContentTitle(title)
            .setContentText(detail)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(views)
            .setCustomBigContentView(views)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setPriority(if (failed) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_LOW)
            .setColor(0xFF5235CC.toInt())
            .setContentIntent(pi)

        if (ongoing) {
            val cancelIntent = Intent(context, PipelineCancelReceiver::class.java).apply {
                action = PipelineCancelReceiver.ACTION_CANCEL_PIPELINE
            }
            val cancelPi = PendingIntent.getBroadcast(
                context,
                4199,
                cancelIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelPi)
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        }
    }
}
