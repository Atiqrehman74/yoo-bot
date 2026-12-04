package bot.yoo.app.whatsapp

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import bot.yoo.app.AppState
import bot.yoo.app.Prefs
import bot.yoo.app.voice.Speaker
import bot.yoo.app.voice.YooService

/**
 * Watches incoming WhatsApp notifications (no screen reading, no WhatsApp API).
 * If yoo.bot is open, the main screen runs the voice-reply flow.
 * If not, it reads the message aloud and posts a "Tap to reply by voice" notification.
 */
class WhatsAppListener : NotificationListenerService() {

    private val seen = LinkedHashMap<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in WHATSAPP_PACKAGES) return
        if (!Prefs.readWhatsApp(this)) return

        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.category == Notification.CATEGORY_CALL) return

        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()

        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        val last = style?.messages?.lastOrNull()
        if (style != null && last != null && last.person == null) return // our own outgoing reply

        val text = (last?.text ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
        if (title.isBlank() || text.isBlank() || isSystemText(title, text)) return

        val sender = if (style?.isGroupConversation == true) {
            val who = last?.person?.name?.toString()
            val group = style.conversationTitle?.toString() ?: title
            if (who.isNullOrBlank()) group else "$who in $group"
        } else {
            last?.person?.name?.toString()?.takeIf { it.isNotBlank() } ?: title
        }

        // WhatsApp re-posts the same message several times; only handle it once.
        val key = "$sender|$text"
        val now = System.currentTimeMillis()
        seen.entries.removeAll { now - it.value > 10 * 60 * 1000 }
        if (seen.containsKey(key)) return
        seen[key] = now

        val replyAction = n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
        val incoming = PendingReplies.add(sbn.packageName, sender, text, replyAction)

        if (!AppState.foreground) {
            // When always-on is running, the assistant reads it out and asks for a reply itself.
            if (!YooService.running && Prefs.speakInBackground(this)) {
                Speaker.init(this)
                Speaker.speak("Message from $sender. $text")
            }
            if (replyAction != null) Notifier.showReplyPrompt(this, incoming)
        }
    }

    private fun isSystemText(title: String, text: String): Boolean {
        val t = text.lowercase()
        return title.equals("WhatsApp", ignoreCase = true) ||
            t.contains("checking for new messages") ||
            Regex("""^\d+ new messages?""").containsMatchIn(t) ||
            Regex("""\d+ messages? from \d+ chats?""").containsMatchIn(t) ||
            t.startsWith("incoming voice call") ||
            t.startsWith("incoming video call") ||
            t.startsWith("missed voice call") ||
            t.startsWith("missed video call") ||
            t.startsWith("ongoing")
    }

    companion object {
        val WHATSAPP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")
    }
}
