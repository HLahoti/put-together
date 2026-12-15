package com.example.puttogether.web

import androidx.compose.runtime.mutableStateListOf
import com.example.puttogether.core.online.RoomCodes
import com.example.puttogether.platform.BrowserBack
import com.example.puttogether.ui.create.PictureSource

/** The browser version's screens: the same set as the Android app's. */
sealed interface Screen {
    data object Home : Screen
    data object Settings : Screen
    data object SoundLab : Screen
    /** A new puzzle from [source]; [forRoom]: host it as soon as it's made. */
    class Create(val source: PictureSource, val forRoom: Boolean) : Screen
    data class Play(val id: String) : Screen
    /** [hostId]: host this puzzle straight away; [joinCode]: from a room link. */
    data class Lobby(val hostId: String? = null, val joinCode: String? = null) : Screen
    data class Room(val code: String) : Screen
}

/** A screen on the stack. Each entry has its own identity, so opening the same puzzle twice gives fresh view-models. */
class Entry(val screen: Screen)

/**
 * The screen stack, kept in step with the address bar and the browser's back
 * button. The address shows the top screen (/, /play/ID, /r/CODE, …) so a
 * reload or a shared link lands in the right place.
 *
 * History holds at most one extra entry of ours on top of the page's own: when
 * the stack is deeper than one screen, the back button pops into the page's
 * entry, and the navigator goes back a screen (or lets the screen handle it,
 * like the room's "Leave the room?") and puts the extra entry back.
 */
class WebNavigator(initial: List<Screen>) {

    val entries = mutableStateListOf<Entry>()

    /** Our extra history entry is in place. */
    private var armed = false

    /** The next popstate is our own history.back(): only fix the address. */
    private var ignoreNextPop = false

    /**
     * Tags the entries this page load adds. Entries left by an earlier load
     * (the page was reloaded on one) carry another tag, so they count as the
     * page's own and a back press onto one is still a back press.
     */
    private val mark = kotlin.random.Random.nextLong().toString(36)

    init {
        entries += initial.map(::Entry)
        sync()
        onPopState(::onBrowserBack)
    }

    val top: Screen get() = entries.last().screen

    fun push(screen: Screen) {
        entries += Entry(screen)
        sync()
    }

    /** Swaps the top screen for [screen] (e.g. the new-puzzle screen for the puzzle it made). */
    fun replace(screen: Screen) {
        entries[entries.lastIndex] = Entry(screen)
        sync()
    }

    /** Goes back a screen, as the in-app back arrow does. */
    fun back() {
        if (entries.size <= 1) return
        entries.removeAt(entries.lastIndex)
        sync()
    }

    /** Starts over from the home screen, with [then] on top of it if given. */
    fun home(then: Screen? = null) {
        entries.clear()
        entries += Entry(Screen.Home)
        if (then != null) entries += Entry(then)
        sync()
    }

    private fun sync() {
        replaceUrl(pathOf(top))
        if (entries.size > 1 && !armed) {
            pushMarkedState(pathOf(top), mark)
            armed = true
        } else if (entries.size == 1 && armed) {
            // Take our entry back out, so the next back press leaves the site as expected.
            armed = false
            ignoreNextPop = true
            historyBack()
        }
    }

    private fun onBrowserBack() {
        if (ignoreNextPop) {
            ignoreNextPop = false
            replaceUrl(pathOf(top))
            return
        }
        if (onMarkedState(mark)) {
            // Forward into an entry of ours: nothing to show there, so step back out.
            ignoreNextPop = true
            historyBack()
            return
        }
        armed = false
        if (!BrowserBack.handle() && entries.size > 1) entries.removeAt(entries.lastIndex)
        sync()
    }

    companion object {
        fun pathOf(screen: Screen): String = when (screen) {
            Screen.Home -> "/"
            Screen.Settings -> "/settings"
            Screen.SoundLab -> "/sound-lab"
            is Screen.Create -> "/new"
            is Screen.Play -> "/play/${screen.id}"
            is Screen.Lobby -> screen.joinCode?.let { "/r/$it" } ?: "/together"
            is Screen.Room -> "/r/${screen.code}"
        }

        /** The stack for an address: a room link opens the lobby ready to join, anything unknown opens home. */
        fun screensFor(path: String, query: String): List<Screen> {
            val p = path.trimEnd('/')
            val roomParam = query.removePrefix("?").split('&').firstOrNull { it.startsWith("room=") }?.removePrefix("room=")
            val code = when {
                p.startsWith("/r/") -> RoomCodes.normalize(p.removePrefix("/r/"))
                roomParam != null -> RoomCodes.normalize(roomParam)
                else -> null
            }
            val second: Screen? = when {
                code != null -> Screen.Lobby(joinCode = code)
                p == "/together" || p.startsWith("/r/") -> Screen.Lobby()
                p == "/settings" -> Screen.Settings
                p == "/sound-lab" && isLocalHost() -> Screen.SoundLab
                p.startsWith("/play/") && p.length > "/play/".length -> Screen.Play(p.removePrefix("/play/"))
                else -> null
            }
            return listOfNotNull(Screen.Home, second)
        }
    }
}
