package bot.yoo.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import bot.yoo.app.Prefs
import bot.yoo.app.auth.AuthRepository
import bot.yoo.app.auth.FirebaseSetup
import kotlinx.coroutines.launch

/** Login box: sign in, create account, forgot password. */
@Composable
fun LoginScreen(onSignedIn: () -> Unit) {
    var signUp by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val context = LocalContext.current

    fun submit() {
        focus.clearFocus()
        if (email.isBlank() || password.isBlank()) {
            isError = true; message = "Please enter your email and password."
            return
        }
        busy = true; message = null
        scope.launch {
            try {
                if (signUp) AuthRepository.signUp(name, email, password) else AuthRepository.signIn(email, password)
                if (signUp && address.isNotEmpty()) Prefs.setAddress(context, address)
                onSignedIn()
            } catch (e: Exception) {
                isError = true; message = AuthRepository.friendly(e)
            } finally {
                busy = false
            }
        }
    }

    fun forgot() {
        focus.clearFocus()
        if (email.isBlank()) {
            isError = true; message = "Type your email first."
            return
        }
        scope.launch {
            try {
                AuthRepository.resetPassword(email)
                isError = false; message = "Password reset link sent. Check your email."
            } catch (e: Exception) {
                isError = true; message = AuthRepository.friendly(e)
            }
        }
    }

    YooBackground {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            DotOrb(Modifier.size(190.dp))
            Text(
                buildBrand(),
                color = YooColors.Text,
                fontSize = 34.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                "Your phone, now on voice.",
                color = YooColors.Muted,
                fontSize = 15.sp,
                modifier = Modifier.padding(top = 4.dp, bottom = 22.dp),
            )

            GlassCard(Modifier.fillMaxWidth().widthIn(max = 440.dp)) {
                // Sign in / Create account switch
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(false to "Sign in", true to "Create account").forEach { (mode, label) ->
                        val selected = signUp == mode
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { signUp = mode; message = null }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                color = if (selected) YooColors.Text else YooColors.Muted,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))

                if (signUp) {
                    YooField(
                        value = name, onValueChange = { name = it }, label = "Name",
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("yoo.bot should call me", color = YooColors.Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    val values = listOf(Prefs.ADDRESS_SIR, Prefs.ADDRESS_MADAM, Prefs.ADDRESS_NAME)
                    ChoiceRow(listOf("Sir", "Madam", "My name"), values.indexOf(address), onSelect = { address = values[it] })
                    Spacer(Modifier.height(12.dp))
                }
                YooField(
                    value = email, onValueChange = { email = it }, label = "Email",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                )
                Spacer(Modifier.height(12.dp))
                YooField(
                    value = password, onValueChange = { password = it }, label = "Password",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailing = {
                        TextButton(onClick = { showPassword = !showPassword }) {
                            Text(if (showPassword) "Hide" else "Show", color = YooColors.Muted, fontSize = 12.sp)
                        }
                    },
                )
                Spacer(Modifier.height(20.dp))
                GlassButton(
                    text = if (signUp) "Create account" else "Sign in",
                    onClick = ::submit,
                    primary = true,
                    loading = busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!signUp) {
                    TextButton(onClick = ::forgot, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("Forgot password?", color = YooColors.Muted, fontSize = 13.sp)
                    }
                }
                message?.let {
                    Text(
                        it,
                        color = if (isError) YooColors.Red else YooColors.Green,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
                if (!FirebaseSetup.ready) {
                    Text(
                        "Login isn't connected yet. Add your Firebase keys to android/yoo.properties and rebuild.",
                        color = YooColors.Muted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("A project by io-bm.com", color = YooColors.Muted.copy(alpha = 0.7f), fontSize = 12.sp)
        }
    }
}

private fun buildBrand() = androidx.compose.ui.text.buildAnnotatedString {
    append("yoo")
    pushStyle(androidx.compose.ui.text.SpanStyle(color = YooColors.Blue))
    append(".")
    pop()
    append("bot")
}
