package bot.yoo.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import bot.yoo.app.whatsapp.Notifier

/**
 * Android doesn't let apps turn the microphone on by themselves after a restart,
 * so we post a notification the user can tap to turn always-on back on.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (Prefs.alwaysOn(context)) Notifier.showRestartPrompt(context)
    }
}
