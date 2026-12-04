package bot.yoo.app.whatsapp

import android.app.Notification
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import java.util.concurrent.atomic.AtomicInteger

/** Incoming messages that yoo.bot can reply to, kept in memory. */
object PendingReplies {

    data class Incoming(
        val id: Int,
        val app: String,
        val sender: String,
        val text: String,
        val replyAction: Notification.Action?,
        val time: Long = System.currentTimeMillis(),
    )

    private val nextId = AtomicInteger(1)
    private val items = LinkedHashMap<Int, Incoming>()
    private val _incoming = MutableSharedFlow<Incoming>(extraBufferCapacity = 16)
    val incoming: SharedFlow<Incoming> = _incoming

    @Synchronized
    fun add(app: String, sender: String, text: String, replyAction: Notification.Action?): Incoming {
        val item = Incoming(nextId.getAndIncrement(), app, sender, text, replyAction)
        items[item.id] = item
        while (items.size > 30) items.remove(items.keys.first())
        _incoming.tryEmit(item)
        return item
    }

    @Synchronized
    fun get(id: Int): Incoming? = items[id]

    @Synchronized
    fun remove(id: Int) {
        items.remove(id)
    }
}
