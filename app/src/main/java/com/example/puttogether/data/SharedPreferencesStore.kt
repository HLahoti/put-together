package com.example.puttogether.data

import android.content.Context
import android.content.SharedPreferences

/** [KeyValueStore] on SharedPreferences, for [UserSettings]. */
class SharedPreferencesStore(context: Context, name: String) : KeyValueStore {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

    override fun getBoolean(key: String, default: Boolean) = prefs.getBoolean(key, default)
    override fun getFloat(key: String, default: Float) = prefs.getFloat(key, default)
    override fun getString(key: String): String? = prefs.getString(key, null)
    override fun putBoolean(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()
    override fun putFloat(key: String, value: Float) = prefs.edit().putFloat(key, value).apply()
    override fun putString(key: String, value: String) = prefs.edit().putString(key, value).apply()
}
