package com.example.puttogether.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.puttogether.config.AppConfig
import com.example.puttogether.data.UserSettings
import com.example.puttogether.haptics.HapticEvent
import com.example.puttogether.sound.Feedback
import com.example.puttogether.sound.SoundCatalog
import com.example.puttogether.sound.SoundCue
import com.example.puttogether.sound.SoundGroup
import com.example.puttogether.sound.Sounds
import com.example.puttogether.ui.glass.ActionRow
import com.example.puttogether.ui.glass.ChipRow
import com.example.puttogether.ui.glass.GlassCard
import com.example.puttogether.ui.glass.GlassChip
import com.example.puttogether.ui.glass.GlassHost
import com.example.puttogether.ui.glass.GlassIconButton
import com.example.puttogether.ui.glass.GlassLabel
import com.example.puttogether.ui.glass.GlassShapes
import com.example.puttogether.ui.glass.GlassSlider
import com.example.puttogether.ui.glass.GlassSwitchRow
import com.example.puttogether.ui.glass.LocalHaptics
import com.example.puttogether.ui.glass.PillButton
import com.example.puttogether.ui.theme.LocalAppFonts
import com.example.puttogether.ui.theme.TableBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A workbench for choosing the sound effects, for us rather than players
 * (Settings → Sound lab, in Android debug builds and local web builds only):
 * hear each event, try any clip in the
 * catalog for it, tune loudness, pitch, variation and delay, and copy the
 * result as code for AppConfig.Sound.CUES. Changes apply in the game at once,
 * on this device only, until they are pasted into AppConfig.
 */
@Composable
fun SoundLabScreen(
    sounds: Sounds,
    settings: UserSettings,
    /** Puts text on the clipboard. */
    onCopy: (String) -> Unit,
    onBack: () -> Unit,
) {
    val tuning = sounds.tuning
    val cues by tuning.cues.collectAsState()
    val table by settings.table.collectAsState()
    val soundsOn by settings.soundsOn.collectAsState()
    val volume by settings.soundVolume.collectAsState()
    var event by remember { mutableStateOf(HapticEvent.SNAP) }
    val cue = cues[event] ?: SoundCue.Silent
    var shelf by remember { mutableStateOf(shelfOf(cue.sound) ?: SoundCatalog.shelves.first()) }
    var expanded by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun edit(change: SoundCue) = tuning.set(event, change)

    /** [sound] as this event would play it (an audible volume if the event is silent now). */
    fun withSound(sound: String) = cue.copy(sound = sound, volume = if (cue.volume <= 0f) 0.6f else cue.volume)

    fun use(sound: String) {
        edit(withSound(sound))
        sounds.preloadCues()
        sounds.preview(tuning.cue(event))
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2000)
            copied = false
        }
    }

    // Buttons here vibrate but stay quiet: their tap sound would talk over the clip being tried.
    val outer = LocalHaptics.current
    CompositionLocalProvider(LocalHaptics provides ((outer as? Feedback)?.haptics ?: outer)) {
        GlassHost(background = { mod -> TableBackground(table, mod) }) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                    Text("Sound lab", style = MaterialTheme.typography.headlineSmall, color = AppConfig.Palette.OnGlass)
                }
                val cardMod = Modifier.fillMaxWidth().widthIn(max = 560.dp)

                // ── Events ───────────────────────────────────────────────
                GlassCard(cardMod) {
                    GlassLabel("Events")
                    Hint("Tap one to hear it and tune it. • marks a change from the app's defaults.")
                    ChipRow {
                        HapticEvent.entries.forEach { e ->
                            val mark = if (tuning.isChanged(e)) " •" else ""
                            GlassChip(labelOf(e) + mark, e == event, onClick = {
                                event = e
                                expanded = null
                                shelfOf(tuning.cue(e).sound)?.let { shelf = it }
                                sounds.preview(tuning.cue(e))
                            })
                        }
                    }
                    ActionRow(alignment = Alignment.Start) {
                        PillButton("Play a solve", onClick = {
                            scope.launch {
                                var at = 0
                                for ((time, e) in DEMO) {
                                    delay((time - at).toLong())
                                    at = time
                                    sounds.preview(tuning.cue(e))
                                }
                            }
                        }, icon = Icons.Rounded.PlayArrow)
                    }
                    GlassSwitchRow("Sounds in the game", soundsOn, settings::setSoundsOn, hint = if (soundsOn) null else "Off: only this lab plays sounds")
                    GlassSlider(
                        "Volume (all sounds)", "${(volume * 100).roundToInt()}%", volume,
                        onValueChange = settings::setSoundVolume,
                        valueRange = 0.05f..1f,
                        onValueChangeFinished = { sounds.preview(cue) },
                    )
                }

                // ── The selected event's cue ─────────────────────────────
                GlassCard(cardMod) {
                    GlassLabel(labelOf(event))
                    Hint(descriptionOf(event))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (cue.sound.isEmpty()) "Silent" else cue.sound,
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = LocalAppFonts.current.code),
                                color = AppConfig.Palette.OnGlass,
                            )
                            val takes = SoundCatalog.group(cue.sound)?.clips?.size ?: 0
                            if (takes > 1) Hint("$takes takes, one at random each time")
                        }
                        GlassIconButton(Icons.Rounded.PlayArrow, "Play", { sounds.preview(cue) }, enabled = !cue.silent)
                    }
                    GlassSlider(
                        "Loudness", "${(cue.volume * 100).roundToInt()}%", cue.volume,
                        onValueChange = { edit(cue.copy(volume = it)) },
                        onValueChangeFinished = { sounds.preview(tuning.cue(event)) },
                    )
                    GlassSlider(
                        "Pitch", "×" + twoDecimals(cue.pitch), cue.pitch,
                        onValueChange = { edit(cue.copy(pitch = it)) },
                        valueRange = SoundCue.MIN_PITCH..SoundCue.MAX_PITCH,
                        onValueChangeFinished = { sounds.preview(tuning.cue(event)) },
                    )
                    GlassSlider(
                        "Pitch variation", "±${(cue.jitter * 100).roundToInt()}%", cue.jitter,
                        onValueChange = { edit(cue.copy(jitter = it)) },
                        valueRange = 0f..SoundCue.MAX_JITTER,
                        onValueChangeFinished = { sounds.preview(tuning.cue(event)) },
                    )
                    GlassSlider(
                        "Delay", "${cue.delayMs} ms", cue.delayMs.toFloat(),
                        onValueChange = { edit(cue.copy(delayMs = it.roundToInt())) },
                        valueRange = 0f..SoundCue.MAX_DELAY_MS.toFloat(),
                        onValueChangeFinished = { sounds.preview(tuning.cue(event)) },
                    )
                    ActionRow {
                        PillButton("Silent", onClick = { edit(cue.copy(sound = "")) }, icon = Icons.AutoMirrored.Rounded.VolumeOff, enabled = cue.sound.isNotEmpty())
                        PillButton("Reset", onClick = {
                            tuning.reset(event)
                            sounds.preview(tuning.cue(event))
                        }, icon = Icons.Rounded.Restore, enabled = tuning.isChanged(event))
                    }
                }

                // ── The catalog ──────────────────────────────────────────
                GlassCard(cardMod) {
                    GlassLabel("Sounds for ${labelOf(event).lowercase()}")
                    Hint("Play tries it with this event's loudness and pitch; Use gives it to the event.")
                    ChipRow {
                        SoundCatalog.shelves.forEach { s ->
                            GlassChip(s, s == shelf, onClick = { shelf = s; expanded = null })
                        }
                    }
                    SoundCatalog.groups.filter { it.shelf == shelf }.forEach { group ->
                        GroupRow(
                            group = group,
                            current = cue.sound,
                            expanded = expanded == group.id,
                            onExpand = { expanded = if (expanded == group.id) null else group.id },
                            onPlay = { sounds.preview(withSound(it)) },
                            onUse = ::use,
                        )
                    }
                }

                // ── Keeping them ─────────────────────────────────────────
                GlassCard(cardMod) {
                    GlassLabel("Keep them")
                    Hint(
                        "Changes apply in the game straight away, on this device only. To ship them, copy them and " +
                            "paste over CUES in AppConfig.Sound (ui/src/commonMain/…/config/AppConfig.kt).",
                    )
                    ActionRow(alignment = Alignment.Start) {
                        PillButton(if (copied) "Copied" else "Copy as code", onClick = {
                            onCopy(tuning.asCode())
                            copied = true
                        }, icon = Icons.Rounded.ContentCopy, accent = true)
                        PillButton("Reset all", onClick = { tuning.resetAll(); sounds.preloadCues() }, icon = Icons.Rounded.Restore, enabled = tuning.anyChanged)
                    }
                    SelectionContainer {
                        Text(
                            tuning.asCode(),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = LocalAppFonts.current.code),
                            color = AppConfig.Palette.OnGlassDim,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(GlassShapes.Small)
                                .background(AppConfig.Palette.OnGlass.copy(alpha = 0.06f))
                                .padding(12.dp),
                        )
                    }
                }
            }
        }
    }
}

/** A catalog entry: play, use, and for a group of takes, each take on its own. */
@Composable
private fun GroupRow(
    group: SoundGroup,
    current: String,
    expanded: Boolean,
    onExpand: () -> Unit,
    onPlay: (String) -> Unit,
    onUse: (String) -> Unit,
) {
    val takes = group.clips.size > 1
    SoundRow(
        name = group.label,
        detail = when {
            current == group.id -> "In use" + if (takes) " · ${group.clips.size} takes" else ""
            takes -> "${group.clips.size} takes" + if (expanded) "" else " · tap to try each"
            group.clips.first() == current -> "In use"
            else -> null
        },
        inUse = current == group.id,
        onTapName = if (takes) onExpand else null,
        onPlay = { onPlay(group.id) },
        onUse = { onUse(group.id) },
    )
    if (takes && expanded) {
        group.clips.forEach { clip ->
            SoundRow(
                name = "   take " + clip.substringAfterLast('_'),
                detail = if (clip == current) "In use, on its own" else null,
                inUse = clip == current,
                onTapName = null,
                onPlay = { onPlay(clip) },
                onUse = { onUse(clip) },
            )
        }
    }
}

@Composable
private fun SoundRow(
    name: String,
    detail: String?,
    inUse: Boolean,
    onTapName: (() -> Unit)?,
    onPlay: () -> Unit,
    onUse: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassIconButton(Icons.Rounded.PlayArrow, "Play $name", onPlay, glass = false, size = 40.dp)
        Column(
            Modifier
                .weight(1f)
                .clip(GlassShapes.Small)
                .then(if (onTapName != null) Modifier.clickable(onClick = onTapName) else Modifier)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(
                name,
                style = MaterialTheme.typography.labelLarge,
                color = if (inUse) AppConfig.Palette.Accent else AppConfig.Palette.OnGlass,
            )
            if (detail != null) Text(detail, style = MaterialTheme.typography.labelMedium, color = AppConfig.Palette.OnGlassDim)
        }
        if (!inUse) PillButton("Use", onClick = onUse)
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = AppConfig.Palette.OnGlassDim)
}

/** The shelf holding [sound] (a group or a single take), if it's in the catalog. */
private fun shelfOf(sound: String): String? =
    (SoundCatalog.group(sound) ?: SoundCatalog.groups.firstOrNull { sound in it.clips })?.shelf

private fun twoDecimals(v: Float): String {
    val cents = (v * 100).roundToInt()
    return "${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
}

/** A short solve, ms from the start: how the cues sound next to each other. */
private val DEMO = listOf(
    0 to HapticEvent.PICK_UP,
    380 to HapticEvent.SNAP,
    900 to HapticEvent.PICK_UP,
    1250 to HapticEvent.MULTI_SNAP,
    1800 to HapticEvent.PICK_UP,
    2150 to HapticEvent.LOCK,
    2600 to HapticEvent.BORDER_DONE,
    4000 to HapticEvent.PICK_UP,
    4350 to HapticEvent.SNAP,
    4900 to HapticEvent.COMPLETE,
)

private fun labelOf(e: HapticEvent): String = when (e) {
    HapticEvent.TAP -> "Tap"
    HapticEvent.PICK_UP -> "Pick up"
    HapticEvent.SNAP -> "Snap"
    HapticEvent.MULTI_SNAP -> "Multi snap"
    HapticEvent.LOCK -> "Lock"
    HapticEvent.BORDER_DONE -> "Border done"
    HapticEvent.COMPLETE -> "Complete"
    HapticEvent.DENIED -> "Denied"
    HapticEvent.PLAYER_JOINED -> "Player joined"
}

private fun descriptionOf(e: HapticEvent): String = when (e) {
    HapticEvent.TAP -> "Any button, chip or switch, and a piece dropped without joining anything. Plays often: keep it soft."
    HapticEvent.PICK_UP -> "A piece or group is picked up."
    HapticEvent.SNAP -> "A piece joins its neighbour. The sound heard most in a game."
    HapticEvent.MULTI_SNAP -> "One drop joins several pieces at once."
    HapticEvent.LOCK -> "A piece locks into the frame."
    HapticEvent.BORDER_DONE -> "The whole border is joined."
    HapticEvent.COMPLETE -> "The puzzle is finished; the picture fades in over ${AppConfig.Motion.REVEAL_MS} ms."
    HapticEvent.DENIED -> "That piece is held by someone else, or an action failed."
    HapticEvent.PLAYER_JOINED -> "Someone joined the room."
}
