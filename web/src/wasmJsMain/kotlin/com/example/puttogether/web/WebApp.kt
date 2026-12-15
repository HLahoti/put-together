package com.example.puttogether.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.puttogether.config.AppConfig
import com.example.puttogether.online.RoomPuzzleOpener
import com.example.puttogether.ui.create.CreateScreen
import com.example.puttogether.ui.create.CreateViewModel
import com.example.puttogether.ui.create.PictureSource
import com.example.puttogether.ui.glass.LocalGlassTier
import com.example.puttogether.ui.glass.LocalHaptics
import com.example.puttogether.ui.glass.glassTierFor
import com.example.puttogether.ui.home.HomeScreen
import com.example.puttogether.ui.play.PlayScreen
import com.example.puttogether.ui.play.PlayViewModel
import com.example.puttogether.ui.play.SoloPuzzleOpener
import com.example.puttogether.ui.settings.SettingsScreen
import com.example.puttogether.ui.settings.SoundLabScreen
import com.example.puttogether.ui.theme.PutTogetherTheme
import com.example.puttogether.ui.together.LobbyScreen
import com.example.puttogether.ui.together.RoomScreen
import com.example.puttogether.ui.together.TogetherViewModel

/** The browser version: the Android app's screens, navigated with [WebNavigator]. */
@Composable
fun WebApp(c: WebContainer) {
    val glassMode by c.settings.glassMode.collectAsState()
    val tier = remember(glassMode) { glassTierFor(glassMode, c.bestGlass) }
    val nav = remember { WebNavigator(WebNavigator.screensFor(pathname(), search())) }
    PutTogetherTheme(c.fonts) {
        CompositionLocalProvider(LocalGlassTier provides tier, LocalHaptics provides c.haptics) {
            val entry = nav.entries.last()
            ScreenScope(entry) { Screen(c, nav, entry.screen) }
        }
    }
}

@Composable
private fun Screen(c: WebContainer, nav: WebNavigator, screen: Screen) {
    val scope = rememberCoroutineScope()
    when (screen) {
        Screen.Home -> HomeScreen(
            library = c.library,
            settings = c.settings,
            onOpen = { nav.push(Screen.Play(it)) },
            onAddPhoto = { pickPhoto(scope) { nav.push(Screen.Create(PictureSource.FromPhoto(it), forRoom = false)) } },
            onSample = { nav.push(Screen.Create(PictureSource.Sample(it), forRoom = false)) },
            onTogether = { nav.push(Screen.Lobby()) },
            onSettings = { nav.push(Screen.Settings) },
            offerAndroidApp = true,
        )

        Screen.Settings -> SettingsScreen(
            c.settings, version = BuildInfo.VERSION, hasHaptics = false, onBack = nav::back,
            onSoundLab = if (c.soundLab) ({ nav.push(Screen.SoundLab) }) else null,
        )

        Screen.SoundLab -> SoundLabScreen(c.sounds, c.settings, onCopy = ::copyText, onBack = nav::back)

        is Screen.Create -> {
            val vm = viewModel {
                val max = if (screen.forRoom) minOf(c.maxPieces, AppConfig.Pieces.MAX_ONLINE) else c.maxPieces
                CreateViewModel(screen.source, c.library, c.codec, c.cuts, c.settings, max)
            }
            CreateScreen(
                vm = vm,
                settings = c.settings,
                onBack = nav::back,
                onCreated = { id ->
                    // For a room: back to a lobby that hosts it straight away (as on Android).
                    if (screen.forRoom) nav.home(Screen.Lobby(hostId = id)) else nav.replace(Screen.Play(id))
                },
                actionLabel = if (screen.forRoom) "Host" else "Start",
            )
        }

        is Screen.Play -> {
            val vm = viewModel {
                PlayViewModel(SoloPuzzleOpener(c.library, c.cuts, c.codec, screen.id), c.settings, c.haptics, c.boardPainters, c.appScope)
            }
            PlayScreen(vm = vm, settings = c.settings, onBack = nav::back, onRestarted = { nav.replace(Screen.Play(screen.id)) })
        }

        is Screen.Lobby -> {
            val vm = viewModel { TogetherViewModel(c.online, c.rooms, c.settings) }
            LobbyScreen(
                vm = vm,
                library = c.library,
                codec = c.codec,
                settings = c.settings,
                hostId = screen.hostId,
                joinCode = screen.joinCode,
                setupHint = "This site needs a config.js naming a Firebase project; web/README.md has the steps.",
                onBack = nav::back,
                onNewPhoto = { pickPhoto(scope) { nav.push(Screen.Create(PictureSource.FromPhoto(it), forRoom = true)) } },
                onRoom = { code -> nav.home(Screen.Room(code)) },
            )
        }

        is Screen.Room -> {
            val vm = viewModel {
                PlayViewModel(
                    RoomPuzzleOpener(screen.code, c.rooms, c.online, c.cuts, c.codec, c.roomKeeper) {
                        c.settings.playerName.value.ifBlank { "Player" }
                    },
                    c.settings, c.haptics, c.boardPainters, c.appScope,
                )
            }
            RoomScreen(vm, c.settings, c.rooms, c.appScope, c.sharing, screen.code, onLeft = { nav.home() })
        }
    }
}

/** Gives each screen its own view-models, cleared when the screen goes (as Android's navigation does). */
@Composable
private fun ScreenScope(entry: Entry, content: @Composable () -> Unit) = key(entry) {
    val owner = remember {
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
    }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
}
