package com.example.puttogether.web

import com.example.puttogether.data.KeyValueStore

/** [KeyValueStore] on the browser's localStorage, every key under [prefix]. Private windows may refuse to keep anything; reads then fall back to defaults. */
class LocalStorageStore(private val prefix: String) : KeyValueStore {

    private fun get(key: String) = localStorageGet(prefix + key)

    override fun getBoolean(key: String, default: Boolean) = get(key)?.toBooleanStrictOrNull() ?: default
    override fun getFloat(key: String, default: Float) = get(key)?.toFloatOrNull() ?: default
    override fun getString(key: String): String? = get(key)
    override fun putBoolean(key: String, value: Boolean) = localStorageSet(prefix + key, value.toString())
    override fun putFloat(key: String, value: Float) = localStorageSet(prefix + key, value.toString())
    override fun putString(key: String, value: String) = localStorageSet(prefix + key, value)
}
