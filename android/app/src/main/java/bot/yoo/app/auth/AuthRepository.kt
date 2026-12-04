package bot.yoo.app.auth

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.tasks.await

/** Email + password login with Firebase Auth. Same accounts as the website. */
object AuthRepository {

    class NotConfigured : Exception("Login isn't connected yet. Add your Firebase keys to android/yoo.properties.")

    private fun auth(): FirebaseAuth {
        if (!FirebaseSetup.ready) throw NotConfigured()
        return FirebaseAuth.getInstance()
    }

    val currentUser: FirebaseUser?
        get() = if (FirebaseSetup.ready) FirebaseAuth.getInstance().currentUser else null

    suspend fun signIn(email: String, password: String) {
        auth().signInWithEmailAndPassword(email.trim(), password).await()
    }

    suspend fun signUp(name: String, email: String, password: String) {
        val result = auth().createUserWithEmailAndPassword(email.trim(), password).await()
        val user = result.user ?: return
        if (name.isNotBlank()) {
            val update = UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()
            user.updateProfile(update).await()
        }
        runCatching { user.sendEmailVerification().await() }
    }

    suspend fun resetPassword(email: String) {
        auth().sendPasswordResetEmail(email.trim()).await()
    }

    /** Short-lived token the backend uses to know who is asking. */
    suspend fun idToken(): String? = currentUser?.getIdToken(false)?.await()?.token

    fun signOut() {
        if (FirebaseSetup.ready) FirebaseAuth.getInstance().signOut()
    }

    fun friendly(e: Throwable): String = when (e) {
        is NotConfigured -> e.message.orEmpty()
        is FirebaseAuthWeakPasswordException -> "Password needs at least 6 characters."
        is FirebaseAuthUserCollisionException -> "This email already has an account. Try signing in."
        is FirebaseAuthInvalidUserException -> "No account with this email yet."
        is FirebaseAuthInvalidCredentialsException -> "Email or password is wrong."
        is FirebaseTooManyRequestsException -> "Too many tries. Please wait a minute."
        is FirebaseNetworkException -> "Network problem. Check your internet."
        else -> e.message ?: "Something went wrong. Please try again."
    }
}
