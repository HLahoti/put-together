package com.example.puttogether.sound

import com.example.puttogether.config.AppConfig
import com.example.puttogether.data.UserSettings
import com.example.puttogether.haptics.HapticEvent
import com.example.puttogether.haptics.Haptics
import kotlin.random.Random
import kotlin.time.TimeSource

/**
 * Sound effects: turns events into cues ([SoundTuning]) and cues into clips
 * for the platform's [SoundPlayer], minding the Sounds and Volume settings.
 */
class Sounds(
    private val player: SoundPlayer,
    private val settings: UserSettings,
    val tuning: SoundTuning,
    private val random: Random = Random.Default,
) {
    private val clock = TimeSource.Monotonic.markNow()
    private val lastPlayed = HashMap<HapticEvent, Long>()

    /** The take each group played last, so a group never repeats a take twice running. */
    private val lastTake = HashMap<String, String>()

    init {
        preloadCues()
    }

    /** Plays [event]'s cue, unless sounds are off or the same event just played. */
    fun play(event: HapticEvent) {
        if (!settings.soundsOn.value) return
        val now = clock.elapsedNow().inWholeMilliseconds
        val last = lastPlayed[event]
        if (last != null && now - last < AppConfig.Sound.MIN_GAP_MS) return
        lastPlayed[event] = now
        play(tuning.cue(event), settings.soundVolume.value)
    }

    /** Plays [cue] whatever the Sounds switch says (the lab and the Volume slider use this). */
    fun preview(cue: SoundCue) = play(cue, settings.soundVolume.value)

    /** Loads every clip the current cues use, e.g. after the lab changed them. */
    fun preloadCues() {
        player.preload(tuning.cues.value.values.flatMap { SoundCatalog.resolve(it.sound) }.toSet())
    }

    private fun play(cue: SoundCue, masterVolume: Float) {
        if (cue.silent) return
        val clip = pick(cue.sound) ?: return
        val jitter = if (cue.jitter > 0f) (random.nextFloat() * 2f - 1f) * cue.jitter else 0f
        val rate = (cue.pitch * (1f + jitter)).coerceIn(SoundCue.MIN_PITCH, SoundCue.MAX_PITCH)
        val volume = (cue.volume * masterVolume).coerceIn(0f, 1f)
        if (volume <= 0f) return
        player.play(clip, volume, rate, cue.delayMs)
    }

    private fun pick(sound: String): String? {
        val clips = SoundCatalog.resolve(sound)
        if (clips.size <= 1) return clips.firstOrNull()
        val previous = lastTake[sound]
        val clip = clips.filter { it != previous }.random(random)
        lastTake[sound] = clip
        return clip
    }
}

/**
 * What screens get as their [Haptics]: each event is felt ([haptics]) and
 * heard ([sounds]). The events already say what happened, so sounds needed no
 * changes in the screens that fire them.
 */
class Feedback(val haptics: Haptics, val sounds: Sounds) : Haptics {
    override fun play(event: HapticEvent) {
        haptics.play(event)
        sounds.play(event)
    }
}
