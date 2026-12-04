package bot.yoo.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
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
import androidx.compose.runtime.LaunchedEffect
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
import bot.yoo.app.screen.YooAccessibility
import bot.yoo.app.voice.Assistant
import bot.yoo.app.voice.Speaker
import bot.yoo.app.voice.WakeWord
import bot.yoo.app.voice.YooService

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
    val overlayOn = remember(refresh) { Settings.canDrawOverlays(context) }
    val batteryOk = remember(refresh) {
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }
    val screenOn = remember(refresh) { YooAccessibility.isEnabled(context) }
    var floatingOrb by remember { mutableStateOf(Prefs.floatingOrb(context)) }
    var address by remember { mutableStateOf(Prefs.address(context)) }
    val alwaysOn = Assistant.mode != Assistant.Mode.Manual
    LaunchedEffect(overlayOn) { YooService.refreshOrb(context) }

    fun openSettings(intent: Intent, fallback: String? = null) {
        val ok = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!ok && fallback != null) runCatching { context.startActivity(Intent(fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    val appUri = Uri.parse("package:${context.packageName}")

    var readWhatsApp by remember { mutableStateOf(Prefs.readWhatsApp(context)) }
    var speakBackground by remember { mutableStateOf(Prefs.speakInBackground(context)) }

    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val askMicAlwaysOn = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refresh++
        if (granted) YooService.start(context)
    }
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
                    YooService.stop(context)
                    AuthRepository.signOut()
                    onSignedOut()
                }, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(14.dp))

            GlassCard(Modifier.fillMaxWidth()) {
                Text("How should I address you?", color = YooColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                val values = listOf(Prefs.ADDRESS_SIR, Prefs.ADDRESS_MADAM, Prefs.ADDRESS_NAME)
                ChoiceRow(listOf("Sir", "Madam", "My name"), values.indexOf(address), onSelect = { i ->
                    address = values[i]
                    Prefs.setAddress(context, values[i])
                })
            }
            Spacer(Modifier.height(14.dp))

            GlassCard(Modifier.fillMaxWidth()) {
                Text("Always on", color = YooColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "yoo.bot keeps listening, even when the app is closed. Say \"terminate\" and it rests. " +
                        "Say \"hey yoo\" to wake it again.",
                    color = YooColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )
                ToggleRow("Always listening", alwaysOn) { on ->
                    when {
                        !on -> YooService.stop(context)
                        micOn -> YooService.start(context)
                        else -> askMicAlwaysOn.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
                ToggleRow("Floating orb over other apps", floatingOrb) {
                    floatingOrb = it
                    Prefs.setFloatingOrb(context, it)
                    YooService.refreshOrb(context)
                }
                PermissionRow("Display over other apps", overlayOn, "Allow") {
                    openSettings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, appUri))
                }
                PermissionRow("Keep running in the background", batteryOk, "Allow") {
                    openSettings(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, appUri),
                        fallback = Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
                    )
                }
                if (!WakeWord.available) {
                    Text(
                        "The \"hey yoo\" voice model is missing from this build, so tap the orb to wake yoo.bot.",
                        color = YooColors.Red, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))

            GlassCard(Modifier.fillMaxWidth()) {
                Text("Screen control", color = YooColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Ask things like \"open YouTube and search for cricket highlights\". yoo.bot reads the screen only " +
                        "during a task you asked for and sends it to its AI to pick the next tap. It never types passwords " +
                        "and always asks you before sending, paying, booking or deleting.",
                    color = YooColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )
                PermissionRow("Accessibility: yoo.bot screen control", screenOn, "Turn on") {
                    openSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                if (!screenOn) {
                    Text(
                        "If the switch is greyed out: open Android Settings > Apps > yoo.bot, tap the ⋮ menu, " +
                            "choose \"Allow restricted settings\", then try again.",
                        color = YooColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
                    )
                }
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
