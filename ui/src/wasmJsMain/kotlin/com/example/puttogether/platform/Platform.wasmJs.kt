package com.example.puttogether.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

private fun performanceNow(): Double = js("performance.now()")

// Compose's frame times in the browser come from requestAnimationFrame,
// which counts from the same origin as performance.now().
actual fun nanoTime(): Long = (performanceNow() * 1_000_000.0).toLong()

actual fun uptimeMillis(): Long = performanceNow().toLong()

actual fun realtimeMillis(): Long = performanceNow().toLong()

actual fun Throwable.isOutOfMemory(): Boolean = false

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val current by rememberUpdatedState(onBack)
    DisposableEffect(enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        val handler: () -> Unit = { current() }
        BrowserBack.handlers.add(handler)
        onDispose { BrowserBack.handlers.remove(handler) }
    }
}

actual val canBlur: Boolean = true

/**
 * The browser's back button, as screens see it: the web app's navigator calls
 * [handle] first, and only goes back a screen when no screen wants the press
 * (as Android's back dispatcher does).
 */
object BrowserBack {
    internal val handlers = mutableListOf<() -> Unit>()

    /** Lets the most recently added handler take the press; false if there's none. */
    fun handle(): Boolean {
        val handler = handlers.lastOrNull() ?: return false
        handler()
        return true
    }
}
