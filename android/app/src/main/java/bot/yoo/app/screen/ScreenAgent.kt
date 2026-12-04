package bot.yoo.app.screen

import android.content.Context
import bot.yoo.app.actions.PhoneActions
import org.json.JSONObject

/** Carries out one step the AI chose for a screen task. */
object ScreenAgent {
    const val MAX_STEPS = 20

    /** Runs [step] and returns a short result for the task history. */
    fun perform(svc: YooAccessibility, step: JSONObject, screen: YooAccessibility.Screen, context: Context): String {
        val type = step.optString("type")
        val node = screen.nodes.getOrNull(step.optInt("id", -1))
        return when (type) {
            "tap" -> when {
                node == null -> "failed: there is no element ${step.opt("id")}"
                !node.refresh() -> "failed: that element is gone, look at the screen again"
                svc.tap(node) -> "ok"
                else -> "failed"
            }
            "type" -> when {
                node == null -> "failed: there is no element ${step.opt("id")}"
                node.isPassword -> "refused: yoo.bot never types into password fields"
                !node.refresh() -> "failed: that field is gone, look at the screen again"
                svc.type(node, step.optString("text")) -> "ok"
                else -> "failed: could not type there"
            }
            "enter" -> if (svc.pressEnter()) "ok" else "failed: no focused field (tap the search or send button instead)"
            "scroll" -> if (svc.scroll(node, step.optString("direction", "down"))) "ok" else "failed"
            "back", "home", "recents", "notifications", "quick_settings" -> if (svc.global(type)) "ok" else "failed"
            "open_app" -> PhoneActions.execute(
                context,
                JSONObject().put("type", "open_app").put("name", step.optString("name")),
            )?.let { "failed: $it" } ?: "ok"
            "wait" -> "ok"
            else -> "failed: unknown step \"$type\""
        }
    }

    fun describe(step: JSONObject): String {
        val copy = JSONObject(step.toString())
        copy.remove("say")
        return copy.toString().take(200)
    }
}
