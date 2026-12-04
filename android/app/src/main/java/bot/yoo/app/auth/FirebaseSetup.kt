package bot.yoo.app.auth

import android.content.Context
import android.util.Log
import bot.yoo.app.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

/**
 * Starts Firebase from the values in yoo.properties / build secrets,
 * so the app builds even before Firebase is set up.
 */
object FirebaseSetup {
    var ready: Boolean = false
        private set

    fun init(context: Context) {
        try {
            if (FirebaseApp.getApps(context).isNotEmpty()) {
                ready = true
                return
            }
            if (BuildConfig.FIREBASE_API_KEY.isBlank() ||
                BuildConfig.FIREBASE_APP_ID.isBlank() ||
                BuildConfig.FIREBASE_PROJECT_ID.isBlank()
            ) {
                Log.w("yoo", "Firebase is not configured yet (see android/yoo.properties).")
                return
            }
            val options = FirebaseOptions.Builder()
                .setApiKey(BuildConfig.FIREBASE_API_KEY)
                .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                .build()
            FirebaseApp.initializeApp(context, options)
            ready = true
        } catch (e: Exception) {
            Log.e("yoo", "Firebase init failed", e)
            ready = false
        }
    }
}
