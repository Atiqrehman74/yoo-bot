package bot.yoo.app

import android.content.Context

/** Simple on-device settings. */
object Prefs {
    private const val FILE = "yoo_prefs"
    private const val KEY_READ_WHATSAPP = "read_whatsapp"
    private const val KEY_SPEAK_IN_BACKGROUND = "speak_in_background"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun readWhatsApp(context: Context): Boolean = prefs(context).getBoolean(KEY_READ_WHATSAPP, true)
    fun setReadWhatsApp(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_READ_WHATSAPP, value).apply()

    fun speakInBackground(context: Context): Boolean = prefs(context).getBoolean(KEY_SPEAK_IN_BACKGROUND, true)
    fun setSpeakInBackground(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_SPEAK_IN_BACKGROUND, value).apply()
}
