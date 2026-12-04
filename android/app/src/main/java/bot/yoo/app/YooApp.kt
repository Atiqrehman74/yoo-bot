package bot.yoo.app

import android.app.Application
import bot.yoo.app.auth.FirebaseSetup
import bot.yoo.app.voice.Assistant
import bot.yoo.app.voice.Speaker
import bot.yoo.app.whatsapp.Notifier

class YooApp : Application() {
    override fun onCreate() {
        super.onCreate()
        FirebaseSetup.init(this)
        Speaker.init(this)
        Notifier.createChannels(this)
        Assistant.init(this)
    }
}

/** Small bits of app-wide state. */
object AppState {
    /** True while the main screen is visible. */
    @Volatile
    var foreground: Boolean = false
}
