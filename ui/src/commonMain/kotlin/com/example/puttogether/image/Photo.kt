package com.example.puttogether.image

import androidx.compose.ui.graphics.ImageBitmap

/**
 * A photo the player picked, not read yet: a content Uri on Android, a File
 * from the file picker in the browser. Each platform's picker makes these.
 */
fun interface Photo {
    /** Reads the photo upright, with its long edge at most [maxEdge] px. Throws if it isn't a readable picture. */
    suspend fun decode(maxEdge: Int): ImageBitmap
}
