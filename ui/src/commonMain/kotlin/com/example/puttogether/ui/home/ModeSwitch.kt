package com.example.puttogether.ui.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.puttogether.ui.glass.GlassPill
import com.example.puttogether.ui.glass.GlassTab

/** The app's two places: your own puzzles, or rooms with friends. */
enum class AppMode { OFFLINE, TOGETHER }

/**
 * The Offline / Together switch at the bottom of the home and Together screens:
 * the same bar in the same place on both, with [mode] highlighted. It's how you
 * move between them; the screens have no back button of their own.
 */
@Composable
fun ModeSwitch(mode: AppMode, onOffline: () -> Unit, onTogether: () -> Unit, modifier: Modifier = Modifier) {
    GlassPill(modifier) {
        GlassTab("Offline", selected = mode == AppMode.OFFLINE, onClick = onOffline, icon = Icons.Rounded.Person)
        GlassTab("Together", selected = mode == AppMode.TOGETHER, onClick = onTogether, icon = Icons.Rounded.Groups)
    }
}
