package bot.yoo.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import bot.yoo.app.MainActivity
import bot.yoo.app.ui.DotOrb
import bot.yoo.app.ui.YooColors
import bot.yoo.app.voice.Assistant
import kotlin.math.abs

/**
 * The small floating yoo.bot orb that sits over other apps.
 * Tap: wake / rest / stop talking. Long press: open yoo.bot. Drag: move it; it snaps to the side.
 */
class OrbOverlay(private val context: Context) {

    private val wm = context.getSystemService(WindowManager::class.java)
    private val density = context.resources.displayMetrics.density
    private val sizePx = (68 * density).toInt()
    private val marginPx = (6 * density).toInt()
    private var view: ComposeView? = null
    private var owner: OverlayOwner? = null

    private val params = WindowManager.LayoutParams(
        sizePx, sizePx,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        val dm = context.resources.displayMetrics
        x = dm.widthPixels - sizePx - marginPx
        y = (dm.heightPixels * 0.55f).toInt()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (view != null) return
        val o = OverlayOwner().also { it.start() }
        val v = ComposeView(context).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setViewTreeViewModelStoreOwner(o)
            setContent { FloatingOrb() }
            setOnTouchListener(DragTouch())
        }
        wm.addView(v, params)
        view = v
        owner = o
    }

    fun hide() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
        owner?.stop()
        owner = null
    }

    private fun openApp() {
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        }
    }

    private fun snapToSide(v: View) {
        val w = context.resources.displayMetrics.widthPixels
        params.x = if (params.x + sizePx / 2 < w / 2) marginPx else w - sizePx - marginPx
        runCatching { wm.updateViewLayout(v, params) }
    }

    private inner class DragTouch : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false
        private var longPressed = false
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private val longPress = Runnable {
            longPressed = true
            view?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            openApp()
        }

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = params.x; startY = params.y
                    dragging = false; longPressed = false
                    v.postDelayed(longPress, 600)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) {
                        dragging = true
                        v.removeCallbacks(longPress)
                    }
                    if (dragging) {
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        runCatching { wm.updateViewLayout(v, params) }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    v.removeCallbacks(longPress)
                    if (dragging) {
                        snapToSide(v)
                    } else if (!longPressed) {
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        Assistant.onOrbTap()
                    }
                }
                MotionEvent.ACTION_CANCEL -> v.removeCallbacks(longPress)
            }
            return true
        }
    }
}

@Composable
private fun FloatingOrb() {
    val status = Assistant.status
    val resting = Assistant.mode == Assistant.Mode.Sleeping && status == Assistant.Status.Idle
    val ring = when (status) {
        Assistant.Status.Listening -> YooColors.Cyan
        Assistant.Status.Thinking -> YooColors.Violet
        Assistant.Status.Speaking -> YooColors.Blue
        Assistant.Status.Working -> Color(0xFFFFC857)
        Assistant.Status.Idle -> if (resting) Color.White.copy(alpha = 0.18f) else YooColors.Blue.copy(alpha = 0.55f)
    }
    Box(
        Modifier
            .fillMaxSize()
            .padding(3.dp)
            .clip(CircleShape)
            .background(Color(0xEB070A14))
            .border(2.dp, ring, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        DotOrb(
            modifier = Modifier.fillMaxSize().alpha(if (resting) 0.45f else 1f),
            level = Assistant.level,
            active = status != Assistant.Status.Idle,
            dots = 120,
        )
    }
}

/** Gives the overlay's ComposeView the lifecycle that Compose needs outside an Activity. */
private class OverlayOwner : SavedStateRegistryOwner, ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this)
    private val controller = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    fun start() {
        controller.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun stop() {
        registry.currentState = Lifecycle.State.DESTROYED
        store.clear()
    }
}
