package com.example.puttogether.ui.together

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.example.puttogether.AppContainer
import com.example.puttogether.online.RoomPuzzleOpener
import com.example.puttogether.ui.CreateRoute
import com.example.puttogether.ui.HomeRoute
import com.example.puttogether.ui.rememberPhotoPicker
import com.example.puttogether.ui.play.PlayViewModel
import kotlinx.serialization.Serializable

/** The Together screens: the lobby and a room. */
object TogetherNav {
    /**
     * [joinCode]: from a room link; filled in, and joined at once if the player has a name.
     * [photo]: a picture shared from another app, opened on the new-puzzle screen to host.
     */
    @Serializable data class Lobby(val hostId: String? = null, val joinCode: String? = null, val photo: String? = null)
    @Serializable data class Room(val code: String)

    fun graph(builder: NavGraphBuilder, nav: NavController, c: AppContainer) {
        builder.composable<Lobby> { entry ->
            val route = entry.toRoute<Lobby>()
            val vm = viewModel { TogetherViewModel(c.online, c.rooms, c.settings) }
            val picker = rememberPhotoPicker { nav.navigate(CreateRoute(uri = it.toString(), forRoom = true)) }
            LobbyScreen(
                vm = vm,
                library = c.library,
                codec = c.codec,
                settings = c.settings,
                hostId = route.hostId,
                joinCode = route.joinCode,
                setupHint = "Together needs a free Firebase project. Add its google-services.json to the app folder and rebuild; SETUP.md has the steps.",
                onBack = { nav.popBackStack() },
                onNewPhoto = picker,
                onRoom = { code ->
                    nav.navigate(Room(code)) { popUpTo<HomeRoute>() }
                },
                openSharedPhoto = route.photo?.let { uri -> { nav.navigate(CreateRoute(uri = uri, forRoom = true)) } },
            )
        }
        builder.composable<Room> { entry ->
            val route = entry.toRoute<Room>()
            val vm = viewModel {
                PlayViewModel(
                    RoomPuzzleOpener(route.code, c.rooms, c.online, c.cuts, c.codec, c.roomKeeper) {
                        c.settings.playerName.value.ifBlank { "Player" }
                    },
                    c.settings, c.haptics, c.boardPainters, c.appScope,
                )
            }
            val context = LocalContext.current
            val sharing = remember(context) { shareSheet(context) }
            RoomScreen(vm, c.settings, c.rooms, c.appScope, sharing, route.code, onLeft = { nav.popBackStack<HomeRoute>(inclusive = false) })
        }
    }
}

/** Shares a room's invite through Android's share sheet. */
private fun shareSheet(context: Context) = RoomSharing { code ->
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, RoomInvite.text(code))
    context.startActivity(Intent.createChooser(send, null))
    null
}
