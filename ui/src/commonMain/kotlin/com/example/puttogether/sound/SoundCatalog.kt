package com.example.puttogether.sound

/**
 * A sound in the catalog. In [SoundCatalog.TAKES_FOLDERS] a group gathers the
 * takes of one sound (impact/wood_light_0 … _4), and a cue naming the group
 * plays one of them at random. Elsewhere each clip is its own group.
 */
class SoundGroup(
    /** What a cue names to play it: "impact/wood_light", or the clip itself. */
    val id: String,
    val clips: List<String>,
    /** Where the lab lists it: "Impact", "Steel jingles"… */
    val shelf: String,
) {
    val label: String get() = id.substringAfter('/')
}

/**
 * Every sound the app ships: the clips in shared-assets/sounds (SoundFiles,
 * generated at build time), grouped for cues and for the Sound lab.
 */
object SoundCatalog {

    /** Folders whose clips are takes of a few sounds, named name_N. Other folders hold separate sounds. */
    val TAKES_FOLDERS = setOf("impact", "footstep")

    val clips: List<String> = SoundFiles.ALL
    private val clipSet = clips.toHashSet()

    val groups: List<SoundGroup> = clips
        .groupBy { clip ->
            val folder = clip.substringBefore('/')
            if (folder in TAKES_FOLDERS) clip.substringBeforeLast('_') else clip
        }
        .map { (id, members) -> SoundGroup(id, members, shelfOf(id)) }

    private val groupsById = groups.associateBy { it.id }

    /** The lab's shelves, in order: impacts, footsteps, then each kind of jingle. */
    val shelves: List<String> = groups.map { it.shelf }.distinct().sortedBy { shelfOrder(it) }

    /** Where a clip's file is, relative to the assets root (Android) or the site (browser). */
    fun file(clip: String): String = "sounds/$clip.ogg"

    /** The clips a cue's sound stands for: one clip, a group's takes, or none. */
    fun resolve(sound: String): List<String> = when {
        sound.isEmpty() -> emptyList()
        sound in clipSet -> listOf(sound)
        else -> groupsById[sound]?.clips.orEmpty()
    }

    fun group(sound: String): SoundGroup? = groupsById[sound]

    /** "impact/wood_light" → "Impact"; "jingle/steel_03" → "Steel jingles". */
    private fun shelfOf(id: String): String {
        val folder = id.substringBefore('/')
        return when (folder) {
            "impact" -> "Impacts"
            "footstep" -> "Footsteps"
            "jingle" -> when (val kind = id.substringAfter('/').substringBeforeLast('_')) {
                "8bit" -> "8-bit jingles"
                else -> kind.replaceFirstChar { it.uppercase() } + " jingles"
            }
            else -> folder.replaceFirstChar { it.uppercase() }
        }
    }

    private fun shelfOrder(shelf: String): String = when (shelf) {
        "Impacts" -> "0"
        "Footsteps" -> "1"
        else -> "2$shelf"
    }
}
