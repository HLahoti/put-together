package com.example.puttogether.ui

import android.net.Uri
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.puttogether.AppContainer
import com.example.puttogether.config.AppConfig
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
import com.example.puttogether.ui.theme.PutTogetherTheme
import com.example.puttogether.ui.together.TogetherNav
import kotlinx.serialization.Serializable

@Serializable object HomeRoute
@Serializable object SettingsRoute
@Serializable data class CreateRoute(val uri: String? = null, val sample: Int = -1, val forRoom: Boolean = false)
@Serializable data class PlayRoute(val id: String)

@Composable
fun AppRoot(container: AppContainer) {
    val glassMode by container.settings.glassMode.collectAsState()
    val tier = remember(glassMode) { glassTierFor(glassMode) }
    PutTogetherTheme {
        CompositionLocalProvider(LocalGlassTier provides tier, LocalHaptics provides container.haptics) {
            AppNav(container)
        }
    }
}

@Composable
private fun AppNav(c: AppContainer) {
    val nav = rememberNavController()
    val context = LocalContext.current
    NavHost(
        navController = nav,
        startDestination = HomeRoute,
        enterTransition = { fadeIn() },
        exitTransition = { fadeOut() },
    ) {
        composable<HomeRoute> {
            HomeScreen(
                library = c.library,
                settings = c.settings,
                onOpen = { nav.navigate(PlayRoute(it)) },
                onPhotoPicked = { nav.navigate(CreateRoute(uri = it.toString())) },
                onSample = { nav.navigate(CreateRoute(sample = it)) },
                onTogether = { nav.navigate(TogetherNav.Lobby()) },
                onSettings = { nav.navigate(SettingsRoute) },
            )
        }
        composable<SettingsRoute> {
            SettingsScreen(c.settings, onBack = { nav.popBackStack() })
        }
        composable<CreateRoute> { entry ->
            val route = entry.toRoute<CreateRoute>()
            val vm = viewModel {
                val source = route.uri?.let { PictureSource.Photo(Uri.parse(it)) } ?: PictureSource.Sample(route.sample)
                val max = if (route.forRoom) minOf(c.maxPieces, AppConfig.Pieces.MAX_ONLINE) else c.maxPieces
                CreateViewModel(source, context.contentResolver, c.library, c.cuts, c.settings, max)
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
                PlayViewModel(SoloPuzzleOpener(c.library, c.cuts, route.id), c.settings, c.haptics, c.spriteBudgetBytes, c.appScope)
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
