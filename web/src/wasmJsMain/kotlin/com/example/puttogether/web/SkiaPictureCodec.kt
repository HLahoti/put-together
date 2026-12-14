package com.example.puttogether.web

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.IntRect
import com.example.puttogether.image.PictureCodec
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import kotlin.math.max
import kotlin.math.roundToInt

/** Pictures in the browser, all on Skia (the engine Compose draws with). */
object SkiaPictureCodec : PictureCodec {

    override fun decode(bytes: ByteArray): ImageBitmap? =
        runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()

    override fun crop(image: ImageBitmap, rect: IntRect): ImageBitmap {
        val left = rect.left.coerceIn(0, image.width - 1)
        val top = rect.top.coerceIn(0, image.height - 1)
        val right = rect.right.coerceIn(left + 1, image.width)
        val bottom = rect.bottom.coerceIn(top + 1, image.height)
        if (left == 0 && top == 0 && right == image.width && bottom == image.height) return image
        return redraw(image, Rect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat()), right - left, bottom - top, SamplingMode.DEFAULT)
    }

    override fun scaleDown(image: ImageBitmap, maxEdge: Int): ImageBitmap {
        val edge = max(image.width, image.height)
        if (edge <= maxEdge) return image
        val k = maxEdge.toFloat() / edge
        val w = (image.width * k).roundToInt().coerceAtLeast(1)
        val h = (image.height * k).roundToInt().coerceAtLeast(1)
        // Mipmaps average every source pixel, so big reductions don't shimmer.
        return redraw(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()), w, h, FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR))
    }

    override fun encodeWebp(image: ImageBitmap, quality: Int): ByteArray {
        val skia = Image.makeFromBitmap(image.asSkiaBitmap())
        val data = skia.encodeToData(EncodedImageFormat.WEBP, quality) ?: error("WebP encoding isn't available")
        return data.bytes
    }

    /** [src] of [image], drawn into a new [width] × [height] picture. */
    private fun redraw(image: ImageBitmap, src: Rect, width: Int, height: Int, sampling: SamplingMode): ImageBitmap {
        val source = Image.makeFromBitmap(image.asSkiaBitmap())
        val surface = Surface.makeRasterN32Premul(width, height)
        surface.canvas.drawImageRect(source, src, Rect.makeWH(width.toFloat(), height.toFloat()), sampling, null, true)
        val out = Bitmap()
        out.allocN32Pixels(width, height)
        surface.readPixels(out, 0, 0)
        return out.asComposeImageBitmap()
    }
}
