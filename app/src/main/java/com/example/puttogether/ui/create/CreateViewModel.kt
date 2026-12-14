package com.example.puttogether.ui.create

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.cut.CutGenerators
import com.example.puttogether.core.cut.GridSizer
import com.example.puttogether.core.model.CutSpec
import com.example.puttogether.core.model.CutStyle
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.core.model.StartLayout
import com.example.puttogether.core.rng.SplitMix64
import com.example.puttogether.data.PuzzleLibrary
import com.example.puttogether.data.UserSettings
import com.example.puttogether.image.ImageNormalizer
import com.example.puttogether.image.SampleArt
import com.example.puttogether.render.toPath
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import kotlin.math.min
import kotlin.math.roundToInt

/** Crop shapes offered on the Create screen. null ratio = the photo's own. */
enum class AspectChoice(val label: String, val ratio: Double?) {
    ORIGINAL("Photo", null),
    SQUARE("1:1", 1.0),
    LANDSCAPE("4:3", 4.0 / 3),
    PORTRAIT("3:4", 3.0 / 4),
    WIDE("16:9", 16.0 / 9),
    TALL("9:16", 9.0 / 16),
}

/** Where the picture for a new puzzle comes from. */
sealed interface PictureSource {
    data class Photo(val uri: Uri) : PictureSource
    data class Sample(val id: Int) : PictureSource
}

/**
 * Turns a picture into a puzzle: crop, piece count, piece shapes. A live cut
 * overlay shows exactly the pieces that will be made.
 */
class CreateViewModel(
    private val source: PictureSource,
    private val resolver: ContentResolver,
    private val library: PuzzleLibrary,
    private val cuts: CutGenerators,
    settings: UserSettings,
    maxPieces: Int,
) : ViewModel() {

    var picture: Bitmap? by mutableStateOf(null)
        private set
    var error: String? by mutableStateOf(null)
        private set
    var creating by mutableStateOf(false)
        private set

    val counts: List<Int> = GridSizer.presetsUpTo(min(maxPieces, AppConfig.Pieces.MAX_SOLO))

    var aspect by mutableStateOf(AspectChoice.ORIGINAL)
        private set
    /** 1 = the largest crop of the chosen shape; larger zooms in. */
    var zoom by mutableFloatStateOf(1f)
        private set
    /** Crop centre, as a fraction of the picture's width and height. */
    var centerX by mutableFloatStateOf(0.5f)
        private set
    var centerY by mutableFloatStateOf(0.5f)
        private set

    var countIndex by mutableIntStateOf(
        counts.indexOfFirst { it >= AppConfig.Pieces.DEFAULT_COUNT }.let { if (it < 0) counts.lastIndex else it },
    )
    var style by mutableStateOf(CutStyle.CLASSIC)
    var variation by mutableFloatStateOf(AppConfig.Pieces.DEFAULT_VARIATION.toFloat())
    var rotation by mutableStateOf(settings.defaultRotation.value)
    var startInTray by mutableStateOf(settings.defaultStart.value == StartLayout.TRAY)
    var frame by mutableStateOf(settings.defaultFrame.value)
    var seed by mutableLongStateOf(SplitMix64.randomSeed())
        private set

    /** Outline of every piece, in puzzle units (width = columns). */
    var preview: CutPreview? by mutableStateOf(null)
        private set

    class CutPreview(val path: Path, val width: Float, val rows: Int, val cols: Int)

    init {
        viewModelScope.launch {
            try {
                picture = withContext(Dispatchers.IO) {
                    when (source) {
                        is PictureSource.Photo -> ImageNormalizer.decode(resolver, source.uri, AppConfig.Image.MAX_LOCAL_EDGE)
                        is PictureSource.Sample -> SampleArt.render(source.id)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Couldn't open that picture."
            } catch (e: OutOfMemoryError) {
                error = "That picture is too large to open."
            }
        }
        viewModelScope.launch {
            snapshotFlow { PreviewKey(picture != null, cropAspect(), counts[countIndex], style, variation, seed) }
                .collectLatest { key ->
                    if (!key.ready) return@collectLatest
                    delay(90)
                    preview = withContext(Dispatchers.Default) { buildPreview(key) }
                }
        }
    }

    private data class PreviewKey(
        val ready: Boolean,
        val aspect: Double,
        val count: Int,
        val style: CutStyle,
        val variation: Float,
        val seed: Long,
    )

    private fun buildPreview(k: PreviewKey): CutPreview {
        val grid = GridSizer.grid(k.count, k.aspect)
        val spec = specFor(grid, k.aspect, "")
        val cut = cuts.generate(spec)
        val path = Path()
        cut.pieces.forEach { path.addPath(it.outline.toPath()) }
        return CutPreview(path, cut.width.toFloat(), grid.rows, grid.cols)
    }

    val grid: GridSizer.Grid get() = GridSizer.grid(counts[countIndex], cropAspect())

    /** Width / height of the crop. */
    fun cropAspect(): Double {
        val p = picture ?: return 4.0 / 3
        return aspect.ratio ?: (p.width.toDouble() / p.height)
    }

    /** The crop in picture pixels. */
    fun cropRect(): Rect {
        val p = picture ?: return Rect()
        val a = cropAspect()
        val pw = p.width.toFloat()
        val ph = p.height.toFloat()
        // Largest crop of this shape, then zoomed.
        var w = pw
        var h = (pw / a).toFloat()
        if (h > ph) { h = ph; w = (ph * a).toFloat() }
        w /= zoom; h /= zoom
        val cx = (centerX * pw).coerceIn(w / 2, pw - w / 2)
        val cy = (centerY * ph).coerceIn(h / 2, ph - h / 2)
        return Rect(
            (cx - w / 2).roundToInt(), (cy - h / 2).roundToInt(),
            (cx + w / 2).roundToInt(), (cy + h / 2).roundToInt(),
        )
    }

    fun chooseAspect(a: AspectChoice) {
        aspect = a
        zoom = 1f
    }

    /** Pans the crop by a fraction of its own size, and zooms it. */
    fun moveCrop(dxFraction: Float, dyFraction: Float, zoomBy: Float) {
        val p = picture ?: return
        zoom = (zoom * zoomBy).coerceIn(1f, 4f)
        val r = cropRect()
        val cx = (r.exactCenterX() - dxFraction * r.width()) / p.width
        val cy = (r.exactCenterY() - dyFraction * r.height()) / p.height
        val halfW = r.width() / 2f / p.width
        val halfH = r.height() / 2f / p.height
        centerX = cx.coerceIn(halfW, 1 - halfW)
        centerY = cy.coerceIn(halfH, 1 - halfH)
    }

    fun reroll() {
        seed = SplitMix64.randomSeed()
    }

    private fun specFor(grid: GridSizer.Grid, aspect: Double, hash: String) = PuzzleSpec(
        imageHash = hash,
        aspect = aspect,
        rows = grid.rows,
        cols = grid.cols,
        cut = CutSpec(style = style, seed = seed, variation = variation.toDouble()),
        rotation = rotation,
        frame = frame,
        start = if (startInTray) StartLayout.TRAY else StartLayout.SCATTER,
        layoutSeed = SplitMix64.seedOf(seed, 0x5CA77E2L),
    )

    /** Saves the puzzle to the library, then calls [onCreated] with its id. */
    fun create(onCreated: (String) -> Unit) {
        val p = picture ?: return
        if (creating) return
        creating = true
        viewModelScope.launch {
            try {
                val count = counts[countIndex]
                val id = withContext(Dispatchers.Default) {
                    val cropped = ImageNormalizer.crop(p, cropRect())
                    val scaled = ImageNormalizer.scaleDown(cropped, AppConfig.Image.MAX_LOCAL_EDGE)
                    val bytes = ImageNormalizer.encodeWebp(scaled, AppConfig.Image.LOCAL_WEBP_QUALITY)
                    // The stored picture's exact shape, so pieces line up with its pixels.
                    val aspect = scaled.width.toDouble() / scaled.height
                    val spec = specFor(GridSizer.grid(count, aspect), aspect, ImageNormalizer.sha256(bytes))
                    val thumb = ImageNormalizer.scaleDown(scaled, AppConfig.Image.THUMB_EDGE)
                    val source = if (source is PictureSource.Sample) "sample" else "photo"
                    library.create(spec, bytes, thumb, source).id
                }
                onCreated(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Couldn't save the puzzle."
                creating = false
            } catch (e: OutOfMemoryError) {
                error = "Not enough memory to save this puzzle. Try a smaller crop."
                creating = false
            }
        }
    }

    fun clearError() {
        error = null
    }

    /** Short description of how varied the pieces are. */
    fun variationLabel(): String = when {
        style == CutStyle.SQUARE -> "Grid"
        variation < 0.2f -> "Uniform"
        variation < 0.45f -> "Gentle"
        variation < 0.7f -> "Varied"
        else -> "Wild"
    }
}
