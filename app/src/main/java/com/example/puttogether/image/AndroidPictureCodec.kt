package com.example.puttogether.image

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pictures on android.graphics, through [ImageNormalizer]. */
object AndroidPictureCodec : PictureCodec {

    override fun decode(bytes: ByteArray): ImageBitmap? =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
            ?.asImageBitmap()

    override fun crop(image: ImageBitmap, rect: IntRect): ImageBitmap =
        ImageNormalizer.crop(image.asAndroidBitmap(), Rect(rect.left, rect.top, rect.right, rect.bottom)).asImageBitmap()

    override fun scaleDown(image: ImageBitmap, maxEdge: Int): ImageBitmap =
        ImageNormalizer.scaleDown(image.asAndroidBitmap(), maxEdge).asImageBitmap()

    override fun encodeWebp(image: ImageBitmap, quality: Int): ByteArray =
        ImageNormalizer.encodeWebp(image.asAndroidBitmap(), quality)
}

/** A photo from the system photo picker. */
class UriPhoto(private val resolver: ContentResolver, private val uri: Uri) : Photo {
    override suspend fun decode(maxEdge: Int): ImageBitmap =
        withContext(Dispatchers.IO) { ImageNormalizer.decode(resolver, uri, maxEdge).asImageBitmap() }
}
