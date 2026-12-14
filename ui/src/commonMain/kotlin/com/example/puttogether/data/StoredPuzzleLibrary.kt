package com.example.puttogether.data

import androidx.compose.ui.graphics.ImageBitmap
import com.example.puttogether.core.board.SavedBoard
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.image.ImageDecoder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.uuid.Uuid

/**
 * The puzzle library on a [BlobStore], one folder per puzzle:
 *
 *   {id}/image.webp   the photo (its SHA-256 is spec.imageHash)
 *   {id}/thumb.webp   library thumbnail
 *   {id}/puzzle.json  PuzzleRecord, written last, so a puzzle exists once this does
 *   {id}/board.json   SavedBoard, once anything has moved
 *
 * On Android the store is the app's files folder (the same layout as before
 * this moved into shared code), in the browser it's IndexedDB. Unreadable
 * records are skipped and unreadable boards dropped.
 */
class StoredPuzzleLibrary(
    private val store: BlobStore,
    private val decoder: ImageDecoder,
    /** Where JSON and decoding run: Dispatchers.IO on Android. */
    private val io: CoroutineDispatcher,
) : PuzzleLibrary {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Mutex()

    private val _puzzles = MutableStateFlow<List<PuzzleRecord>>(emptyList())
    override val puzzles: StateFlow<List<PuzzleRecord>> = _puzzles.asStateFlow()

    init {
        CoroutineScope(SupervisorJob() + io).launch { _puzzles.value = readAll() }
    }

    private fun image(id: String) = "$id/image.webp"
    private fun thumb(id: String) = "$id/thumb.webp"
    private fun recordKey(id: String) = "$id/puzzle.json"
    private fun boardKey(id: String) = "$id/board.json"

    override suspend fun create(spec: PuzzleSpec, imageBytes: ByteArray, thumbnailBytes: ByteArray, source: String): PuzzleRecord =
        withContext(io) {
            val id = Uuid.random().toString()
            val now = now()
            val record = PuzzleRecord(id = id, spec = spec, createdAt = now, lastPlayedAt = now, source = source)
            lock.withLock {
                store.write(image(id), imageBytes)
                store.write(thumb(id), thumbnailBytes)
                writeRecord(record)
            }
            publish(record)
            record
        }

    override suspend fun record(id: String): PuzzleRecord? = withContext(io) { readRecord(id) }

    override suspend fun imageBytes(id: String): ByteArray? = store.read(image(id))

    override suspend fun thumbnail(id: String): ImageBitmap? {
        val bytes = store.read(thumb(id)) ?: return null
        return withContext(io) { decoder.decode(bytes) }
    }

    override suspend fun loadBoard(id: String): SavedBoard? = withContext(io) {
        val bytes = store.read(boardKey(id)) ?: return@withContext null
        runCatching { json.decodeFromString(SavedBoard.serializer(), bytes.decodeToString()) }
            .onFailure { store.delete(boardKey(id)) }
            .getOrNull()
    }

    override suspend fun saveBoard(id: String, board: SavedBoard, progress: Float, solved: Boolean, elapsedMs: Long) =
        withContext(io) {
            lock.withLock {
                val record = readRecord(id) ?: return@withLock
                store.write(boardKey(id), json.encodeToString(SavedBoard.serializer(), board).encodeToByteArray())
                val updated = record.copy(lastPlayedAt = now(), progress = progress, solved = solved, elapsedMs = elapsedMs)
                writeRecord(updated)
                publish(updated)
            }
        }

    override suspend fun resetBoard(id: String) = withContext(io) {
        lock.withLock {
            store.delete(boardKey(id))
            val record = readRecord(id) ?: return@withLock
            val updated = record.copy(progress = 0f, solved = false, elapsedMs = 0, lastPlayedAt = now())
            writeRecord(updated)
            publish(updated)
        }
    }

    override suspend fun delete(id: String) = withContext(io) {
        lock.withLock { store.deleteFolder(id) }
        _puzzles.update { list -> list.filterNot { it.id == id } }
    }

    private fun publish(record: PuzzleRecord) {
        _puzzles.update { list ->
            (list.filterNot { it.id == record.id } + record).sortedByDescending { it.lastPlayedAt }
        }
    }

    private suspend fun readAll(): List<PuzzleRecord> =
        store.folders().mapNotNull { readRecord(it) }.sortedByDescending { it.lastPlayedAt }

    private suspend fun readRecord(id: String): PuzzleRecord? {
        val bytes = store.read(recordKey(id)) ?: return null
        return runCatching { json.decodeFromString(PuzzleRecord.serializer(), bytes.decodeToString()) }.getOrNull()
    }

    private suspend fun writeRecord(record: PuzzleRecord) =
        store.write(recordKey(record.id), json.encodeToString(PuzzleRecord.serializer(), record).encodeToByteArray())

    private fun now(): Long = Clock.System.now().toEpochMilliseconds()
}
