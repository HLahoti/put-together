package com.example.puttogether.ui.together

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.example.puttogether.AppContainer
import com.example.puttogether.online.RoomPuzzleOpener
import com.example.puttogether.ui.CreateRoute
import com.example.puttogether.ui.HomeRoute
import com.example.puttogether.ui.play.PlayViewModel
import kotlinx.serialization.Serializable

/** The Together screens: the lobby and a room. */
object TogetherNav {
    @Serializable data class Lobby(val hostId: String? = null)
    @Serializable data class Room(val code: String)

    fun graph(builder: NavGraphBuilder, nav: NavController, c: AppContainer) {
        builder.composable<Lobby> { entry ->
            val route = entry.toRoute<Lobby>()
            val vm = viewModel { TogetherViewModel(c.online, c.library, c.rooms, c.settings) }
            LobbyScreen(
                vm = vm,
                library = c.library,
                settings = c.settings,
                hostId = route.hostId,
                onBack = { nav.popBackStack() },
                onNewPhoto = { nav.navigate(CreateRoute(uri = it.toString(), forRoom = true)) },
                onRoom = { code ->
                    nav.navigate(Room(code)) { popUpTo<HomeRoute>() }
                },
            )
        }
        builder.composable<Room> { entry ->
            val route = entry.toRoute<Room>()
            val vm = viewModel {
                PlayViewModel(
                    RoomPuzzleOpener(route.code, c.rooms, c.online, c.cuts, c.library) { c.settings.playerName.value.ifBlank { "Player" } },
                    c.settings, c.haptics, c.spriteBudgetBytes, c.appScope,
                )
            }
            RoomScreen(vm, c, route.code, onLeft = { nav.popBackStack(HomeRoute, inclusive = false) })
        }
    }
}
