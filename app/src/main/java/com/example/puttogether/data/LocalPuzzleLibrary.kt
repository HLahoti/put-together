package com.example.puttogether.data

import android.graphics.Bitmap
import com.example.puttogether.core.board.SavedBoard
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.image.ImageNormalizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
import java.io.File
import java.util.UUID

/**
 * Puzzles as plain files, one folder each:
 *
 *   puzzles/{id}/image.webp   the photo (its SHA-256 is spec.imageHash)
 *   puzzles/{id}/thumb.webp   library thumbnail
 *   puzzles/{id}/puzzle.json  PuzzleRecord
 *   puzzles/{id}/board.json   SavedBoard, once anything has moved
 *
 * Writes go to a temp file first and are renamed into place, so a crash
 * mid-save never leaves a half-written file. Unreadable files are dropped.
 */
class LocalPuzzleLibrary(private val root: File) : PuzzleLibrary {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    private val _puzzles = MutableStateFlow<List<PuzzleRecord>>(emptyList())
    override val puzzles: StateFlow<List<PuzzleRecord>> = _puzzles.asStateFlow()

    init {
        root.mkdirs()
        io.launch { _puzzles.value = readAll() }
    }

    private fun dir(id: String) = File(root, id)
    override fun imageFile(id: String) = File(dir(id), "image.webp")
    override fun thumbnailFile(id: String) = File(dir(id), "thumb.webp")
    private fun recordFile(id: String) = File(dir(id), "puzzle.json")
    private fun boardFile(id: String) = File(dir(id), "board.json")

    override suspend fun create(spec: PuzzleSpec, imageBytes: ByteArray, thumbnail: Bitmap, source: String): PuzzleRecord =
        withContext(Dispatchers.IO) {
            val id = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val record = PuzzleRecord(id = id, spec = spec, createdAt = now, lastPlayedAt = now, source = source)
            lock.withLock {
                dir(id).mkdirs()
                writeAtomic(imageFile(id), imageBytes)
                writeAtomic(thumbnailFile(id), ImageNormalizer.encodeWebp(thumbnail, 80))
                writeAtomic(recordFile(id), json.encodeToString(PuzzleRecord.serializer(), record).toByteArray())
            }
            publish(record)
            record
        }

    override suspend fun record(id: String): PuzzleRecord? = withContext(Dispatchers.IO) { readRecord(id) }

    override suspend fun loadBoard(id: String): SavedBoard? = withContext(Dispatchers.IO) {
        val f = boardFile(id)
        if (!f.exists()) return@withContext null
        runCatching { json.decodeFromString(SavedBoard.serializer(), f.readText()) }
            .onFailure { f.delete() }
            .getOrNull()
    }

    override suspend fun saveBoard(id: String, board: SavedBoard, progress: Float, solved: Boolean, elapsedMs: Long) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val record = readRecord(id) ?: return@withLock
                writeAtomic(boardFile(id), json.encodeToString(SavedBoard.serializer(), board).toByteArray())
                val updated = record.copy(
                    lastPlayedAt = System.currentTimeMillis(),
                    progress = progress,
                    solved = solved,
                    elapsedMs = elapsedMs,
                )
                writeAtomic(recordFile(id), json.encodeToString(PuzzleRecord.serializer(), updated).toByteArray())
                publish(updated)
            }
        }

    override suspend fun resetBoard(id: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            boardFile(id).delete()
            val record = readRecord(id) ?: return@withLock
            val updated = record.copy(progress = 0f, solved = false, elapsedMs = 0, lastPlayedAt = System.currentTimeMillis())
            writeAtomic(recordFile(id), json.encodeToString(PuzzleRecord.serializer(), updated).toByteArray())
            publish(updated)
        }
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        lock.withLock { dir(id).deleteRecursively() }
        _puzzles.update { list -> list.filterNot { it.id == id } }
    }

    private fun publish(record: PuzzleRecord) {
        _puzzles.update { list ->
            (list.filterNot { it.id == record.id } + record).sortedByDescending { it.lastPlayedAt }
        }
    }

    private fun readAll(): List<PuzzleRecord> =
        root.listFiles { f -> f.isDirectory }.orEmpty()
            .mapNotNull { readRecord(it.name) }
            .sortedByDescending { it.lastPlayedAt }

    private fun readRecord(id: String): PuzzleRecord? {
        val f = recordFile(id)
        if (!f.exists() || !imageFile(id).exists()) return null
        return runCatching { json.decodeFromString(PuzzleRecord.serializer(), f.readText()) }.getOrNull()
    }

    private fun writeAtomic(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }
}
