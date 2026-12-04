package bot.yoo.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import bot.yoo.app.auth.AuthRepository
import bot.yoo.app.voice.YooService
import bot.yoo.app.ui.HomeScreen
import bot.yoo.app.ui.LoginScreen
import bot.yoo.app.ui.SettingsScreen
import bot.yoo.app.ui.YooTheme
import bot.yoo.app.whatsapp.Notifier

class MainActivity : ComponentActivity() {

    /** Set when the user taps a "Reply by voice" notification. */
    private val replyId = mutableStateOf<Int?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        replyId.value = intent.replyId()
        setContent {
            YooTheme { YooRoot(replyId) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.replyId()?.let { replyId.value = it }
    }

    override fun onResume() {
        super.onResume()
        AppState.foreground = true
        // Always-on was turned on before (e.g. the phone restarted): start it again while we're on screen.
        val micOk = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (AuthRepository.currentUser != null && Prefs.alwaysOn(this) && !YooService.running && micOk) {
            YooService.start(this)
        }
        Notifier.cancelRestartPrompt(this)
    }

    override fun onPause() {
        AppState.foreground = false
        super.onPause()
    }

    private fun Intent?.replyId(): Int? =
        this?.getIntExtra(Notifier.EXTRA_REPLY_ID, -1)?.takeIf { it > 0 }
}

private enum class Screen { Login, Home, Settings }

@Composable
private fun YooRoot(replyId: MutableState<Int?>) {
    var screen by rememberSaveable {
        mutableStateOf(if (AuthRepository.currentUser != null) Screen.Home else Screen.Login)
    }
    when (screen) {
        Screen.Login -> LoginScreen(onSignedIn = { screen = Screen.Home })
        Screen.Home -> HomeScreen(replyId = replyId, onOpenSettings = { screen = Screen.Settings })
        Screen.Settings -> SettingsScreen(
            onBack = { screen = Screen.Home },
            onSignedOut = { screen = Screen.Login },
        )
    }
}
