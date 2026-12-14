package com.example.puttogether.ui.together

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.puttogether.AppContainer
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.online.RoomCodes
import com.example.puttogether.core.online.RoomSession
import com.example.puttogether.core.online.RoomState
import com.example.puttogether.core.online.RoomStatus
import com.example.puttogether.ui.glass.GlassCard
import com.example.puttogether.ui.glass.GlassShapes
import com.example.puttogether.ui.glass.GlassSurface
import com.example.puttogether.ui.glass.PillButton
import com.example.puttogether.ui.play.PlayScreen
import com.example.puttogether.ui.play.PlayViewModel
import kotlinx.coroutines.launch

/** The shared board, plus who's here, the code to share, and leaving. */
@Composable
fun RoomScreen(vm: PlayViewModel, c: AppContainer, code: String, onLeft: () -> Unit) {
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val ready = vm.phase == PlayViewModel.Phase.Ready
    val room: RoomSession? = remember(vm.phase) { c.rooms.get(code) }
    val state by (room?.state ?: remember { kotlinx.coroutines.flow.MutableStateFlow(RoomState()) }).collectAsState()

    val leave = {
        val r = c.rooms.remove(code)
        c.appScope.launch { r?.leave() }
        onLeft()
    }

    // Before the board is up there's nothing to lose, so back just goes back.
    BackHandler(enabled = ready) { confirmLeave = true }

    Box(Modifier.fillMaxSize()) {
        PlayScreen(
            vm = vm,
            settings = c.settings,
            onBack = { if (ready) confirmLeave = true else onLeft() },
            onRestarted = {},
            roomBar = { RoomBar(code, state, expanded, onToggle = { expanded = !expanded }, onLeave = { confirmLeave = true }) },
        )

        AnimatedVisibility(confirmLeave, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.Center)) {
            GlassCard(Modifier.widthIn(max = 340.dp).padding(24.dp)) {
                Text("Leave the room?", style = MaterialTheme.typography.titleMedium, color = AppConfig.Palette.OnGlass)
                Text(
                    if (state.members.count { it.online } <= 1) "You're the last one here, so the room and its picture will be deleted."
                    else "The others can keep going without you.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppConfig.Palette.OnGlassDim,
                )
                if (vm.canKeepCopy) {
                    PillButton(
                        if (vm.copied == true) "Saved to your library" else "Keep a copy first",
                        onClick = vm::keepCopy,
                        enabled = vm.copied != true,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.weight(1f))
                    PillButton("Stay", onClick = { confirmLeave = false })
                    PillButton("Leave", onClick = { confirmLeave = false; leave() }, accent = true)
                }
            }
        }

        AnimatedVisibility(state.status == RoomStatus.CLOSED, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.Center)) {
            GlassCard(Modifier.widthIn(max = 340.dp).padding(24.dp)) {
                Text("This room has closed", style = MaterialTheme.typography.titleMedium, color = AppConfig.Palette.OnGlass)
                if (vm.canKeepCopy) {
                    PillButton(if (vm.copied == true) "Saved to your library" else "Keep a copy", onClick = vm::keepCopy, enabled = vm.copied != true)
                }
                PillButton("Done", onClick = { c.rooms.remove(code)?.close(); onLeft() }, accent = true)
            }
        }
    }

    LaunchedEffect(state.status) {
        if (state.status == RoomStatus.CLOSED) confirmLeave = false
    }
}

@Composable
private fun RoomBar(code: String, state: RoomState, expanded: Boolean, onToggle: () -> Unit, onLeave: () -> Unit) {
    val context = LocalContext.current
    GlassSurface(Modifier.clickable(onClick = onToggle), GlassShapes.Card) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.semantics { contentDescription = "Room ${RoomCodes.pretty(code)}, ${state.members.count { it.online }} here" },
            ) {
                state.members.forEach { m ->
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(AppConfig.Palette.Seats[m.seat % AppConfig.Palette.Seats.size].copy(alpha = if (m.online) 1f else 0.3f)),
                    )
                }
                Spacer(Modifier.size(4.dp))
                Text(
                    if (state.connected) RoomCodes.pretty(code) else "Reconnecting…",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                    color = AppConfig.Palette.OnGlass,
                )
            }
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                state.members.forEach { m ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 2.dp)) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(AppConfig.Palette.Seats[m.seat % AppConfig.Palette.Seats.size]))
                        Text(
                            m.name + if (m.online) "" else " (away)",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (m.online) AppConfig.Palette.OnGlass else AppConfig.Palette.OnGlassDim,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PillButton("Share code", icon = Icons.Rounded.Share, onClick = {
                        val text = buildString {
                            append("Let's do a jigsaw together in Put Together. Room code: ")
                            append(RoomCodes.pretty(code))
                            if (AppConfig.Online.DOWNLOAD_URL.isNotBlank()) append("\n").append(AppConfig.Online.DOWNLOAD_URL)
                        }
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        context.startActivity(Intent.createChooser(send, null))
                    })
                    PillButton("Leave", onClick = onLeave)
                }
            }
        }
    }
}
