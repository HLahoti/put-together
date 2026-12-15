package com.example.puttogether.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.puttogether.config.AppConfig
import com.example.puttogether.haptics.HapticEvent
import com.example.puttogether.ui.glass.ActionRow
import com.example.puttogether.ui.glass.GlassCard
import com.example.puttogether.ui.glass.GlassShapes
import com.example.puttogether.ui.glass.GlassSurface
import com.example.puttogether.ui.glass.LocalHaptics
import com.example.puttogether.ui.glass.PillButton

/**
 * Tells browser players there's an Android app: the robot in Android green,
 * labelled when there's room ([compact] shows the icon alone, for phones).
 */
@Composable
fun AndroidAppButton(compact: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHaptics.current
    GlassSurface(modifier, GlassShapes.Pill) {
        Row(
            Modifier
                .heightIn(min = 48.dp)
                .then(if (compact) Modifier.widthIn(min = 48.dp) else Modifier)
                .clip(GlassShapes.Pill)
                .clickable(role = Role.Button, onClickLabel = "Get the Android app") {
                    haptics.play(HapticEvent.TAP)
                    onClick()
                }
                .padding(horizontal = if (compact) 13.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Android,
                contentDescription = if (compact) "Get the Android app" else null,
                tint = AppConfig.Palette.AndroidGreen,
                modifier = Modifier.size(22.dp),
            )
            if (!compact) {
                Spacer(Modifier.width(8.dp))
                Text("Android app", style = MaterialTheme.typography.labelLarge, color = AppConfig.Palette.OnGlass)
            }
        }
    }
}

/** What [AndroidAppButton] opens: what the app is, where to get it, and how to install it. */
@Composable
fun AndroidAppCard(onClose: () -> Unit, modifier: Modifier = Modifier) {
    val uris = LocalUriHandler.current
    GlassCard(modifier.widthIn(max = 380.dp).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Android, null, tint = AppConfig.Palette.AndroidGreen, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Text("Put Together for Android", style = MaterialTheme.typography.titleMedium, color = AppConfig.Palette.OnGlass)
        }
        Text(
            "There's also an app for Android phones and tablets (Android 7.0 or newer). " +
                "It isn't on the Play Store yet: download it on your Android device, then open the file to install it.",
            style = MaterialTheme.typography.bodyMedium,
            color = AppConfig.Palette.OnGlassDim,
        )
        Text(
            "Puzzles you make here stay in this browser. Rooms work between the two, so you can play with friends on either.",
            style = MaterialTheme.typography.bodyMedium,
            color = AppConfig.Palette.OnGlassDim,
        )
        ActionRow(Modifier) {
            PillButton("How to install", onClick = { uris.openUri(AppConfig.Online.INSTALL_HELP_URL) })
            PillButton("Close", onClick = onClose)
            PillButton("Download", onClick = { uris.openUri(AppConfig.Online.APK_URL) }, accent = true)
        }
        Text(
            "Android is a trademark of Google LLC. The Android robot is reproduced or modified from work " +
                "created and shared by Google and used according to terms described in the Creative Commons 3.0 Attribution License.",
            style = MaterialTheme.typography.labelSmall,
            color = AppConfig.Palette.OnGlassFaint,
        )
    }
}
