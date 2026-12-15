package com.example.puttogether.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.puttogether.config.AppConfig

/**
 * Sound effects through [SoundPool]: clips (shared-assets/sounds, shipped as
 * assets) are decoded into memory once and start without delay. Loading is
 * asynchronous; a clip asked for while it loads plays when ready, unless by
 * then it's too late to belong to what happened. Nothing plays while the app
 * is in the background (another player joining a room, say).
 *
 * Uses the media volume, like games do. Call from the main thread.
 */
class SoundPoolPlayer(context: Context) : SoundPlayer {

    private val assets = context.applicationContext.assets
    private val main = Handler(Looper.getMainLooper())

    private val pool = SoundPool.Builder()
        .setMaxStreams(AppConfig.Sound.MAX_VOICES)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    /** Clip → SoundPool sample id; 0 when the clip couldn't be opened. */
    private val samples = HashMap<String, Int>()
    private val ready = HashSet<Int>()
    private val waiting = HashMap<Int, MutableList<Request>>()

    private class Request(val volume: Float, val rate: Float, val delayMs: Int, val askedAt: Long)

    init {
        pool.setOnLoadCompleteListener { _, sample, status ->
            main.post {
                val requests = waiting.remove(sample).orEmpty()
                if (status != 0) return@post
                ready += sample
                val now = SystemClock.uptimeMillis()
                for (r in requests) {
                    val late = (now - r.askedAt).toInt()
                    if (late <= r.delayMs + LATE_MS) start(sample, r.volume, r.rate, (r.delayMs - late).coerceAtLeast(0))
                }
            }
        }
    }

    override fun preload(clips: Collection<String>) {
        clips.forEach(::sample)
    }

    override fun play(clip: String, volume: Float, rate: Float, delayMs: Int) {
        if (!inForeground()) return
        val sample = sample(clip)
        if (sample == 0) return
        if (sample in ready) {
            start(sample, volume, rate, delayMs)
        } else {
            waiting.getOrPut(sample) { mutableListOf() } += Request(volume, rate, delayMs, SystemClock.uptimeMillis())
        }
    }

    private fun sample(clip: String): Int = samples.getOrPut(clip) {
        try {
            assets.openFd(SoundCatalog.file(clip)).use { pool.load(it, 1) }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't open sound $clip", e)
            0
        }
    }

    private fun start(sample: Int, volume: Float, rate: Float, delayMs: Int) {
        val v = volume.coerceIn(0f, 1f)
        val r = rate.coerceIn(0.5f, 2f)
        val go = Runnable { if (inForeground()) pool.play(sample, v, v, 1, 0, r) }
        if (delayMs > 0) main.postDelayed(go, delayMs.toLong()) else go.run()
    }

    private fun inForeground(): Boolean =
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    private companion object {
        const val TAG = "SoundPoolPlayer"

        /** A clip still loading this long after its moment is skipped. */
        const val LATE_MS = 400
    }
}
