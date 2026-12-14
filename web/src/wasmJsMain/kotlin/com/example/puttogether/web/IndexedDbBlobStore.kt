package com.example.puttogether.web

import com.example.puttogether.data.BlobStore
import com.example.puttogether.data.MemoryBlobStore
import kotlinx.coroutines.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.js.Promise

/**
 * Blobs in the browser's IndexedDB: one object store, keyed "folder/name",
 * holding Uint8Arrays. Each write is its own transaction, so it lands whole
 * or not at all. Where IndexedDB can't be opened (some private windows),
 * puzzles live in memory for the visit instead.
 */
class IndexedDbBlobStore(private val databaseName: String = "puttogether") : BlobStore {

    private val opening = Mutex()
    private var db: JsAny? = null
    private var fallback: MemoryBlobStore? = null
    private var askedToPersist = false

    /** The open database, or null when the in-memory fallback is in use. */
    private suspend fun database(): JsAny? = opening.withLock {
        db?.let { return it }
        if (fallback != null) return null
        try {
            idbOpen(databaseName).await<JsAny>().also { db = it }
        } catch (e: Throwable) {
            fallback = MemoryBlobStore()
            null
        }
    }

    override suspend fun read(key: String): ByteArray? {
        val d = database() ?: return fallback!!.read(key)
        return idbGet(d, key).await<JsAny?>()?.toByteArray()
    }

    override suspend fun write(key: String, bytes: ByteArray) {
        val d = database() ?: return fallback!!.write(key, bytes)
        if (!askedToPersist) {
            askedToPersist = true
            requestPersistentStorage()
        }
        idbPut(d, key, bytes.toUint8Array()).await<JsAny?>()
    }

    override suspend fun delete(key: String) {
        val d = database() ?: return fallback!!.delete(key)
        idbDelete(d, key).await<JsAny?>()
    }

    override suspend fun deleteFolder(folder: String) {
        val d = database() ?: return fallback!!.deleteFolder(folder)
        idbDeletePrefix(d, "$folder/").await<JsAny?>()
    }

    override suspend fun folders(): List<String> {
        val d = database() ?: return fallback!!.folders()
        val keys = idbKeys(d).await<JsArray<JsString>>()
        return (0 until keys.length).map { keys[it].toString().substringBefore('/') }.distinct()
    }
}

private fun idbOpen(name: String): Promise<JsAny> = js(
    """new Promise((resolve, reject) => {
        const r = indexedDB.open(name, 1);
        r.onupgradeneeded = () => r.result.createObjectStore('blobs');
        r.onsuccess = () => resolve(r.result);
        r.onerror = () => reject(r.error);
        r.onblocked = () => reject(new Error('blocked'));
    })""",
)

private fun idbGet(db: JsAny, key: String): Promise<JsAny?> = js(
    """new Promise((resolve, reject) => {
        const r = db.transaction('blobs').objectStore('blobs').get(key);
        r.onsuccess = () => resolve(r.result === undefined ? null : r.result);
        r.onerror = () => reject(r.error);
    })""",
)

private fun idbPut(db: JsAny, key: String, value: JsAny): Promise<JsAny?> = js(
    """new Promise((resolve, reject) => {
        const t = db.transaction('blobs', 'readwrite');
        t.objectStore('blobs').put(value, key);
        t.oncomplete = () => resolve(null);
        t.onerror = () => reject(t.error);
        t.onabort = () => reject(t.error || new Error('aborted'));
    })""",
)

private fun idbDelete(db: JsAny, key: String): Promise<JsAny?> = js(
    """new Promise((resolve, reject) => {
        const t = db.transaction('blobs', 'readwrite');
        t.objectStore('blobs').delete(key);
        t.oncomplete = () => resolve(null);
        t.onerror = () => reject(t.error);
    })""",
)

/** Deletes every key that starts with [prefix] ("folder/"). */
private fun idbDeletePrefix(db: JsAny, prefix: String): Promise<JsAny?> = js(
    """new Promise((resolve, reject) => {
        const t = db.transaction('blobs', 'readwrite');
        t.objectStore('blobs').delete(IDBKeyRange.bound(prefix, prefix + '￿'));
        t.oncomplete = () => resolve(null);
        t.onerror = () => reject(t.error);
    })""",
)

private fun idbKeys(db: JsAny): Promise<JsArray<JsString>> = js(
    """new Promise((resolve, reject) => {
        const r = db.transaction('blobs').objectStore('blobs').getAllKeys();
        r.onsuccess = () => resolve(r.result);
        r.onerror = () => reject(r.error);
    })""",
)
