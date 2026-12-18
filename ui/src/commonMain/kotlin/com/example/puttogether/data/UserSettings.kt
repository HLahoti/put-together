package com.example.puttogether.data

import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.model.StartLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How glass surfaces are drawn. */
enum class GlassMode {
    /** The best this device can do: liquid on Android 13+, frosted on 12, solid below and in browsers. */
    AUTO,

    /** Blur only, no refraction. */
    FROSTED,

    /** No transparency at all ("Reduce transparency"). */
    SOLID,
}

/** Table colours, chosen for contrast with different photos. */
enum class TableStyle(val label: String) {
    DUSK("Dusk"),
    FELT("Felt"),
    SLATE("Slate"),
    SAND("Sand"),
}

/**
 * Where settings are kept: SharedPreferences on Android, localStorage in the
 * browser. Writes may be asynchronous; reads see them at once.
 */
interface KeyValueStore {
    fun getBoolean(key: String, default: Boolean): Boolean
    fun getFloat(key: String, default: Float): Float
    fun getString(key: String): String?
    fun putBoolean(key: String, value: Boolean)
    fun putFloat(key: String, value: Float)
    fun putString(key: String, value: String)
}

/** The player's choices from Settings, kept across launches. */
class UserSettings(private val prefs: KeyValueStore) {

    private fun bool(key: String, default: Boolean) = MutableStateFlow(prefs.getBoolean(key, default))
    private fun float(key: String, default: Float) = MutableStateFlow(prefs.getFloat(key, default))

    private val _hapticsOn = bool(K_HAPTICS, true)
    val hapticsOn: StateFlow<Boolean> = _hapticsOn.asStateFlow()

    private val _hapticStrength = float(K_HAPTIC_STRENGTH, 1f)
    /** 0.1..1, scales every vibration. */
    val hapticStrength: StateFlow<Float> = _hapticStrength.asStateFlow()

    private val _soundsOn = bool(K_SOUNDS, AppConfig.Sound.ON_BY_DEFAULT)
    val soundsOn: StateFlow<Boolean> = _soundsOn.asStateFlow()

    private val _soundVolume = float(K_SOUND_VOLUME, AppConfig.Sound.DEFAULT_VOLUME)
    /** 0.05..1, scales every sound effect. */
    val soundVolume: StateFlow<Float> = _soundVolume.asStateFlow()

    private val _glassMode = MutableStateFlow(enumOr(prefs.getString(K_GLASS), GlassMode.AUTO))
    val glassMode: StateFlow<GlassMode> = _glassMode.asStateFlow()

    private val _table = MutableStateFlow(enumOr(prefs.getString(K_TABLE), TableStyle.DUSK))
    val table: StateFlow<TableStyle> = _table.asStateFlow()

    private val _snapStrength = float(K_SNAP, 1f)
    /** 0.6..1.6, scales the snap tolerance. */
    val snapStrength: StateFlow<Float> = _snapStrength.asStateFlow()

    private val _defaultRotation = bool(K_ROTATION, false)
    val defaultRotation: StateFlow<Boolean> = _defaultRotation.asStateFlow()

    private val _defaultStart = MutableStateFlow(enumOr(prefs.getString(K_START), StartLayout.SCATTER))
    val defaultStart: StateFlow<StartLayout> = _defaultStart.asStateFlow()

    private val _defaultFrame = bool(K_FRAME, true)
    val defaultFrame: StateFlow<Boolean> = _defaultFrame.asStateFlow()

    private val _showTimer = bool(K_TIMER, true)
    val showTimer: StateFlow<Boolean> = _showTimer.asStateFlow()

    private val _zoomLocked = bool(K_ZOOM_LOCK, false)
    /** Pinches, the mouse wheel and double taps leave the zoom alone (the lock in the play screen's bottom bar). */
    val zoomLocked: StateFlow<Boolean> = _zoomLocked.asStateFlow()

    private val _playerName = MutableStateFlow(prefs.getString(K_NAME) ?: "")
    /** Shown to others in a room. Empty until the player picks one. */
    val playerName: StateFlow<String> = _playerName.asStateFlow()

    private val _photoConsent = bool(K_PHOTO_CONSENT, false)
    /**
     * The player agreed that their photos may be sent to the rooms backend when
     * they host (asked once, before their first photo: see PhotoConsent).
     */
    val photoConsent: StateFlow<Boolean> = _photoConsent.asStateFlow()

    fun setPhotoConsent(agreed: Boolean) = put(K_PHOTO_CONSENT, agreed, _photoConsent)

    private val _checkForUpdates = bool(K_CHECK_UPDATES, true)
    /** Look for new app versions now and then (see UpdateChecker). */
    val checkForUpdates: StateFlow<Boolean> = _checkForUpdates.asStateFlow()

    fun setCheckForUpdates(on: Boolean) = put(K_CHECK_UPDATES, on, _checkForUpdates)

    fun setPlayerName(name: String) {
        val clean = name.trim().take(24)
        _playerName.value = clean
        prefs.putString(K_NAME, clean)
    }

    fun setHapticsOn(on: Boolean) = put(K_HAPTICS, on, _hapticsOn)
    fun setHapticStrength(v: Float) = put(K_HAPTIC_STRENGTH, v.coerceIn(0.1f, 1f), _hapticStrength)
    fun setSoundsOn(on: Boolean) = put(K_SOUNDS, on, _soundsOn)
    fun setSoundVolume(v: Float) = put(K_SOUND_VOLUME, v.coerceIn(0.05f, 1f), _soundVolume)
    fun setGlassMode(m: GlassMode) { _glassMode.value = m; prefs.putString(K_GLASS, m.name) }
    fun setTable(t: TableStyle) { _table.value = t; prefs.putString(K_TABLE, t.name) }
    fun setSnapStrength(v: Float) = put(K_SNAP, v.coerceIn(0.6f, 1.6f), _snapStrength)
    fun setDefaultRotation(on: Boolean) = put(K_ROTATION, on, _defaultRotation)
    fun setDefaultStart(s: StartLayout) { _defaultStart.value = s; prefs.putString(K_START, s.name) }
    fun setDefaultFrame(on: Boolean) = put(K_FRAME, on, _defaultFrame)
    fun setShowTimer(on: Boolean) = put(K_TIMER, on, _showTimer)
    fun setZoomLocked(on: Boolean) = put(K_ZOOM_LOCK, on, _zoomLocked)

    private fun put(key: String, v: Boolean, flow: MutableStateFlow<Boolean>) {
        flow.value = v
        prefs.putBoolean(key, v)
    }

    private fun put(key: String, v: Float, flow: MutableStateFlow<Float>) {
        flow.value = v
        prefs.putFloat(key, v)
    }

    private companion object {
        const val K_HAPTICS = "haptics"
        const val K_HAPTIC_STRENGTH = "hapticStrength"
        const val K_SOUNDS = "sounds"
        const val K_SOUND_VOLUME = "soundVolume"
        const val K_GLASS = "glass"
        const val K_TABLE = "table"
        const val K_SNAP = "snap"
        const val K_ROTATION = "rotation"
        const val K_START = "start"
        const val K_FRAME = "frame"
        const val K_TIMER = "timer"
        const val K_ZOOM_LOCK = "zoomLock"
        const val K_NAME = "name"
        const val K_PHOTO_CONSENT = "photoConsent"
        const val K_CHECK_UPDATES = "checkForUpdates"

        inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
            name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default
    }
}
