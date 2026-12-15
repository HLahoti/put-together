package com.example.puttogether.ui.update

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.example.puttogether.config.AppConfig
import com.example.puttogether.data.UserSettings
import com.example.puttogether.ui.glass.ActionRow
import com.example.puttogether.ui.glass.GlassCard
import com.example.puttogether.ui.glass.GlassLabel
import com.example.puttogether.ui.glass.GlassSwitchRow
import com.example.puttogether.ui.glass.PillButton
import com.example.puttogether.update.Release
import com.example.puttogether.update.UpdateChecker

private const val HOW_TO_UPDATE = "Download it and open the file to update. Your puzzles stay."

/** The home screen's note about a new version, with Later / Update. */
@Composable
fun UpdateCard(release: Release, onLater: () -> Unit, onUpdate: () -> Unit, modifier: Modifier = Modifier) {
    val uris = LocalUriHandler.current
    GlassCard(modifier.widthIn(max = 380.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SystemUpdate, null, tint = AppConfig.Palette.Accent, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Text("Put Together ${release.version} is out", style = MaterialTheme.typography.titleMedium, color = AppConfig.Palette.OnGlass)
        }
        Text(HOW_TO_UPDATE, style = MaterialTheme.typography.bodyMedium, color = AppConfig.Palette.OnGlassDim)
        ActionRow(Modifier.fillMaxWidth()) {
            PillButton("What's new", onClick = { uris.openUri(release.pageUrl) })
            PillButton("Later", onClick = onLater)
            PillButton("Update", onClick = { onUpdate(); uris.openUri(release.downloadUrl) }, accent = true)
        }
    }
}

/** Settings' "Updates" card: the automatic check, its last answer, and Check now. */
@Composable
fun UpdatesSettingsCard(updates: UpdateChecker, settings: UserSettings, version: String, modifier: Modifier = Modifier) {
    val uris = LocalUriHandler.current
    val on by settings.checkForUpdates.collectAsState()
    val available by updates.available.collectAsState()
    val status by updates.status.collectAsState()
    GlassCard(modifier) {
        GlassLabel("Updates")
        GlassSwitchRow(
            "Check for new versions", on, settings::setCheckForUpdates,
            hint = "A few times a day, asks GitHub (where new versions are published) for the latest one.",
        )
        val release = available
        val line = when {
            release != null -> "Version ${release.version} is available. You have $version. $HOW_TO_UPDATE"
            status == UpdateChecker.Status.CHECKING -> "Checking…"
            status == UpdateChecker.Status.FAILED -> "Couldn't check for updates. Are you online?"
            status == UpdateChecker.Status.DONE -> "You have the latest version ($version)."
            else -> "You have version $version."
        }
        Text(line, style = MaterialTheme.typography.bodyMedium, color = AppConfig.Palette.OnGlassDim)
        ActionRow(Modifier.fillMaxWidth()) {
            if (release != null) {
                PillButton("What's new", onClick = { uris.openUri(release.pageUrl) })
                PillButton("Update", onClick = { updates.started(release); uris.openUri(release.downloadUrl) }, accent = true)
            } else {
                PillButton("Check now", onClick = updates::checkNow, enabled = status != UpdateChecker.Status.CHECKING)
            }
        }
    }
}
