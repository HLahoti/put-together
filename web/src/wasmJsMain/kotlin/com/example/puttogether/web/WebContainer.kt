package com.example.puttogether.web

import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.cut.CutGenerators
import com.example.puttogether.core.online.OnlineClient
import com.example.puttogether.data.PuzzleLibrary
import com.example.puttogether.data.StoredPuzzleLibrary
import com.example.puttogether.data.UserSettings
import com.example.puttogether.firebase.WebFirebaseConfig
import com.example.puttogether.firebase.WebRtdbOnlineClient
import com.example.puttogether.haptics.Haptics
import com.example.puttogether.image.PictureCodec
import com.example.puttogether.online.LibraryRoomKeeper
import com.example.puttogether.online.RoomHolder
import com.example.puttogether.online.RoomKeeper
import com.example.puttogether.sound.Feedback
import com.example.puttogether.sound.SoundTuning
import com.example.puttogether.sound.Sounds
import com.example.puttogether.ui.glass.GlassTier
import com.example.puttogether.ui.play.BoardPainters
import com.example.puttogether.ui.theme.AppFonts
import com.example.puttogether.ui.together.RoomInvite
import com.example.puttogether.ui.together.RoomSharing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The one place the browser version's implementations are chosen: the twin of
 * the Android app's AppContainer. Swapping the backend, storage or renderer is
 * a one-line change here.
 */
class WebContainer(val fonts: AppFonts) {

    /** For work that must outlive a screen (leaving a room). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val settings = UserSettings(LocalStorageStore("puttogether."))

    /**
     * The Sound lab (Settings), for choosing sounds: only when served from this
     * computer or the local network (web/serve.sh), never on the published site.
     */
    val soundLab: Boolean = isLocalHost()

    /** Sound effects through Web Audio: AppConfig's cues, plus the lab's changes where there is a lab. */
    val sounds = Sounds(
        WebAudioPlayer(), settings,
        SoundTuning(if (soundLab) LocalStorageStore("puttogether.soundlab.") else null),
    )

    /** Browsers have no haptics worth the name, so events are heard instead of felt. */
    val haptics: Haptics = Feedback(Haptics.None, sounds)

    /** Skia draws the blur and refraction in the browser too. */
    val bestGlass: GlassTier = GlassTier.LIQUID

    /** Every piece-shape generator this version ships (the same as the app's). */
    val cuts: CutGenerators = CutGenerators.default()

    /** Memory the piece sprites may use: the Android app's largest budget. */
    private val spriteBudgetBytes: Long = AppConfig.Sprites.BUDGET_MAX_MB * 1024L * 1024L

    /** How the board is drawn: pre-rendered sprites on Skia. */
    val boardPainters: BoardPainters = SkiaBoardPainters(spriteBudgetBytes)

    /** Largest puzzle offered: what that budget holds at the lowest sprite resolution (as on Android). */
    val maxPieces: Int = run {
        val perPiece = 2.2 * AppConfig.Sprites.MIN_PX_PER_UNIT * AppConfig.Sprites.MIN_PX_PER_UNIT * 5
        (spriteBudgetBytes / perPiece).toInt().coerceIn(48, AppConfig.Pieces.MAX_SOLO)
    }

    /** Reading, cropping and saving pictures: Skia. */
    val codec: PictureCodec = SkiaPictureCodec

    /** The player's puzzles, in this browser's IndexedDB. */
    val library: PuzzleLibrary = StoredPuzzleLibrary(IndexedDbBlobStore(), codec, Dispatchers.Default)

    /** "Keep a copy" of a room's puzzle goes to the library. */
    val roomKeeper: RoomKeeper = LibraryRoomKeeper(library, codec)

    /** Rooms: Firebase when config.js names a project, otherwise the lobby explains how to set it up. */
    val online: OnlineClient = firebaseConfig()?.let {
        WebRtdbOnlineClient(
            config = it,
            maxPieces = AppConfig.Pieces.MAX_ONLINE,
            chunkChars = AppConfig.Online.IMAGE_CHUNK_CHARS,
            heartbeatMs = AppConfig.Online.HEARTBEAT_MS,
        )
    } ?: OnlineClient.Unavailable

    /** Rooms joined on this page, handed from the lobby to the room screen. */
    val rooms = RoomHolder()

    /** Where room links point: this site, unless config.js says otherwise. */
    val webUrl: String = configString("webUrl") ?: origin()

    /** On phones, the share sheet; on computers, the link goes to the clipboard. */
    val sharing = RoomSharing { code ->
        if (isTouchDevice() && shareText(RoomInvite.text(code, webUrl))) {
            null
        } else {
            copyText(RoomInvite.link(code, webUrl))
            "Link copied"
        }
    }

    private fun firebaseConfig(): WebFirebaseConfig? {
        configString("emulatorHost")?.let { return WebFirebaseConfig.emulator(it) }
        return WebFirebaseConfig(
            apiKey = configString("firebase.apiKey") ?: return null,
            authDomain = configString("firebase.authDomain") ?: return null,
            databaseUrl = configString("firebase.databaseURL") ?: return null,
            projectId = configString("firebase.projectId") ?: return null,
            appId = configString("firebase.appId") ?: return null,
        )
    }
}
