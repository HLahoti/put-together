package com.example.puttogether.image

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntRect

/**
 * Everything the shared screens do to pictures besides drawing them: read,
 * crop, shrink and save as WebP. android.graphics on Android, Skia in the
 * browser. Re-encoding drops a photo's EXIF data, so its location never
 * leaves the device when it's shared to a room.
 */
interface PictureCodec : ImageDecoder {

    /** The part of [image] inside [rect] (clamped to the image). */
    fun crop(image: ImageBitmap, rect: IntRect): ImageBitmap

    /** [image] with its long edge at most [maxEdge] px; the same image if it's already that small. */
    fun scaleDown(image: ImageBitmap, maxEdge: Int): ImageBitmap

    /** Lossy WebP at [quality] (0–100). */
    fun encodeWebp(image: ImageBitmap, quality: Int): ByteArray
}
