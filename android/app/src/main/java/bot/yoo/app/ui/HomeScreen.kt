package bot.yoo.app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import bot.yoo.app.Prefs
import bot.yoo.app.brain.ChatMessage
import bot.yoo.app.voice.Assistant
import bot.yoo.app.voice.YooService

@Composable
fun HomeScreen(
    replyId: MutableState<Int?>,
    onOpenSettings: () -> Unit,
) {
    val vm = Assistant
    val context = LocalContext.current
    var typed by rememberSaveable { mutableStateOf("") }
    var address by remember { mutableStateOf(Prefs.address(context)) }
    val listState = rememberLazyListState()

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.onOrbTap() else vm.error = "yoo.bot needs the microphone to hear you."
    }
    val alwaysOnMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) YooService.start(context) else vm.error = "Always-on needs the microphone."
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(Unit) {
        vm.ensureGreeting()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(replyId.value) {
        replyId.value?.let {
            vm.openReply(it)
            replyId.value = null
        }
    }
    LaunchedEffect(vm.messages.size) {
        if (vm.messages.isNotEmpty()) listState.animateScrollToItem(vm.messages.size - 1)
    }

    fun hasMic() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun tapOrb() {
        if (hasMic()) vm.onOrbTap() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    fun toggleAlwaysOn() {
        when {
            vm.mode != Assistant.Mode.Manual || YooService.running -> YooService.stop(context)
            hasMic() -> YooService.start(context)
            else -> alwaysOnMic.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    YooBackground {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding(),
        ) {
            // Top bar
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BrandRow(Modifier.weight(1f))
                AlwaysOnPill(vm.mode, onClick = ::toggleAlwaysOn)
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = YooColors.Muted)
                }
            }

            // Conversation
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                itemsIndexed(vm.messages) { _, m -> Bubble(m) }
            }

            // One-time question: how should yoo.bot address you?
            if (address.isEmpty()) {
                GlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), corner = 24) {
                    Text("How should I address you?", color = YooColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Spacer(Modifier.height(10.dp))
                    ChoiceRow(listOf("Sir", "Madam", "My name"), -1, onSelect = { i ->
                        val value = listOf(Prefs.ADDRESS_SIR, Prefs.ADDRESS_MADAM, Prefs.ADDRESS_NAME)[i]
                        Prefs.setAddress(context, value)
                        address = value
                    })
                }
                Spacer(Modifier.height(8.dp))
            }

            // WhatsApp reply card
            vm.reply?.let { r ->
                GlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), corner = 24) {
                    Text("Reply to ${r.incoming.sender}", color = YooColors.Green, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(r.incoming.text, color = YooColors.Text, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
                    if (r.draft.isNotBlank()) {
                        Text("Your reply: \"${r.draft}\"", color = YooColors.Cyan, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassButton(if (r.draft.isBlank()) "Speak reply" else "Redo", onClick = { vm.speakReply() }, modifier = Modifier.weight(1f))
                        GlassButton("Send", onClick = { vm.confirmSend() }, primary = true, enabled = r.draft.isNotBlank(), modifier = Modifier.weight(1f))
                        GlassButton("Cancel", onClick = { vm.cancelReply() }, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            // Status + live transcript
            val statusText = when (vm.status) {
                Assistant.Status.Listening -> vm.partial.ifBlank {
                    if (vm.mode == Assistant.Mode.Active) "Listening… say \"terminate\" to let me rest" else "Listening…"
                }
                Assistant.Status.Thinking -> "Thinking…"
                Assistant.Status.Speaking -> "Speaking… tap to stop"
                Assistant.Status.Working -> vm.partial.ifBlank { "Working on your screen… tap to stop" }
                Assistant.Status.Idle -> vm.error ?: when (vm.mode) {
                    Assistant.Mode.Sleeping -> "Resting. Say \"hey yoo\" or tap the orb"
                    Assistant.Mode.Active -> "Listening…"
                    Assistant.Mode.Manual -> "Tap the orb and talk"
                }
            }
            Text(
                statusText,
                color = if (vm.status == Assistant.Status.Idle && vm.error != null) YooColors.Red else YooColors.Muted,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            )

            // The orb = the mic button
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                DotOrb(
                    modifier = Modifier
                        .size(170.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = ::tapOrb,
                        ),
                    level = vm.level,
                    active = vm.status != Assistant.Status.Idle,
                )
            }

            // Type instead of talking
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                YooField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = "Or type a message",
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                )
                IconButton(onClick = { vm.sendTyped(typed); typed = "" }) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = YooColors.Blue)
                }
            }
        }
    }
}

@Composable
private fun Bubble(m: ChatMessage) {
    val mine = m.role == "user"
    val incoming = m.role == "incoming"
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        val shape = RoundedCornerShape(20.dp)
        val bg = when {
            mine -> Brush.linearGradient(listOf(YooColors.Blue.copy(alpha = 0.65f), YooColors.Violet.copy(alpha = 0.6f)))
            incoming -> Brush.linearGradient(listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.05f)))
            else -> Brush.linearGradient(listOf(YooColors.Blue.copy(alpha = 0.16f), YooColors.Blue.copy(alpha = 0.10f)))
        }
        Column(
            Modifier
                .widthIn(max = 300.dp)
                .clip(shape)
                .background(bg)
                .border(1.dp, if (mine) Color.Transparent else YooColors.Line, shape)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            if (incoming) Text("WhatsApp", color = YooColors.Green, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(m.text, color = YooColors.Text, fontSize = 15.sp)
        }
    }
}

@Composable
private fun AlwaysOnPill(mode: Assistant.Mode, onClick: () -> Unit) {
    val on = mode != Assistant.Mode.Manual
    val label = when (mode) {
        Assistant.Mode.Active -> "Always on"
        Assistant.Mode.Sleeping -> "Resting"
        Assistant.Mode.Manual -> "Always on: off"
    }
    val color = when (mode) {
        Assistant.Mode.Active -> YooColors.Green
        Assistant.Mode.Sleeping -> YooColors.Cyan
        Assistant.Mode.Manual -> YooColors.Muted
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = if (on) 0.10f else 0.05f))
            .border(1.dp, YooColors.Line, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(color))
        Spacer(Modifier.size(6.dp))
        Text(label, color = if (on) YooColors.Text else YooColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
