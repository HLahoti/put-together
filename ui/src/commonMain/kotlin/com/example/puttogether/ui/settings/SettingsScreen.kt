package com.example.puttogether.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.model.StartLayout
import com.example.puttogether.data.GlassMode
import com.example.puttogether.data.TableStyle
import com.example.puttogether.data.UserSettings
import com.example.puttogether.haptics.HapticEvent
import com.example.puttogether.ui.glass.ChipRow
import com.example.puttogether.ui.glass.GlassCard
import com.example.puttogether.ui.glass.GlassChip
import com.example.puttogether.ui.glass.GlassHost
import com.example.puttogether.ui.glass.GlassIconButton
import com.example.puttogether.ui.glass.GlassLabel
import com.example.puttogether.ui.glass.GlassSlider
import com.example.puttogether.ui.glass.GlassSwitchRow
import com.example.puttogether.ui.glass.LocalHaptics
import com.example.puttogether.ui.glass.PillButton
import com.example.puttogether.ui.brand.AppLogo
import com.example.puttogether.ui.theme.TableBackground
import com.example.puttogether.ui.update.UpdatesSettingsCard
import com.example.puttogether.update.UpdateChecker

@Composable
fun SettingsScreen(
    settings: UserSettings,
    /** Shown at the bottom, e.g. "1.1". */
    version: String,
    /** False where there's no vibration motor (browsers): the haptics settings are hidden. */
    hasHaptics: Boolean,
    onBack: () -> Unit,
    /** New-version checks (Android); null hides the Updates card (browsers are always up to date). */
    updates: UpdateChecker? = null,
    /** Opens the Sound lab, a tool for us, not players: debug builds and local web builds only; null hides it. */
    onSoundLab: (() -> Unit)? = null,
) {
    val table by settings.table.collectAsState()
    val hapticsOn by settings.hapticsOn.collectAsState()
    val strength by settings.hapticStrength.collectAsState()
    val glass by settings.glassMode.collectAsState()
    val snap by settings.snapStrength.collectAsState()
    val ghost by settings.ghostOpacity.collectAsState()
    val timer by settings.showTimer.collectAsState()
    val rotation by settings.defaultRotation.collectAsState()
    val start by settings.defaultStart.collectAsState()
    val frame by settings.defaultFrame.collectAsState()
    val soundsOn by settings.soundsOn.collectAsState()
    val soundVolume by settings.soundVolume.collectAsState()
    val haptics = LocalHaptics.current

    GlassHost(background = { mod -> TableBackground(table, mod) }) {
        Column(
            Modifier
                .fillMaxSize()
                // Bars outside the scroll, so content never slides under the status bar.
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                Text("Settings", style = MaterialTheme.typography.headlineSmall, color = AppConfig.Palette.OnGlass)
            }
            val cardMod = Modifier.fillMaxWidth().widthIn(max = 560.dp)

            GlassCard(cardMod) {
                GlassLabel("Feel")
                if (hasHaptics) GlassSwitchRow("Haptics", hapticsOn, settings::setHapticsOn)
                if (hasHaptics && hapticsOn) {
                    GlassSlider(
                        "Haptic strength", "${(strength * 100).toInt()}%", strength,
                        onValueChange = settings::setHapticStrength,
                        valueRange = 0.1f..1f,
                        onValueChangeFinished = { haptics.play(HapticEvent.SNAP) },
                    )
                }
                GlassSlider(
                    "Snap strength",
                    when {
                        snap < 0.85f -> "Precise"
                        snap < 1.2f -> "Normal"
                        else -> "Forgiving"
                    },
                    snap,
                    onValueChange = settings::setSnapStrength,
                    valueRange = 0.6f..1.6f,
                )
            }

            GlassCard(cardMod) {
                GlassLabel("Sound")
                GlassSwitchRow("Sounds", soundsOn, settings::setSoundsOn)
                if (soundsOn) {
                    GlassSlider(
                        "Volume", "${(soundVolume * 100).toInt()}%", soundVolume,
                        onValueChange = settings::setSoundVolume,
                        valueRange = 0.05f..1f,
                        onValueChangeFinished = { haptics.play(HapticEvent.SNAP) },
                    )
                }
                if (onSoundLab != null) PillButton("Sound lab", onClick = onSoundLab, icon = Icons.Rounded.Tune)
            }

            GlassCard(cardMod) {
                GlassLabel("Look")
                Text("Table", style = MaterialTheme.typography.labelLarge, color = AppConfig.Palette.OnGlass)
                ChipRow {
                    TableStyle.entries.forEach { t -> GlassChip(t.label, table == t, onClick = { settings.setTable(t) }) }
                }
                Text("Glass", style = MaterialTheme.typography.labelLarge, color = AppConfig.Palette.OnGlass)
                ChipRow {
                    GlassChip("Liquid", glass == GlassMode.AUTO, onClick = { settings.setGlassMode(GlassMode.AUTO) })
                    GlassChip("Frosted", glass == GlassMode.FROSTED, onClick = { settings.setGlassMode(GlassMode.FROSTED) })
                    GlassChip("Solid", glass == GlassMode.SOLID, onClick = { settings.setGlassMode(GlassMode.SOLID) })
                }
                GlassSlider(
                    "Picture in the frame",
                    if (ghost <= 0.01f) "Off" else "${(ghost * 100).toInt()}%",
                    ghost,
                    onValueChange = settings::setGhostOpacity,
                    valueRange = 0f..0.6f,
                )
                GlassSwitchRow("Show timer", timer, settings::setShowTimer)
            }

            GlassCard(cardMod) {
                GlassLabel("New puzzles start with")
                GlassSwitchRow("Rotate pieces", rotation, settings::setDefaultRotation)
                GlassSwitchRow(
                    "Start in the tray", start == StartLayout.TRAY,
                    { settings.setDefaultStart(if (it) StartLayout.TRAY else StartLayout.SCATTER) },
                )
                GlassSwitchRow("Frame", frame, settings::setDefaultFrame)
            }

            if (updates != null) UpdatesSettingsCard(updates, settings, version, cardMod)

            Row(cardMod.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(AppLogo, contentDescription = null, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Put Together $version",
                    style = MaterialTheme.typography.labelMedium,
                    color = AppConfig.Palette.OnGlassFaint,
                )
            }
        }
    }
}
