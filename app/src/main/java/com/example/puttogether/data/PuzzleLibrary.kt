package com.example.puttogether.data

import android.graphics.Bitmap
import com.example.puttogether.core.board.SavedBoard
import com.example.puttogether.core.model.PuzzleSpec
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.io.File

/** One puzzle in the player's library. */
@Serializable
data class PuzzleRecord(
    val id: String,
    val spec: PuzzleSpec,
    val createdAt: Long,
    val lastPlayedAt: Long,
    /** 0..1: share of joins made. */
    val progress: Float = 0f,
    val solved: Boolean = false,
    /** Time spent with the puzzle open. */
    val elapsedMs: Long = 0,
    /** Where the picture came from: "photo", "sample" or "room". */
    val source: String = "photo",
)

/**
 * The player's puzzles: photo, spec and saved board. Swap the implementation in
 * AppContainer (e.g. a Room database or cloud backup) without touching screens.
 */
interface PuzzleLibrary {
    /** Every puzzle, most recently played first. */
    val puzzles: StateFlow<List<PuzzleRecord>>

    /**
     * Stores a new puzzle. [imageBytes] must be the exact encoded image whose
     * SHA-256 is `spec.imageHash`.
     */
    suspend fun create(spec: PuzzleSpec, imageBytes: ByteArray, thumbnail: Bitmap, source: String): PuzzleRecord

    suspend fun record(id: String): PuzzleRecord?
    fun imageFile(id: String): File
    fun thumbnailFile(id: String): File

    suspend fun loadBoard(id: String): SavedBoard?

    /** Saves progress. Called often (debounced), so it must be cheap and safe to interrupt. */
    suspend fun saveBoard(id: String, board: SavedBoard, progress: Float, solved: Boolean, elapsedMs: Long)

    /** Forgets the saved board so the puzzle starts over. */
    suspend fun resetBoard(id: String)

    suspend fun delete(id: String)
}
