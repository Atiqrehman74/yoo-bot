package bot.yoo.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import bot.yoo.app.BuildConfig
import bot.yoo.app.Prefs
import bot.yoo.app.auth.AuthRepository
import bot.yoo.app.voice.Speaker

@Composable
fun SettingsScreen(onBack: () -> Unit, onSignedOut: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    // Re-check permissions whenever we come back from Android settings.
    var refresh by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val listenerOn = remember(refresh) {
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }
    val micOn = remember(refresh) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val notifOn = remember(refresh) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    var readWhatsApp by remember { mutableStateOf(Prefs.readWhatsApp(context)) }
    var speakBackground by remember { mutableStateOf(Prefs.speakInBackground(context)) }

    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    YooBackground {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = YooColors.Text)
                }
                Text("Settings", color = YooColors.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))

            GlassCard(Modifier.fillMaxWidth()) {
                Text("Account", color = YooColors.Muted, fontSize = 13.sp)
                val user = AuthRepository.currentUser
                Text(user?.displayName ?: "Signed in", color = YooColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(user?.email ?: "", color = YooColors.Muted, fontSize = 14.sp)
                Spacer(Modifier.height(14.dp))
                GlassButton("Sign out", onClick = {
                    AuthRepository.signOut()
                    onSignedOut()
                }, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(14.dp))

            GlassCard(Modifier.fillMaxWidth()) {
                Text("WhatsApp by voice", color = YooColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "yoo.bot reads new WhatsApp messages from your notifications and lets you reply by voice. It always asks before sending.",
                    color = YooColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
                PermissionRow(
                    title = "Notification access",
                    on = listenerOn,
                    action = "Allow",
                    onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                )
                ToggleRow("Read WhatsApp messages", readWhatsApp) {
                    readWhatsApp = it; Prefs.setReadWhatsApp(context, it)
                }
                ToggleRow("Read aloud when yoo.bot is closed", speakBackground) {
                    speakBackground = it; Prefs.setSpeakInBackground(context, it)
                }
            }
            Spacer(Modifier.height(14.dp))

            GlassCard(Modifier.fillMaxWidth()) {
                Text("Permissions", color = YooColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                PermissionRow("Microphone", micOn, "Allow") { askMic.launch(Manifest.permission.RECORD_AUDIO) }
                PermissionRow("Notifications", notifOn, "Allow") { askNotif.launch(Manifest.permission.POST_NOTIFICATIONS) }
                Spacer(Modifier.height(8.dp))
                GlassButton("Test my voice", onClick = { Speaker.speak("Hi, I'm yoo dot bot. Your phone, now on voice.") }, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(14.dp))

            Text(
                "yoo.bot ${BuildConfig.VERSION_NAME} · A project by io-bm.com\nServer: ${BuildConfig.YOO_API_BASE}",
                color = YooColors.Muted.copy(alpha = 0.7f), fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun PermissionRow(title: String, on: Boolean, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = YooColors.Text, fontSize = 15.sp)
            Text(if (on) "On" else "Off", color = if (on) YooColors.Green else YooColors.Red, fontSize = 12.sp)
        }
        if (!on) GlassButton(action, onClick = onClick, primary = true)
    }
}

@Composable
private fun ToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = YooColors.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = YooColors.Blue),
        )
    }
}
