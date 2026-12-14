package com.example.puttogether.image

import androidx.compose.ui.graphics.ImageBitmap

/** Turns encoded picture bytes (WebP, JPEG, PNG) into an image: BitmapFactory on Android, Skia in the browser. */
fun interface ImageDecoder {
    /** Null if the bytes aren't a picture this platform can read. */
    fun decode(bytes: ByteArray): ImageBitmap?
}
