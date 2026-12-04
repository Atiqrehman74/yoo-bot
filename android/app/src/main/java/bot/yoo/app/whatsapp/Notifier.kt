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
    const val CHANNEL_ALWAYS_ON = "always_on"
    const val EXTRA_REPLY_ID = "bot.yoo.app.REPLY_ID"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_REPLIES, "Voice replies", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Lets you reply to messages by voice"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALWAYS_ON, "Always on", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows while yoo.bot is listening for you"
                setShowBadge(false)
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

    /** After a phone restart: "Tap to turn yoo.bot back on". */
    fun showRestartPrompt(context: Context) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(context, 7, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL_ALWAYS_ON)
            .setSmallIcon(R.drawable.ic_yoo_logo)
            .setContentTitle("yoo.bot is off after the restart")
            .setContentText("Tap to turn always-on listening back on")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(RESTART_ID, n)
        } catch (e: SecurityException) {
        }
    }

    fun cancelRestartPrompt(context: Context) {
        NotificationManagerCompat.from(context).cancel(RESTART_ID)
    }

    private const val RESTART_ID = 4243

    fun cancel(context: Context, id: Int) {
        NotificationManagerCompat.from(context).cancel(10_000 + id)
    }
}
