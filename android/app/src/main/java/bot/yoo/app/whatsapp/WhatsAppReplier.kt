package bot.yoo.app.whatsapp

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle

/** Sends a reply through the Reply button that WhatsApp puts in its own notification. */
object WhatsAppReplier {
    fun send(context: Context, incoming: PendingReplies.Incoming, text: String): Boolean {
        val action = incoming.replyAction ?: return false
        val inputs = action.remoteInputs ?: return false
        if (inputs.isEmpty()) return false
        val results = Bundle()
        inputs.forEach { results.putCharSequence(it.resultKey, text) }
        val fill = Intent()
        RemoteInput.addResultsToIntent(inputs, fill, results)
        return try {
            action.actionIntent.send(context, 0, fill)
            true
        } catch (e: PendingIntent.CanceledException) {
            false
        }
    }
}
