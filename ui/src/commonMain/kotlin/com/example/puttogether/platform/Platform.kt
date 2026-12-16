package com.example.puttogether.platform

import androidx.compose.runtime.Composable

// The few things the shared UI needs from the platform it runs on.

/** Nanoseconds on the clock Compose's frame times use (System.nanoTime on Android). */
expect fun nanoTime(): Long

/** Milliseconds since some fixed point, not counting deep sleep (SystemClock.uptimeMillis on Android). */
expect fun uptimeMillis(): Long

/** Milliseconds since some fixed point, counting deep sleep (SystemClock.elapsedRealtime on Android). */
expect fun realtimeMillis(): Long

/** True for the platform's out-of-memory error, so it can be told apart from other failures. */
expect fun Throwable.isOutOfMemory(): Boolean

/** Handles the system back gesture or button; nothing where there's none. */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)

/** Whether Modifier.blur does anything here (Android 12 and later, and the browser). */
expect val canBlur: Boolean
