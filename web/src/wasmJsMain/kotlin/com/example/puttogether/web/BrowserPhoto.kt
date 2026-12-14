package com.example.puttogether.web

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import com.example.puttogether.image.Photo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import kotlin.js.Promise

/**
 * A photo from the browser's file picker. The browser decodes it: it reads
 * every format it knows (JPEG, PNG, WebP, HEIC on Safari, AVIF…), turns it
 * upright from its EXIF orientation, and shrinks it, before the pixels cross
 * into Skia.
 */
class BrowserPhoto internal constructor(private val file: JsAny) : Photo {

    override suspend fun decode(maxEdge: Int): ImageBitmap {
        val decoded = decodeFile(file, maxEdge).await<JsAny>()
        val width = intProp(decoded, "w")
        val height = intProp(decoded, "h")
        val rgba = rgbaWordsToBytes(jsProp(decoded, "words"), width * height)
        val info = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
        val bitmap = Bitmap()
        if (!bitmap.installPixels(info, rgba, width * 4)) error("Couldn't read that picture.")
        return bitmap.asComposeImageBitmap()
    }
}

/**
 * Opens the browser's file picker for one image. Call it straight from a click,
 * so the browser lets it open. [onPicked] isn't called if the player cancels.
 */
internal fun pickPhoto(scope: CoroutineScope, onPicked: (BrowserPhoto) -> Unit) {
    // Opened here, synchronously; only the wait for the choice is a coroutine.
    val choice = chooseFile()
    scope.launch {
        val file = choice.await<JsAny?>() ?: return@launch
        onPicked(BrowserPhoto(file))
    }
}

/** Must run inside the click that asked for it: browsers only open pickers for a user gesture. */
private fun chooseFile(): Promise<JsAny?> = js(
    """new Promise(resolve => {
        const input = document.createElement('input');
        input.type = 'file';
        input.accept = 'image/*';
        input.style.display = 'none';
        document.body.appendChild(input);
        const done = file => { input.remove(); resolve(file); };
        input.addEventListener('change', () => done(input.files && input.files.length ? input.files[0] : null));
        input.addEventListener('cancel', () => done(null));
        input.click();
    })""",
)

/** Decodes [file] upright and no larger than [maxEdge]: { w, h, words: Int32Array of RGBA pixels }. */
private fun decodeFile(file: JsAny, maxEdge: Int): Promise<JsAny> = js(
    """createImageBitmap(file, { imageOrientation: 'from-image' }).then(bmp => {
        const s = Math.min(1, maxEdge / Math.max(bmp.width, bmp.height));
        const w = Math.max(1, Math.round(bmp.width * s));
        const h = Math.max(1, Math.round(bmp.height * s));
        const canvas = new OffscreenCanvas(w, h);
        const g = canvas.getContext('2d');
        g.imageSmoothingEnabled = true;
        g.imageSmoothingQuality = 'high';
        g.drawImage(bmp, 0, 0, w, h);
        bmp.close();
        const data = g.getImageData(0, 0, w, h);
        return { w: w, h: h, words: new Int32Array(data.data.buffer) };
    })""",
)

private fun intProp(o: JsAny, name: String): Int = js("o[name]")

private fun jsProp(o: JsAny, name: String): JsAny = js("o[name]")
