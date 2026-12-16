package com.example.puttogether.platform

import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable

actual fun nanoTime(): Long = System.nanoTime()

actual fun uptimeMillis(): Long = SystemClock.uptimeMillis()

actual fun realtimeMillis(): Long = SystemClock.elapsedRealtime()

actual fun Throwable.isOutOfMemory(): Boolean = this is OutOfMemoryError

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)

actual val canBlur: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
