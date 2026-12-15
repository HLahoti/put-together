package com.example.puttogether.sound

import kotlinx.serialization.Serializable

/**
 * How one event sounds. Defaults live in AppConfig.Sound.CUES; the Sound lab
 * changes them on this device (SoundTuning) and copies them out as code.
 */
@Serializable
data class SoundCue(
    /**
     * What to play, from SoundCatalog: a clip ("jingle/steel_03",
     * "impact/wood_light_2"), a group of takes of one sound, played at random
     * ("impact/wood_light"), or "" for silence.
     */
    val sound: String,
    /** Loudness, 0..1, before the player's Volume setting. */
    val volume: Float = 0.6f,
    /** Playback speed: 1 as recorded, 2 an octave up (and twice as short), 0.5 an octave down. */
    val pitch: Float = 1f,
    /** Each play's pitch varies at random by up to this share (0.05 = ±5%), so repeats don't sound mechanical. */
    val jitter: Float = 0.04f,
    /** Wait this long before playing, e.g. to land a jingle with an animation. */
    val delayMs: Int = 0,
) {
    val silent: Boolean get() = sound.isEmpty() || volume <= 0f

    companion object {
        val Silent = SoundCue("", volume = 0f, jitter = 0f)

        const val MIN_PITCH = 0.5f
        const val MAX_PITCH = 2f
        const val MAX_JITTER = 0.3f
        const val MAX_DELAY_MS = 2000
    }
}

/**
 * Plays sound clips: Web Audio in the browser, SoundPool on Android. Chosen
 * in each platform's container. Clip names are SoundCatalog's
 * ("impact/wood_light_2"); [SoundCatalog.file] gives the file.
 */
interface SoundPlayer {
    /** Starts loading [clips] so that their first play isn't late. */
    fun preload(clips: Collection<String>)

    /**
     * Plays [clip] at [volume] (0..1) and [rate] (1 = as recorded), after
     * [delayMs]. Fire and forget: a clip that can't load stays silent.
     */
    fun play(clip: String, volume: Float, rate: Float, delayMs: Int)

    object None : SoundPlayer {
        override fun preload(clips: Collection<String>) = Unit
        override fun play(clip: String, volume: Float, rate: Float, delayMs: Int) = Unit
    }
}
