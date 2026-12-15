package com.example.puttogether

import android.app.Application
import android.os.Build
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.cut.CutGenerators
import com.example.puttogether.core.online.OnlineClient
import com.example.puttogether.data.FileBlobStore
import com.example.puttogether.data.PuzzleLibrary
import com.example.puttogether.data.StoredPuzzleLibrary
import com.example.puttogether.data.SharedPreferencesStore
import com.example.puttogether.data.UserSettings
import com.example.puttogether.firebase.FirebaseEmulator
import com.example.puttogether.firebase.RtdbOnlineClient
import com.example.puttogether.haptics.Haptics
import com.example.puttogether.haptics.VibratorHaptics
import com.example.puttogether.image.AndroidPictureCodec
import com.example.puttogether.image.PictureCodec
import com.example.puttogether.online.LibraryRoomKeeper
import com.example.puttogether.online.RoomHolder
import com.example.puttogether.online.RoomKeeper
import com.example.puttogether.render.SpriteBoardPainters
import com.example.puttogether.ui.play.BoardPainters
import com.example.puttogether.render.MemoryBudget
import com.example.puttogether.sound.Feedback
import com.example.puttogether.sound.SoundPoolPlayer
import com.example.puttogether.sound.SoundTuning
import com.example.puttogether.sound.Sounds
import com.example.puttogether.ui.glass.GlassTier
import com.example.puttogether.update.HttpReleaseFeed
import com.example.puttogether.update.UpdateChecker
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

    val settings = UserSettings(SharedPreferencesStore(app, "settings"))

    /** The Sound lab (Settings), for choosing sounds: debug builds only, never in a release. */
    val soundLab: Boolean = BuildConfig.DEBUG

    /** Sound effects through SoundPool: AppConfig's cues, plus the lab's changes where there is a lab. */
    val sounds = Sounds(
        SoundPoolPlayer(app), settings,
        SoundTuning(if (soundLab) SharedPreferencesStore(app, "sound-lab") else null),
    )

    /** Each event is felt (the vibrator) and heard (sounds). */
    val haptics: Haptics = Feedback(VibratorHaptics(app, settings), sounds)

    /** The best glass this phone draws: refraction needs Android 13, blur 12. */
    val bestGlass: GlassTier = when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> GlassTier.TINTED
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> GlassTier.FROSTED
        else -> GlassTier.LIQUID
    }

    /** Every piece-shape generator this app version ships. */
    val cuts: CutGenerators = CutGenerators.default()

    /** Reading, cropping and saving pictures: android.graphics. */
    val codec: PictureCodec = AndroidPictureCodec

    /** The player's puzzles, as files in the app's private storage (filesDir/puzzles/{id}/…). */
    val library: PuzzleLibrary = StoredPuzzleLibrary(FileBlobStore(File(app.filesDir, "puzzles")), codec, Dispatchers.IO)

    /** Memory the piece sprites may use on this phone. */
    val spriteBudgetBytes: Long = MemoryBudget.bytes(app)

    /** How the board is drawn: pre-rendered sprites on android.graphics. */
    val boardPainters: BoardPainters = SpriteBoardPainters(spriteBudgetBytes)

    /** "Keep a copy" of a room's puzzle goes to the library. */
    val roomKeeper: RoomKeeper = LibraryRoomKeeper(library, codec)

    /** Largest puzzle this phone handles comfortably. */
    val maxPieces: Int = MemoryBudget.maxPieces(app)

    /** Debug builds made with -PfirebaseEmulatorHost use the local Firebase emulators. */
    private val emulatorHost = if (BuildConfig.DEBUG) BuildConfig.FIREBASE_EMULATOR_HOST else ""

    /** Rooms: Firebase when this build has a google-services.json, otherwise Together explains how to set it up. */
    val online: OnlineClient = RtdbOnlineClient.createOrNull(
        context = app,
        databaseUrl = if (emulatorHost.isNotEmpty()) FirebaseEmulator.databaseUrl(emulatorHost) else AppConfig.Online.DATABASE_URL,
        maxPieces = AppConfig.Pieces.MAX_ONLINE,
        chunkChars = AppConfig.Online.IMAGE_CHUNK_CHARS,
        heartbeatMs = AppConfig.Online.HEARTBEAT_MS,
    ) ?: OnlineClient.Unavailable

    /** Rooms joined in this process, handed from the lobby to the room screen. */
    val rooms = RoomHolder()

    /** New versions: the latest GitHub release, checked now and then (installs are sideloaded, so nothing else tells players). */
    val updates = UpdateChecker(
        currentVersion = BuildConfig.VERSION_NAME,
        feed = HttpReleaseFeed(AppConfig.Online.LATEST_RELEASE_API, AppConfig.Online.APK_NAME),
        settings = settings,
        store = SharedPreferencesStore(app, "updates"),
        scope = appScope,
        now = System::currentTimeMillis,
    )
}
