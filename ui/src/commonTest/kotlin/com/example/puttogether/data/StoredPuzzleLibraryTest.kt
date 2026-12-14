package com.example.puttogether.data

import com.example.puttogether.core.board.SavedBoard
import com.example.puttogether.core.model.CutSpec
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.image.ImageDecoder
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StoredPuzzleLibraryTest {

    private val spec = PuzzleSpec(imageHash = "abc", aspect = 4.0 / 3, rows = 3, cols = 4, cut = CutSpec(seed = 7), layoutSeed = 1)
    private val noDecoder = ImageDecoder { null }

    private fun TestScope.library(store: BlobStore) =
        StoredPuzzleLibrary(store, noDecoder, StandardTestDispatcher(testScheduler)).also { advanceUntilIdle() }

    @Test
    fun createdPuzzlesAreListedAndKeepTheirBytes() = runTest {
        val store = MemoryBlobStore()
        val lib = library(store)
        val image = byteArrayOf(1, 2, 3)
        val record = lib.create(spec, image, byteArrayOf(9), source = "photo")
        assertEquals(listOf(record.id), lib.puzzles.value.map { it.id })
        assertContentEquals(image, lib.imageBytes(record.id))
        assertEquals(spec, lib.record(record.id)?.spec)
        // The layout the Android app has always used, so existing puzzles still load.
        assertContentEquals(byteArrayOf(9), store.read("${record.id}/thumb.webp"))
        assertTrue(store.read("${record.id}/puzzle.json") != null)
    }

    @Test
    fun progressIsSavedAndSurvivesARestart() = runTest {
        val store = MemoryBlobStore()
        val lib = library(store)
        val id = lib.create(spec, byteArrayOf(1), byteArrayOf(2), "sample").id
        val board = SavedBoard(pieceCount = 12, clock = 3, groups = emptyList())
        lib.saveBoard(id, board, progress = 0.5f, solved = false, elapsedMs = 1234)

        val reopened = library(store)
        val record = reopened.puzzles.value.single()
        assertEquals(0.5f, record.progress)
        assertEquals(1234, record.elapsedMs)
        assertEquals(board, reopened.loadBoard(id))
    }

    @Test
    fun resetAndDelete() = runTest {
        val store = MemoryBlobStore()
        val lib = library(store)
        val id = lib.create(spec, byteArrayOf(1), byteArrayOf(2), "photo").id
        lib.saveBoard(id, SavedBoard(pieceCount = 12, clock = 3, groups = emptyList()), 0.8f, true, 99)

        lib.resetBoard(id)
        assertNull(lib.loadBoard(id))
        assertEquals(0f, lib.record(id)?.progress)
        assertEquals(false, lib.record(id)?.solved)

        lib.delete(id)
        assertTrue(lib.puzzles.value.isEmpty())
        assertTrue(store.folders().isEmpty())
    }

    @Test
    fun unreadableFilesAreSkipped() = runTest {
        val store = MemoryBlobStore()
        store.write("broken/puzzle.json", "not json".encodeToByteArray())
        val lib = library(store)
        val id = lib.create(spec, byteArrayOf(1), byteArrayOf(2), "photo").id
        store.write("$id/board.json", "{".encodeToByteArray())

        val reopened = library(store)
        assertEquals(listOf(id), reopened.puzzles.value.map { it.id })
        assertNull(reopened.loadBoard(id))
        assertNull(store.read("$id/board.json"), "an unreadable board is dropped")
    }
}
