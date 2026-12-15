package com.example.puttogether.sound

import com.example.puttogether.config.AppConfig
import com.example.puttogether.data.KeyValueStore
import com.example.puttogether.haptics.HapticEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/**
 * The cue each event plays: AppConfig.Sound.CUES, with the Sound lab's changes
 * on top. Changes are kept on this device only; [asCode] turns the whole set
 * into Kotlin to paste over AppConfig.Sound.CUES, which makes them everyone's.
 *
 * [store] is null in builds without the lab (releases, the published site):
 * those play AppConfig's cues and nothing else.
 */
class SoundTuning(
    private val store: KeyValueStore?,
    private val defaults: Map<HapticEvent, SoundCue> = AppConfig.Sound.CUES,
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _cues = MutableStateFlow(defaults + loadChanges())
    val cues: StateFlow<Map<HapticEvent, SoundCue>> = _cues.asStateFlow()

    fun cue(event: HapticEvent): SoundCue = _cues.value[event] ?: SoundCue.Silent

    /** This event's cue differs from AppConfig's. */
    fun isChanged(event: HapticEvent): Boolean = cue(event) != (defaults[event] ?: SoundCue.Silent)

    val anyChanged: Boolean get() = HapticEvent.entries.any(::isChanged)

    fun set(event: HapticEvent, cue: SoundCue) {
        _cues.value = _cues.value + (event to tidy(cue))
        save()
    }

    fun reset(event: HapticEvent) {
        _cues.value = _cues.value + (event to (defaults[event] ?: SoundCue.Silent))
        save()
    }

    fun resetAll() {
        _cues.value = defaults
        save()
    }

    /** Every cue as the body of AppConfig.Sound.CUES, ready to paste. */
    fun asCode(): String = buildString {
        appendLine("val CUES: Map<HapticEvent, SoundCue> = mapOf(")
        for (event in HapticEvent.entries) {
            val c = cue(event)
            append("    HapticEvent.${event.name} to ")
            if (c.silent) {
                appendLine("SoundCue.Silent,")
            } else {
                appendLine(
                    "SoundCue(\"${c.sound}\", volume = ${f(c.volume)}, pitch = ${f(c.pitch)}, " +
                        "jitter = ${f(c.jitter)}, delayMs = ${c.delayMs}),",
                )
            }
        }
        append(")")
    }

    private fun loadChanges(): Map<HapticEvent, SoundCue> {
        val text = store?.getString(KEY) ?: return emptyMap()
        val saved = runCatching { json.decodeFromString<Map<String, SoundCue>>(text) }.getOrNull() ?: return emptyMap()
        return saved.mapNotNull { (name, cue) ->
            HapticEvent.entries.firstOrNull { it.name == name }?.let { it to cue }
        }.toMap()
    }

    /** Only what differs from the defaults, so a later change of defaults isn't hidden by stale copies. */
    private fun save() {
        val store = store ?: return
        val changes = HapticEvent.entries.filter(::isChanged).associate { it.name to cue(it) }
        store.putString(KEY, json.encodeToString(changes))
    }

    private companion object {
        const val KEY = "soundCues"

        /** Two decimals and whole 10 ms steps: what a slider can sensibly mean, and tidy code. */
        fun tidy(c: SoundCue) = c.copy(
            volume = round2(c.volume.coerceIn(0f, 1f)),
            pitch = round2(c.pitch.coerceIn(SoundCue.MIN_PITCH, SoundCue.MAX_PITCH)),
            jitter = round2(c.jitter.coerceIn(0f, SoundCue.MAX_JITTER)),
            delayMs = (c.delayMs.coerceIn(0, SoundCue.MAX_DELAY_MS) / 10) * 10,
        )

        fun round2(v: Float): Float = (v * 100).roundToInt() / 100f

        /** 0.25f, 1.2f, 1.0f: the same on every platform (Float.toString isn't). */
        fun f(v: Float): String {
            val cents = (v * 100).roundToInt()
            val frac = (cents % 100).toString().padStart(2, '0').trimEnd('0').ifEmpty { "0" }
            return "${cents / 100}.${frac}f"
        }
    }
}
