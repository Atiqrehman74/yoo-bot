package bot.yoo.app.whatsapp

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import bot.yoo.app.MainActivity
import bot.yoo.app.R

object Notifier {
    const val CHANNEL_REPLIES = "replies"
    const val EXTRA_REPLY_ID = "bot.yoo.app.REPLY_ID"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_REPLIES, "Voice replies", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Lets you reply to messages by voice"
            }
        )
    }

    /** "Reply to Ahmed by voice" notification that opens yoo.bot's reply flow. */
    fun showReplyPrompt(context: Context, incoming: PendingReplies.Incoming) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        val open = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_REPLY_ID, incoming.id)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pi = PendingIntent.getActivity(
            context, incoming.id, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_REPLIES)
            .setSmallIcon(R.drawable.ic_yoo_logo)
            .setContentTitle("${incoming.sender}")
            .setContentText(incoming.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(incoming.text))
            .setSubText("Tap to reply by voice")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(10_000 + incoming.id, n)
        } catch (e: SecurityException) {
            // Notification permission was removed; ignore.
        }
    }

    fun cancel(context: Context, id: Int) {
        NotificationManagerCompat.from(context).cancel(10_000 + id)
    }
}
