package com.example.puttogether.web

import com.example.puttogether.sound.SoundCatalog
import com.example.puttogether.sound.SoundPlayer

/**
 * Sound effects through Web Audio, by way of sound.js (loaded by index.html),
 * which fetches the clips from /sounds/ (shared-assets, served with the site).
 */
class WebAudioPlayer : SoundPlayer {

    override fun preload(clips: Collection<String>) {
        if (clips.isNotEmpty()) soundPreload(clips.joinToString("\n") { url(it) })
    }

    override fun play(clip: String, volume: Float, rate: Float, delayMs: Int) =
        soundPlay(url(clip), volume.toDouble(), rate.toDouble(), delayMs)

    /** Absolute, so pages like /play/ID and /r/CODE find them too. */
    private fun url(clip: String) = "/" + SoundCatalog.file(clip)
}

private fun soundPreload(urls: String): Unit =
    js("{ const s = window.putTogetherSound; if (s) s.preload(urls.split('\\n')); }")

private fun soundPlay(url: String, volume: Double, rate: Double, delayMs: Int): Unit =
    js("{ const s = window.putTogetherSound; if (s) s.play(url, volume, rate, delayMs); }")
