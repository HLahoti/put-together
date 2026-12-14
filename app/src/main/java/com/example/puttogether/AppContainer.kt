package com.example.puttogether

import android.app.Application
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.cut.CutGenerators
import com.example.puttogether.core.online.OnlineClient
import com.example.puttogether.data.LocalPuzzleLibrary
import com.example.puttogether.data.PuzzleLibrary
import com.example.puttogether.data.UserSettings
import com.example.puttogether.firebase.RtdbOnlineClient
import com.example.puttogether.haptics.Haptics
import com.example.puttogether.haptics.VibratorHaptics
import com.example.puttogether.online.RoomHolder
import com.example.puttogether.render.MemoryBudget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/**
 * The one place implementations are chosen. Swapping a backend, the haptics
 * engine or the library storage is a one-line change here; nothing else in
 * the app knows which implementation it's talking to.
 */
class AppContainer(val app: Application) {

    /** For work that must outlive a screen (final saves, leaving a room). Main thread. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val settings = UserSettings(app)

    val haptics: Haptics = VibratorHaptics(app, settings)

    /** Every piece-shape generator this app version ships. */
    val cuts: CutGenerators = CutGenerators.default()

    val library: PuzzleLibrary = LocalPuzzleLibrary(File(app.filesDir, "puzzles"))

    /** Memory the piece sprites may use on this phone. */
    val spriteBudgetBytes: Long = MemoryBudget.bytes(app)

    /** Largest puzzle this phone handles comfortably. */
    val maxPieces: Int = MemoryBudget.maxPieces(app)

    /** Rooms: Firebase when this build has a google-services.json, otherwise Together explains how to set it up. */
    val online: OnlineClient = RtdbOnlineClient.createOrNull(
        context = app,
        databaseUrl = AppConfig.Online.DATABASE_URL,
        maxPieces = AppConfig.Pieces.MAX_ONLINE,
        chunkChars = AppConfig.Online.IMAGE_CHUNK_CHARS,
        heartbeatMs = AppConfig.Online.HEARTBEAT_MS,
    ) ?: OnlineClient.Unavailable

    /** Rooms joined in this process, handed from the lobby to the room screen. */
    val rooms = RoomHolder()
}
