package bot.yoo.app

import android.content.Context

/** Simple on-device settings. */
object Prefs {
    private const val FILE = "yoo_prefs"
    private const val KEY_READ_WHATSAPP = "read_whatsapp"
    private const val KEY_SPEAK_IN_BACKGROUND = "speak_in_background"
    private const val KEY_ADDRESS = "address"
    private const val KEY_ALWAYS_ON = "always_on"
    private const val KEY_FLOATING_ORB = "floating_orb"

    /** How yoo.bot addresses the user. */
    const val ADDRESS_SIR = "sir"
    const val ADDRESS_MADAM = "madam"
    const val ADDRESS_NAME = "name"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun readWhatsApp(context: Context): Boolean = prefs(context).getBoolean(KEY_READ_WHATSAPP, true)
    fun setReadWhatsApp(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_READ_WHATSAPP, value).apply()

    fun speakInBackground(context: Context): Boolean = prefs(context).getBoolean(KEY_SPEAK_IN_BACKGROUND, true)
    fun setSpeakInBackground(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_SPEAK_IN_BACKGROUND, value).apply()

    /** "sir", "madam" or "name". Empty until the user picks one. */
    fun address(context: Context): String = prefs(context).getString(KEY_ADDRESS, "").orEmpty()
    fun setAddress(context: Context, value: String) =
        prefs(context).edit().putString(KEY_ADDRESS, value).apply()

    /** Keep listening in the background until the user says "terminate". */
    fun alwaysOn(context: Context): Boolean = prefs(context).getBoolean(KEY_ALWAYS_ON, false)
    fun setAlwaysOn(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_ALWAYS_ON, value).apply()

    /** Show the small floating orb over other apps while always-on is running. */
    fun floatingOrb(context: Context): Boolean = prefs(context).getBoolean(KEY_FLOATING_ORB, true)
    fun setFloatingOrb(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_FLOATING_ORB, value).apply()
}
