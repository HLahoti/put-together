package com.example.puttogether.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.puttogether.AppContainer
import com.example.puttogether.BuildConfig
import com.example.puttogether.config.AppConfig
import com.example.puttogether.image.UriPhoto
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
import com.example.puttogether.ui.together.TogetherNav
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** [photo]: a picture shared from another app, opened on the new-puzzle screen once Home shows. */
@Serializable data class HomeRoute(val photo: String? = null)
@Serializable object SettingsRoute
@Serializable object SoundLabRoute
@Serializable data class CreateRoute(val uri: String? = null, val sample: Int = -1, val forRoom: Boolean = false)
@Serializable data class PlayRoute(val id: String)

/** A picture shared from another app's share sheet: its content [uri], and whether it's for a room. */
data class SharedPicture(val uri: String, val together: Boolean)

/**
 * [roomLink]: a room code from a tapped room link (MainActivity), opened in the
 * Together lobby; [onRoomLinkHandled] clears it once it has been.
 * [sharedPicture]: likewise, a picture shared from another app.
 */
@Composable
fun AppRoot(
    container: AppContainer,
    roomLink: StateFlow<String?>,
    onRoomLinkHandled: () -> Unit,
    sharedPicture: StateFlow<SharedPicture?>,
    onSharedPictureHandled: () -> Unit,
) {
    val glassMode by container.settings.glassMode.collectAsState()
    val tier = remember(glassMode) { glassTierFor(glassMode, container.bestGlass) }
    PutTogetherTheme {
        CompositionLocalProvider(LocalGlassTier provides tier, LocalHaptics provides container.haptics) {
            AppNav(container, roomLink, onRoomLinkHandled, sharedPicture, onSharedPictureHandled)
        }
    }
}

@Composable
private fun AppNav(
    c: AppContainer,
    roomLink: StateFlow<String?>,
    onRoomLinkHandled: () -> Unit,
    sharedPicture: StateFlow<SharedPicture?>,
    onSharedPictureHandled: () -> Unit,
) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val linkCode by roomLink.collectAsState()
    val shared by sharedPicture.collectAsState()
    val current by nav.currentBackStackEntryAsState()
    val inRoom = current?.destination?.hasRoute<TogetherNav.Room>() == true
    LaunchedEffect(shared, inRoom) {
        val picture = shared ?: return@LaunchedEffect
        // In a room: keep it until they've left (the room's own "Leave" step,
        // which a share mustn't skip), then open it.
        if (inRoom) return@LaunchedEffect
        onSharedPictureHandled()
        if (picture.together) {
            nav.navigate(TogetherNav.Lobby(photo = picture.uri)) { popUpTo<HomeRoute>() }
        } else {
            nav.navigate(HomeRoute(photo = picture.uri)) { popUpTo<HomeRoute> { inclusive = true } }
        }
    }
    // Each time the app comes to the front; UpdateChecker skips it when it asked recently.
    LifecycleResumeEffect(Unit) {
        c.updates.checkIfDue()
        onPauseOrDispose { }
    }
    LaunchedEffect(linkCode) {
        val code = linkCode ?: return@LaunchedEffect
        onRoomLinkHandled()
        // Already in a room: stay. Leaving takes the room's own "Leave" step,
        // which a link mustn't skip.
        if (nav.currentBackStackEntry?.destination?.hasRoute<TogetherNav.Room>() == true) return@LaunchedEffect
        nav.navigate(TogetherNav.Lobby(joinCode = code)) { popUpTo<HomeRoute>() }
    }
    NavHost(
        navController = nav,
        startDestination = HomeRoute(),
        enterTransition = { fadeIn() },
        exitTransition = { fadeOut() },
    ) {
        composable<HomeRoute> { entry ->
            val route = entry.toRoute<HomeRoute>()
            val picker = rememberPhotoPicker { nav.navigate(CreateRoute(uri = it.toString())) }
            HomeScreen(
                library = c.library,
                settings = c.settings,
                onOpen = { nav.navigate(PlayRoute(it)) },
                onAddPhoto = picker,
                onSample = { nav.navigate(CreateRoute(sample = it)) },
                onTogether = { nav.navigate(TogetherNav.Lobby()) },
                onSettings = { nav.navigate(SettingsRoute) },
                updates = c.updates,
                openSharedPhoto = route.photo?.let { uri -> { nav.navigate(CreateRoute(uri = uri)) } },
            )
        }
        composable<SettingsRoute> {
            SettingsScreen(
                c.settings, version = BuildConfig.VERSION_NAME, hasHaptics = true, onBack = { nav.popBackStack() }, updates = c.updates,
                onSoundLab = if (c.soundLab) ({ nav.navigate(SoundLabRoute) }) else null,
            )
        }
        composable<SoundLabRoute> {
            SoundLabScreen(c.sounds, c.settings, onCopy = { copyToClipboard(context, it) }, onBack = { nav.popBackStack() })
        }
        composable<CreateRoute> { entry ->
            val route = entry.toRoute<CreateRoute>()
            val vm = viewModel {
                val source = route.uri?.let { PictureSource.FromPhoto(UriPhoto(context.contentResolver, Uri.parse(it))) }
                    ?: PictureSource.Sample(route.sample)
                val max = if (route.forRoom) minOf(c.maxPieces, AppConfig.Pieces.MAX_ONLINE) else c.maxPieces
                CreateViewModel(source, c.library, c.codec, c.cuts, c.settings, max)
            }
            CreateScreen(
                vm = vm,
                settings = c.settings,
                onBack = { nav.popBackStack() },
                onCreated = { id ->
                    if (route.forRoom) {
                        // Back to the lobby, which hosts the new puzzle straight away.
                        nav.navigate(TogetherNav.Lobby(hostId = id)) { popUpTo<TogetherNav.Lobby> { inclusive = true } }
                    } else {
                        nav.navigate(PlayRoute(id)) { popUpTo<CreateRoute> { inclusive = true } }
                    }
                },
                actionLabel = if (route.forRoom) "Host" else "Start",
            )
        }
        composable<PlayRoute> { entry ->
            val route = entry.toRoute<PlayRoute>()
            val vm = viewModel {
                PlayViewModel(SoloPuzzleOpener(c.library, c.cuts, c.codec, route.id), c.settings, c.haptics, c.boardPainters, c.appScope)
            }
            PlayScreen(
                vm = vm,
                settings = c.settings,
                onBack = { nav.popBackStack() },
                onRestarted = {
                    nav.navigate(PlayRoute(route.id)) { popUpTo<PlayRoute> { inclusive = true } }
                },
            )
        }
        TogetherNav.graph(this, nav, c)
    }
}

/** For the Sound lab's "Copy as code". */
private fun copyToClipboard(context: android.content.Context, text: String) {
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Sound cues", text))
}

/** The system photo picker (images only); returns the function that opens it. */
@Composable
fun rememberPhotoPicker(onPicked: (Uri) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPicked(uri)
    }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}
