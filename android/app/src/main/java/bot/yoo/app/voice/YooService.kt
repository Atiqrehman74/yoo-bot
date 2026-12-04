package bot.yoo.app.voice

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import bot.yoo.app.MainActivity
import bot.yoo.app.Prefs
import bot.yoo.app.R
import bot.yoo.app.overlay.OrbOverlay
import bot.yoo.app.whatsapp.Notifier

/**
 * Keeps yoo.bot listening in the background ("always on").
 * Shows a small notification and, if allowed, the floating orb over other apps.
 */
class YooService : Service() {

    private var overlay: OrbOverlay? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Assistant.init(this)
        val started = try {
            val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(Assistant.Mode.Active), type)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Android didn't allow always-on to start", e)
            false
        }
        if (!started) {
            stopSelf()
            return
        }
        running = true
        Assistant.onModeChanged = { updateNotification(it) }
        refreshOverlay()
        Assistant.startAlwaysOn()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!running) return START_NOT_STICKY
        when (intent?.action) {
            ACTION_SLEEP -> Assistant.sleep()
            ACTION_WAKE -> Assistant.wake()
            ACTION_ORB -> refreshOverlay()
            ACTION_STOP -> {
                Prefs.setAlwaysOn(this, false)
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        val wasRunning = running
        running = false
        Assistant.onModeChanged = null
        overlay?.hide()
        overlay = null
        if (wasRunning) Assistant.stopAlwaysOn()
        super.onDestroy()
    }

    private fun refreshOverlay() {
        val want = Prefs.floatingOrb(this) && Settings.canDrawOverlays(this)
        if (want && overlay == null) {
            overlay = runCatching { OrbOverlay(this).also { it.show() } }
                .onFailure { Log.w(TAG, "floating orb failed", it) }
                .getOrNull()
        } else if (!want && overlay != null) {
            overlay?.hide()
            overlay = null
        }
    }

    private fun updateNotification(mode: Assistant.Mode) {
        if (!running) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        try {
            NotificationManagerCompat.from(this).notify(NOTIF_ID, buildNotification(mode))
        } catch (e: SecurityException) {
        }
    }

    private fun buildNotification(mode: Assistant.Mode): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            flags,
        )
        val resting = mode == Assistant.Mode.Sleeping
        val toggle = PendingIntent.getService(
            this, 1, Intent(this, YooService::class.java).setAction(if (resting) ACTION_WAKE else ACTION_SLEEP), flags,
        )
        val stop = PendingIntent.getService(this, 2, Intent(this, YooService::class.java).setAction(ACTION_STOP), flags)
        return NotificationCompat.Builder(this, Notifier.CHANNEL_ALWAYS_ON)
            .setSmallIcon(R.drawable.ic_yoo_logo)
            .setContentTitle(if (resting) "yoo.bot is resting" else "yoo.bot is listening")
            .setContentText(if (resting) "Say \"hey yoo\" to wake me" else "Say \"terminate\" when you want me to rest")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, if (resting) "Wake up" else "Rest", toggle)
            .addAction(0, "Turn off", stop)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val TAG = "YooService"
        const val NOTIF_ID = 4242
        private const val ACTION_SLEEP = "bot.yoo.app.action.SLEEP"
        private const val ACTION_WAKE = "bot.yoo.app.action.WAKE"
        private const val ACTION_STOP = "bot.yoo.app.action.STOP"
        private const val ACTION_ORB = "bot.yoo.app.action.ORB"

        @Volatile
        var running = false
            private set

        /** Start always-on. Call while yoo.bot is on screen (Android requires it for the microphone). */
        fun start(context: Context) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
            Prefs.setAlwaysOn(context, true)
            if (!running) {
                runCatching { ContextCompat.startForegroundService(context, Intent(context, YooService::class.java)) }
                    .onFailure { Log.w(TAG, "can't start always-on", it) }
            }
        }

        fun stop(context: Context) {
            Prefs.setAlwaysOn(context, false)
            context.stopService(Intent(context, YooService::class.java))
        }

        /** Show or hide the floating orb after a settings change. */
        fun refreshOrb(context: Context) {
            if (running) runCatching { context.startService(Intent(context, YooService::class.java).setAction(ACTION_ORB)) }
        }
    }
}
