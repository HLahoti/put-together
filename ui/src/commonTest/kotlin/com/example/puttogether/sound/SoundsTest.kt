package com.example.puttogether.sound

import com.example.puttogether.config.AppConfig
import com.example.puttogether.data.KeyValueStore
import com.example.puttogether.data.UserSettings
import com.example.puttogether.haptics.HapticEvent
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SoundsTest {

    private class MapStore : KeyValueStore {
        val map = HashMap<String, Any>()
        override fun getBoolean(key: String, default: Boolean) = map[key] as? Boolean ?: default
        override fun getFloat(key: String, default: Float) = map[key] as? Float ?: default
        override fun getString(key: String) = map[key] as? String
        override fun putBoolean(key: String, value: Boolean) { map[key] = value }
        override fun putFloat(key: String, value: Float) { map[key] = value }
        override fun putString(key: String, value: String) { map[key] = value }
    }

    private class Recorder : SoundPlayer {
        val played = mutableListOf<String>()
        override fun preload(clips: Collection<String>) = Unit
        override fun play(clip: String, volume: Float, rate: Float, delayMs: Int) { played += clip }
    }

    @Test
    fun everyDefaultCueNamesASoundThatShips() {
        for ((event, cue) in AppConfig.Sound.CUES) {
            if (cue.silent) continue
            assertTrue(SoundCatalog.resolve(cue.sound).isNotEmpty(), "$event plays ${cue.sound}, which isn't in shared-assets/sounds")
        }
        assertEquals(HapticEvent.entries.toSet(), AppConfig.Sound.CUES.keys, "every event has a cue")
    }

    @Test
    fun groupsGatherTakesAndJinglesStandAlone() {
        assertEquals(5, SoundCatalog.resolve("impact/wood_light").size)
        assertEquals(listOf("impact/wood_light_2"), SoundCatalog.resolve("impact/wood_light_2"))
        assertEquals(listOf("jingle/steel_03"), SoundCatalog.resolve("jingle/steel_03"))
        assertTrue(SoundCatalog.resolve("jingle/steel").isEmpty())
        assertTrue(SoundCatalog.resolve("").isEmpty())
        assertEquals("Impacts", SoundCatalog.shelves.first())
        assertTrue("Steel jingles" in SoundCatalog.shelves)
    }

    @Test
    fun labChangesPersistOnlyWithAStore() {
        val store = MapStore()
        val changed = SoundCue("jingle/sax_02", volume = 0.333f, pitch = 1.234f, jitter = 0f, delayMs = 123)
        SoundTuning(store).set(HapticEvent.COMPLETE, changed)
        val again = SoundTuning(store)
        assertEquals(SoundCue("jingle/sax_02", volume = 0.33f, pitch = 1.23f, jitter = 0f, delayMs = 120), again.cue(HapticEvent.COMPLETE))
        assertTrue(again.isChanged(HapticEvent.COMPLETE))
        assertFalse(again.isChanged(HapticEvent.SNAP))

        val release = SoundTuning(null)
        release.set(HapticEvent.COMPLETE, changed)
        assertEquals(AppConfig.Sound.CUES[HapticEvent.COMPLETE], SoundTuning(null).cue(HapticEvent.COMPLETE))
    }

    @Test
    fun codeExportReadsBackAsTheSameCues() {
        val tuning = SoundTuning(MapStore())
        tuning.set(HapticEvent.SNAP, SoundCue("impact/tin_medium", volume = 0.5f, pitch = 1.2f, jitter = 0.1f, delayMs = 0))
        tuning.set(HapticEvent.TAP, SoundCue("", volume = 0f))
        val code = tuning.asCode()
        assertTrue("HapticEvent.SNAP to SoundCue(\"impact/tin_medium\", volume = 0.5f, pitch = 1.2f, jitter = 0.1f, delayMs = 0)," in code, code)
        assertTrue("HapticEvent.TAP to SoundCue.Silent," in code, code)
        assertTrue(code.startsWith("val CUES: Map<HapticEvent, SoundCue> = mapOf("))
    }

    @Test
    fun takesDontRepeatAndSettingsAreObeyed() {
        val player = Recorder()
        val settings = UserSettings(MapStore())
        val sounds = Sounds(player, settings, SoundTuning(null), Random(7))
        repeat(20) { sounds.preview(SoundCue("impact/wood_light")) }
        assertEquals(20, player.played.size)
        assertTrue(player.played.zipWithNext().none { (a, b) -> a == b })

        player.played.clear()
        settings.setSoundsOn(false)
        sounds.play(HapticEvent.SNAP)
        assertTrue(player.played.isEmpty())
        settings.setSoundsOn(true)
        sounds.play(HapticEvent.SNAP)
        sounds.play(HapticEvent.SNAP) // within MIN_GAP_MS: one sound
        assertEquals(1, player.played.size)
    }
}
