package com.example.puttogether.ui.privacy

import com.example.puttogether.data.KeyValueStore
import com.example.puttogether.data.UserSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoConsentTest {

    private class MapStore : KeyValueStore {
        val map = HashMap<String, String>()
        override fun getBoolean(key: String, default: Boolean) = map[key]?.toBoolean() ?: default
        override fun getFloat(key: String, default: Float) = map[key]?.toFloat() ?: default
        override fun getString(key: String) = map[key]
        override fun putBoolean(key: String, value: Boolean) { map[key] = value.toString() }
        override fun putFloat(key: String, value: Float) { map[key] = value.toString() }
        override fun putString(key: String, value: String) { map[key] = value }
    }

    @Test
    fun asksFirstAndGoesAheadOnlyOnAgree() {
        val store = MapStore()
        val consent = PhotoConsent(UserSettings(store))
        var picked = 0

        consent.run { picked++ }
        assertEquals(0, picked, "nothing happens before the player answers")
        assertNotNull(consent.pending)

        consent.agree()
        assertEquals(1, picked)
        assertNull(consent.pending)
        assertTrue(UserSettings(store).photoConsent.value, "the answer is kept across launches")
    }

    @Test
    fun cancelDoesNothingAndAsksAgainNextTime() {
        val settings = UserSettings(MapStore())
        val consent = PhotoConsent(settings)
        var picked = 0

        consent.run { picked++ }
        consent.cancel()
        assertEquals(0, picked)
        assertFalse(settings.photoConsent.value)

        consent.run { picked++ }
        assertNotNull(consent.pending, "still not agreed, so it asks again")
    }

    @Test
    fun onceAgreedItNeverAsksAgain() {
        val settings = UserSettings(MapStore())
        settings.setPhotoConsent(true)
        val consent = PhotoConsent(settings)
        var picked = 0

        consent.run { picked++ }
        assertEquals(1, picked)
        assertNull(consent.pending)
    }
}
