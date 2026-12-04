package bot.yoo.app.actions

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Turns the AI's chosen action into a normal Android intent.
 * Everything here is "open the right screen" style: nothing is paid or sent without the user.
 */
object PhoneActions {

    /** Runs the action. Returns a short note if something went wrong, else null. */
    fun execute(context: Context, action: JSONObject): String? {
        val type = action.optString("type")
        val intent: Intent = when (type) {
            "set_alarm" -> Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, action.optInt("hour", 7))
                putExtra(AlarmClock.EXTRA_MINUTES, action.optInt("minute", 0))
                action.str("label")?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) }
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            }

            "set_timer" -> Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, action.optInt("seconds", 60))
                action.str("label")?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) }
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            }

            "call" -> {
                val number = action.str("number") ?: return "I need a phone number to call."
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)))
            }

            "sms" -> {
                val number = action.str("number").orEmpty()
                Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).apply {
                    action.str("text")?.let { putExtra("sms_body", it) }
                }
            }

            "whatsapp" -> {
                val number = action.str("number")?.filter { it.isDigit() }.orEmpty()
                val text = Uri.encode(action.str("text").orEmpty())
                Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$number?text=$text"))
            }

            "open_app" -> {
                val name = action.str("name") ?: return "Which app should I open?"
                findApp(context, name) ?: return "I couldn't find an app called $name."
            }

            "navigate" -> {
                val place = action.str("destination") ?: return "Where to?"
                Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(place)))
                    .takeIf { it.resolveActivity(context.packageManager) != null }
                    ?: Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place)))
            }

            "web_search" -> {
                val q = action.str("query") ?: return "What should I search for?"
                Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q)
                    .takeIf { it.resolveActivity(context.packageManager) != null }
                    ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q)))
            }

            "open_url" -> {
                val url = action.str("url")?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                    ?: return "That link doesn't look right."
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
            }

            "calendar_event" -> Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).apply {
                putExtra(CalendarContract.Events.TITLE, action.str("title") ?: "Event")
                action.str("start")?.let { s -> epoch(s)?.let { putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, it) } }
                action.str("end")?.let { s -> epoch(s)?.let { putExtra(CalendarContract.EXTRA_EVENT_END_TIME, it) } }
                action.str("location")?.let { putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
            }

            "flight_search" -> {
                val q = listOfNotNull(
                    "Flights",
                    action.str("from")?.let { "from $it" },
                    action.str("to")?.let { "to $it" },
                    action.str("date")?.let { "on $it" },
                    action.str("return_date")?.let { "returning $it" },
                ).joinToString(" ")
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/travel/flights?q=" + Uri.encode(q)))
            }

            "hotel_search" -> {
                val b = Uri.parse("https://www.booking.com/searchresults.html").buildUpon()
                    .appendQueryParameter("ss", action.str("city") ?: "")
                action.str("checkin")?.let { b.appendQueryParameter("checkin", it) }
                action.str("checkout")?.let { b.appendQueryParameter("checkout", it) }
                b.appendQueryParameter("group_adults", action.optInt("guests", 1).toString())
                Intent(Intent.ACTION_VIEW, b.build())
            }

            else -> return null
        }
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            null
        } catch (e: ActivityNotFoundException) {
            "I couldn't find an app on your phone for that."
        } catch (e: SecurityException) {
            "Android blocked that action."
        }
    }

    private fun JSONObject.str(key: String): String? =
        optString(key, "").trim().takeIf { it.isNotEmpty() && it != "null" }

    private fun epoch(value: String): Long? = runCatching {
        LocalDateTime.parse(value.take(19)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }.recoverCatching {
        LocalDate.parse(value.take(10)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }.getOrNull()

    private fun findApp(context: Context, name: String): Intent? {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val wanted = name.lowercase().trim()
        val apps = pm.queryIntentActivities(launcher, 0)
        val match = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == wanted }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(wanted) }
            ?: apps.firstOrNull { wanted.contains(it.loadLabel(pm).toString().lowercase()) }
            ?: return null
        return pm.getLaunchIntentForPackage(match.activityInfo.packageName)
    }
}
