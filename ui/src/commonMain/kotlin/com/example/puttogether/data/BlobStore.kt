package com.example.puttogether.data

/**
 * Named byte blobs grouped in folders ("folder/name"): files on Android,
 * IndexedDB in the browser. The puzzle library is built on this, so it works
 * the same on both.
 */
interface BlobStore {
    /** The blob, or null if there's none. */
    suspend fun read(key: String): ByteArray?

    /** Writes [bytes] whole: a reader sees the old blob or the new one, never half of one. */
    suspend fun write(key: String, bytes: ByteArray)

    suspend fun delete(key: String)

    /** Deletes a folder and every blob in it. */
    suspend fun deleteFolder(folder: String)

    /** Every folder that holds at least one blob. */
    suspend fun folders(): List<String>
}

/** A store kept in memory: for tests, and as a stand-in where nothing can be saved. */
class MemoryBlobStore : BlobStore {
    private val blobs = mutableMapOf<String, ByteArray>()

    override suspend fun read(key: String): ByteArray? = blobs[key]?.copyOf()

    override suspend fun write(key: String, bytes: ByteArray) {
        blobs[key] = bytes.copyOf()
    }

    override suspend fun delete(key: String) {
        blobs.remove(key)
    }

    override suspend fun deleteFolder(folder: String) {
        blobs.keys.removeAll { it.startsWith("$folder/") }
    }

    override suspend fun folders(): List<String> = blobs.keys.map { it.substringBefore('/') }.distinct()
}
