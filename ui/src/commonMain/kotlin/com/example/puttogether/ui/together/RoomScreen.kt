package com.example.puttogether.ui.together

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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.online.RoomCodes
import com.example.puttogether.core.online.RoomSession
import com.example.puttogether.core.online.RoomState
import com.example.puttogether.core.online.RoomStatus
import com.example.puttogether.data.UserSettings
import com.example.puttogether.online.RoomHolder
import com.example.puttogether.platform.PlatformBackHandler
import com.example.puttogether.ui.glass.ActionRow
import com.example.puttogether.ui.glass.GlassCard
import com.example.puttogether.ui.glass.GlassShapes
import com.example.puttogether.ui.glass.GlassSurface
import com.example.puttogether.ui.glass.PillButton
import com.example.puttogether.ui.play.PlayScreen
import com.example.puttogether.ui.play.PlayViewModel
import com.example.puttogether.ui.theme.LocalAppFonts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Hands a room's invite to the platform: the share sheet on Android; the browser's share, or the clipboard. */
fun interface RoomSharing {
    /** Returns a short note to show (such as "Link copied"), or null when a share sheet took over. */
    fun share(code: String): String?
}

/**
 * What a shared room code says: the code, for anyone with the app open, and a
 * link that joins directly. The link opens the app where it's installed
 * (Android App Links) and the browser version everywhere else.
 */
object RoomInvite {
    /** [webUrl]: where the browser version lives; empty to share just the code. */
    fun text(code: String, webUrl: String = AppConfig.Online.WEB_URL): String =
        if (webUrl.isBlank()) "Let's do a jigsaw together in Put Together! Room code: ${RoomCodes.pretty(code)}"
        else "Let's do a jigsaw together in Put Together!\nJoin room ${RoomCodes.pretty(code)}: ${link(code, webUrl)}"

    /** The link into a room: [webUrl]/r/CODE. */
    fun link(code: String, webUrl: String): String = webUrl.trimEnd('/') + LINK_PATH + code

    /**
     * The room code in a link made by [link], or null if [url] isn't one.
     * Takes any host (the app only receives links for its own) and tolerates a
     * trailing slash, a query, lowercase and the space in a pretty code.
     */
    fun codeFromLink(url: String): String? {
        val path = url.substringAfter("://", url).substringAfter('/', "").substringBefore('?').substringBefore('#')
        if (!("/$path").startsWith(LINK_PATH)) return null
        val code = path.removePrefix(LINK_PATH.trimStart('/')).trimEnd('/')
        return RoomCodes.normalize(code.replace("%20", ""))
    }

    private const val LINK_PATH = "/r/"
}

/** The shared board, plus who's here, the code to share, and leaving. */
@Composable
fun RoomScreen(
    vm: PlayViewModel,
    settings: UserSettings,
    rooms: RoomHolder,
    /** Outlives the screen, so leaving finishes after it closes. */
    appScope: CoroutineScope,
    sharing: RoomSharing,
    code: String,
    onLeft: () -> Unit,
) {
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val ready = vm.phase == PlayViewModel.Phase.Ready
    val room: RoomSession? = remember(vm.phase) { rooms.get(code) }
    val state by (room?.state ?: remember { MutableStateFlow(RoomState()) }).collectAsState()

    val leave = {
        val r = rooms.remove(code)
        // Started here and now, not queued: leaving the screen closes the room
        // soon after, and a room that has begun leaving finishes that first.
        appScope.launch(start = CoroutineStart.UNDISPATCHED) { r?.leave() }
        onLeft()
    }

    // Before the board is up there's nothing to lose, so back just goes back.
    PlatformBackHandler(enabled = ready) { confirmLeave = true }

    Box(Modifier.fillMaxSize()) {
        PlayScreen(
            vm = vm,
            settings = settings,
            onBack = { if (ready) confirmLeave = true else onLeft() },
            onRestarted = {},
            roomBar = { RoomBar(code, state, expanded, sharing, onToggle = { expanded = !expanded }, onLeave = { confirmLeave = true }) },
            covered = confirmLeave || state.status == RoomStatus.CLOSED,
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
                ActionRow(Modifier.fillMaxWidth()) {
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
                PillButton("Done", onClick = { rooms.remove(code)?.close(); onLeft() }, accent = true)
            }
        }
    }

    LaunchedEffect(state.status) {
        if (state.status == RoomStatus.CLOSED) confirmLeave = false
    }
}

@Composable
private fun RoomBar(code: String, state: RoomState, expanded: Boolean, sharing: RoomSharing, onToggle: () -> Unit, onLeave: () -> Unit) {
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(note) {
        if (note != null) {
            delay(2500)
            note = null
        }
    }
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
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = LocalAppFonts.current.code),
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
                ActionRow(alignment = Alignment.CenterHorizontally) {
                    PillButton(note ?: "Share code", icon = Icons.Rounded.Share, onClick = { note = sharing.share(code) })
                    PillButton("Leave", onClick = onLeave)
                }
            }
        }
    }
}
