package bot.yoo.app.screen

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Lets yoo.bot see and use the screen (tap, type, scroll, back, home) when you ask it to.
 * The user turns this on in Android's Accessibility settings. It only acts during a task
 * the user asked for; it reads nothing on its own.
 */
class YooAccessibility : AccessibilityService() {

    /** What's on screen: a numbered text list for the AI, plus the matching elements. */
    class Screen(val text: String, val nodes: List<AccessibilityNodeInfo>, val app: String)

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun snapshot(): Screen {
        val root = rootInActiveWindow
            ?: windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }?.root
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        val sb = StringBuilder()
        val pkg = root?.packageName?.toString().orEmpty()
        sb.append("App: ").append(appLabel(pkg)).append(" (").append(pkg).append(")\n")
        if (root == null) {
            sb.append("(The screen can't be read right now. It may be the lock screen or loading.)\n")
            return Screen(sb.toString(), nodes, pkg)
        }
        val keyboardUp = windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        if (keyboardUp) sb.append("(The keyboard is open.)\n")
        walk(root, 0, nodes, sb)
        if (nodes.size >= MAX_NODES) sb.append("(More items below. Scroll to see them.)\n")
        return Screen(sb.toString(), nodes, pkg)
    }

    private fun walk(node: AccessibilityNodeInfo, depth: Int, out: MutableList<AccessibilityNodeInfo>, sb: StringBuilder) {
        if (out.size >= MAX_NODES || depth > 40 || !node.isVisibleToUser) return
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val hint = if (Build.VERSION.SDK_INT >= 26) node.hintText?.toString()?.trim().orEmpty() else ""
        val useful = node.isClickable || node.isEditable || node.isScrollable || node.isCheckable ||
            text.isNotEmpty() || desc.isNotEmpty()
        if (useful) {
            val id = out.size
            out += node
            val r = Rect()
            node.getBoundsInScreen(r)
            val kind = node.className?.toString()?.substringAfterLast('.') ?: "View"
            val label = if (node.isPassword) {
                "(password field)"
            } else {
                listOf(text, desc, hint).filter { it.isNotEmpty() }.distinct().joinToString(" | ")
                    .replace('\n', ' ').take(80)
            }
            sb.append('[').append(id).append("] ").append(kind)
            if (label.isNotEmpty()) sb.append(" \"").append(label).append('"')
            val flags = mutableListOf<String>()
            if (node.isClickable) flags += "tap"
            if (node.isEditable) flags += "edit"
            if (node.isScrollable) flags += "scroll"
            if (node.isCheckable) flags += if (node.isChecked) "on" else "off"
            if (node.isSelected) flags += "selected"
            if (!node.isEnabled) flags += "disabled"
            if (flags.isNotEmpty()) sb.append(" {").append(flags.joinToString(",")).append('}')
            sb.append(" @").append(r.centerX()).append(',').append(r.centerY()).append('\n')
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            walk(child, depth + 1, out, sb)
        }
    }

    fun tap(node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        while (n != null && !n.isClickable) n = n.parent
        if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        val r = Rect()
        node.getBoundsInScreen(r)
        return tapAt(r.exactCenterX(), r.exactCenterY())
    }

    private fun tapAt(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 60)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    /** Replace the text of an input field. Never used on password fields. */
    fun type(node: AccessibilityNodeInfo, text: String): Boolean {
        if (node.isPassword) return false
        val target = findEditable(node) ?: return false
        if (target.isPassword) return false
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findEditable(child)?.let { return it }
        }
        var p = node.parent
        while (p != null) {
            if (p.isEditable) return p
            p = p.parent
        }
        return null
    }

    /** Press the keyboard's enter/search key on the focused field. */
    fun pressEnter(): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return focused.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }

    fun scroll(node: AccessibilityNodeInfo?, direction: String): Boolean {
        val forward = direction == "down" || direction == "right"
        var n = node
        while (n != null && !n.isScrollable) n = n.parent
        val target = n ?: findScrollable(rootInActiveWindow)
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        if (target != null && target.performAction(action)) return true
        // Fallback: swipe with a finger gesture.
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        val path = Path()
        when (direction) {
            "up" -> { path.moveTo(w / 2, h * 0.30f); path.lineTo(w / 2, h * 0.75f) }
            "left" -> { path.moveTo(w * 0.20f, h / 2); path.lineTo(w * 0.80f, h / 2) }
            "right" -> { path.moveTo(w * 0.80f, h / 2); path.lineTo(w * 0.20f, h / 2) }
            else -> { path.moveTo(w / 2, h * 0.75f); path.lineTo(w / 2, h * 0.30f) }
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, 350)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private fun findScrollable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isScrollable && node.isVisibleToUser) return node
        for (i in 0 until node.childCount) {
            findScrollable(node.getChild(i))?.let { return it }
        }
        return null
    }

    fun global(name: String): Boolean {
        val action = when (name) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            else -> return false
        }
        return performGlobalAction(action)
    }

    private fun appLabel(pkg: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    companion object {
        const val MAX_NODES = 150

        @Volatile
        var instance: YooAccessibility? = null
            private set

        fun isEnabled(context: Context): Boolean {
            val me = ComponentName(context, YooAccessibility::class.java).flattenToString()
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ).orEmpty()
            return enabled.split(':').any { it.equals(me, ignoreCase = true) }
        }
    }
}
