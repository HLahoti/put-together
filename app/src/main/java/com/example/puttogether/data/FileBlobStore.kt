package com.example.puttogether.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Blobs as plain files under [root]: "folder/name" is root/folder/name.
 * Writes go to a temp file, synced to disk, then renamed into place, so a
 * crash or power cut mid-save never leaves a half-written or empty file.
 */
class FileBlobStore(private val root: File) : BlobStore {

    init {
        root.mkdirs()
    }

    private fun file(key: String) = File(root, key)

    override suspend fun read(key: String): ByteArray? = withContext(Dispatchers.IO) {
        file(key).takeIf { it.isFile }?.readBytes()
    }

    override suspend fun write(key: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val target = file(key)
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".tmp")
        FileOutputStream(tmp).use { out ->
            out.write(bytes)
            // On disk before the rename: otherwise a power cut can leave an empty file under the real name.
            out.fd.sync()
        }
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
        Unit
    }

    override suspend fun delete(key: String) = withContext(Dispatchers.IO) {
        file(key).delete()
        Unit
    }

    override suspend fun deleteFolder(folder: String) = withContext(Dispatchers.IO) {
        file(folder).deleteRecursively()
        Unit
    }

    override suspend fun folders(): List<String> = withContext(Dispatchers.IO) {
        root.listFiles { f -> f.isDirectory }.orEmpty().map { it.name }
    }
}
