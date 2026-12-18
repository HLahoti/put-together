package com.example.puttogether.config

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.puttogether.haptics.HapticEvent
import com.example.puttogether.sound.SoundCue

/**
 * Every tunable in the app, shared by the Android app and the browser version.
 * Change a value here and rebuild; nothing else needs hunting down. Player-facing choices live in
 * [com.example.puttogether.data.UserSettings] instead.
 */
object AppConfig {

    // ─────────────────────────────────────────────────────────────────────
    // Puzzles
    // ─────────────────────────────────────────────────────────────────────
    object Pieces {
        /** Largest puzzle offered for solo play (lowered on low-memory phones). */
        const val MAX_SOLO: Int = 1000

        /** Largest puzzle offered in a room (keeps a game inside the free tier). */
        const val MAX_ONLINE: Int = 500

        /** Piece count the Create screen starts at. */
        const val DEFAULT_COUNT: Int = 96

        /** Variation the Create screen starts at (0 uniform … 1 wild). */
        const val DEFAULT_VARIATION: Double = 0.5
    }

    // ─────────────────────────────────────────────────────────────────────
    // Photos
    // ─────────────────────────────────────────────────────────────────────
    object Image {
        /** Long edge of a puzzle's stored photo, px. */
        const val MAX_LOCAL_EDGE: Int = 3072

        /** Long edge of the copy sent to a room, px (smaller = faster joins, less quota). */
        const val MAX_SHARED_EDGE: Int = 1600

        const val LOCAL_WEBP_QUALITY: Int = 90
        const val SHARED_WEBP_QUALITY: Int = 80

        /** Long edge of library thumbnails, px. */
        const val THUMB_EDGE: Int = 512
        const val THUMB_WEBP_QUALITY: Int = 80
    }

    // ─────────────────────────────────────────────────────────────────────
    // Piece sprites (pre-rendered once per puzzle)
    // ─────────────────────────────────────────────────────────────────────
    object Sprites {
        /** Sprite resolution limits, in pixels per cell. */
        const val MAX_PX_PER_UNIT: Int = 256
        const val MIN_PX_PER_UNIT: Int = 40

        /** Atlas page size, px. */
        const val ATLAS_PAGE: Int = 2048

        /** Share of the app's memory class the sprites may use, and a hard cap. */
        const val BUDGET_FRACTION: Float = 0.3f
        const val BUDGET_MAX_MB: Int = 96

        /** Cardboard bevel: offset of the rim light and shade, in cells. */
        const val BEVEL: Float = 0.022f
        const val BEVEL_LIGHT_ALPHA: Int = 95
        const val BEVEL_SHADE_ALPHA: Int = 110

        /** Hairline that separates touching pieces, in cells. */
        const val OUTLINE: Float = 0.008f
        const val OUTLINE_ALPHA: Int = 70

        /** Drop-shadow blur radius, in cells. */
        const val SHADOW_BLUR: Float = 0.05f
    }

    // ─────────────────────────────────────────────────────────────────────
    // Board feel
    // ─────────────────────────────────────────────────────────────────────
    object Board {
        /** How close counts as a fit, before the Snap strength setting scales it. */
        val SNAP_TOLERANCE: Dp = 18.dp

        /** Small pieces are easier to grab: the nearest one within this radius counts. */
        val MIN_HIT_RADIUS: Dp = 24.dp

        /** A held piece grows by this much and its shadow deepens. */
        const val LIFT_SCALE: Float = 1.04f

        /** Shadow offset (cells) for resting and held pieces, and their opacity. */
        const val SHADOW_OFFSET: Float = 0.03f
        const val LIFTED_SHADOW_OFFSET: Float = 0.09f
        const val SHADOW_ALPHA: Float = 0.38f
        const val LIFTED_SHADOW_ALPHA: Float = 0.5f

        /** Dragging this close to a screen edge pans the view. */
        val EDGE_PAN_ZONE: Dp = 56.dp

        /** Top edge-pan speed, dp per second. */
        const val EDGE_PAN_SPEED_DP: Float = 700f

        /** Closest zoom: a cell takes this share of the shorter screen side. */
        const val MAX_ZOOM_CELL_SHARE: Float = 0.45f

        /** Double tap zooms in by this factor (and back out to fit). */
        const val DOUBLE_TAP_ZOOM: Float = 2.5f

        /** With the zoom locked, a pinch or scroll that asks for this much zoom (in or out) pulses the lock button. */
        const val ZOOM_LOCK_NOTICE: Float = 1.15f

        /** The lock button pulses at most this often, however long someone keeps pinching. */
        const val ZOOM_LOCK_PULSE_GAP_MS: Long = 700L

        /** Frame outline and fill. */
        val FRAME_STROKE: Color = Color(0x33FFFFFF)
        val FRAME_FILL: Color = Color(0x14000000)
    }

    // ─────────────────────────────────────────────────────────────────────
    // Motion
    // ─────────────────────────────────────────────────────────────────────
    object Motion {
        /** A snapped piece settles into place over this long. */
        const val SNAP_MS: Int = 140

        /** A quarter turn takes this long. */
        const val TURN_MS: Int = 160

        /** Another player's drop glides over this long instead of jumping. */
        const val REMOTE_GLIDE_MS: Int = 250

        /** The finished photo fades in over the pieces over this long. */
        const val REVEAL_MS: Int = 1400

        /** How strongly the board blurs while paused. */
        val PAUSE_BLUR: Dp = 28.dp

        /** A veil of the table's colour over the paused board, so nothing shows through. */
        const val PAUSE_VEIL_ALPHA: Float = 0.45f

        /** Where blur isn't available (Android before 12) the veil is the bare table, fully solid, so nothing shows through. */
        const val PAUSE_VEIL_ALPHA_NO_BLUR: Float = 1f

        /** Controls fade to this while a piece is held. */
        const val CHROME_DIM_ALPHA: Float = 0.25f

        /** "Zoom locked" / "Zoom unlocked" shows above the bottom bar for this long. */
        const val ZOOM_LOCK_TOAST_MS: Long = 1400L
    }

    // Haptics: the Android vibration patterns are in HapticPatterns (app
    // module), next to the vibrator, because they are made of Android constants.

    // ─────────────────────────────────────────────────────────────────────
    // Sound effects (clips: shared-assets/sounds, Kenney, CC0)
    // ─────────────────────────────────────────────────────────────────────
    object Sound {
        /** Whether the Sounds setting starts on. */
        const val ON_BY_DEFAULT: Boolean = true

        /** Where the Volume setting starts, 0..1. */
        const val DEFAULT_VOLUME: Float = 0.8f

        /** The same event again within this long stays quiet (a burst of snaps is one sound). */
        const val MIN_GAP_MS: Long = 45

        /** Clips sounding at once, at most; the oldest makes way. */
        const val MAX_VOICES: Int = 8

        /**
         * Each event's sound: what every player hears (they can only turn sounds
         * off or down). A sound is a clip ("jingle/steel_01") or a group of takes
         * ("impact/wood_light", one at random): see SoundCatalog and
         * shared-assets/sounds. Edit here directly, or try clips in the Sound lab
         * (Settings, in Android debug builds and web/serve.sh builds only), then
         * "Copy as code" and paste over this.
         */
        val CUES: Map<HapticEvent, SoundCue> = mapOf(
            HapticEvent.TAP to SoundCue("impact/generic_light", volume = 0.25f, pitch = 1.3f, jitter = 0.04f, delayMs = 0),
            HapticEvent.PICK_UP to SoundCue("impact/soft_medium", volume = 0.35f, pitch = 1.4f, jitter = 0.06f, delayMs = 0),
            HapticEvent.SNAP to SoundCue("impact/wood_light", volume = 0.6f, pitch = 1.1f, jitter = 0.06f, delayMs = 0),
            HapticEvent.MULTI_SNAP to SoundCue("impact/wood_medium", volume = 0.7f, pitch = 1.0f, jitter = 0.05f, delayMs = 0),
            HapticEvent.LOCK to SoundCue("impact/plank_medium", volume = 0.55f, pitch = 1.2f, jitter = 0.04f, delayMs = 0),
            HapticEvent.BORDER_DONE to SoundCue("jingle/pizzicato_01", volume = 0.5f, pitch = 1.0f, jitter = 0.0f, delayMs = 0),
            HapticEvent.COMPLETE to SoundCue("jingle/steel_01", volume = 0.6f, pitch = 1.0f, jitter = 0.0f, delayMs = 0),
            HapticEvent.DENIED to SoundCue("impact/soft_heavy", volume = 0.4f, pitch = 0.8f, jitter = 0.03f, delayMs = 0),
            HapticEvent.PLAYER_JOINED to SoundCue("jingle/hit_00", volume = 0.4f, pitch = 1.0f, jitter = 0.0f, delayMs = 0),
        )
    }

    // ─────────────────────────────────────────────────────────────────────
    // Glass
    // ─────────────────────────────────────────────────────────────────────
    object Glass {
        val BLUR: Dp = 8.dp
        val LENS_HEIGHT: Dp = 14.dp
        val LENS_AMOUNT: Dp = 28.dp

        /** Tint over the blurred backdrop, so white text stays legible over bright photos. */
        val TINT: Color = Color(0x2E10141A)
        val TINT_STRONG: Color = Color(0x5210141A)

        /** Solid tier (old phones or "Reduce transparency"). */
        val SOLID_TOP: Color = Color(0xCC262B33)
        val SOLID_BOTTOM: Color = Color(0xCC181C22)
        val SOLID_BORDER: Color = Color(0x26FFFFFF)

        val PILL_HEIGHT: Dp = 52.dp
        val CARD_RADIUS: Dp = 28.dp
    }

    // ─────────────────────────────────────────────────────────────────────
    // Colours
    // ─────────────────────────────────────────────────────────────────────
    object Palette {
        val OnGlass = Color(0xFFF4F6F8)
        val OnGlassDim = Color(0xB3F4F6F8)
        val OnGlassFaint = Color(0x66F4F6F8)

        /** The one accent: progress, the primary action, the selected chip. */
        val Accent = Color(0xFFA8DCCB)
        val OnAccent = Color(0xFF0F1E1A)

        /** Android's brand green, only for the robot that points browser players to the app. */
        val AndroidGreen = Color(0xFF3DDC84)

        /** Seat colours for players in a room (outlines, avatar dots). */
        val Seats = listOf(
            Color(0xFFF2B880), Color(0xFF8FC8F0), Color(0xFFE59AC0), Color(0xFFA6D98C),
            Color(0xFFC6A8F0), Color(0xFFF0D77A), Color(0xFF7FD6D0), Color(0xFFF09A8A),
        )
    }

    // ─────────────────────────────────────────────────────────────────────
    // Together (rooms) — sized for Firebase's free Spark plan
    // ─────────────────────────────────────────────────────────────────────
    object Online {
        const val MAX_PLAYERS: Int = 8

        /** Live-drag updates per second while holding a piece; 0 turns live drag off. */
        const val LIVE_DRAG_HZ: Int = 6

        /** How often a member marks the room as still in use. */
        const val HEARTBEAT_MS: Long = 120_000

        /** Image chunk size in the database (base64 characters). */
        const val IMAGE_CHUNK_CHARS: Int = 256 * 1024

        /** The latest Android app itself, for the browser's "Android app" card. */
        const val APK_URL: String = "https://github.com/HLahoti/put-together/releases/latest/download/PutTogether.apk"

        /**
         * The newest published release, which installed apps check for updates
         * (UpdateChecker). Releases need a version tag like v1.2 and the APK
         * attached as [APK_NAME]; drafts and pre-releases aren't offered.
         */
        const val LATEST_RELEASE_API: String = "https://api.github.com/repos/HLahoti/put-together/releases/latest"

        /** The APK's file name on each release. */
        const val APK_NAME: String = "PutTogether.apk"

        /** Step-by-step install help (allowing unknown apps, Play Protect). */
        const val INSTALL_HELP_URL: String = "https://github.com/HLahoti/put-together#installing"

        /**
         * Where the browser version is hosted (web/deploy.sh, Cloudflare Pages).
         * When set, shared room codes carry a link into the room: it opens the
         * Android app where it's installed, the browser version elsewhere.
         * The Android app claims this host's /r/ links: keep `webHost` in
         * app/build.gradle.kts and web/.../.well-known/assetlinks.json in step.
         */
        const val WEB_URL: String = "https://puttogether.pages.dev"

        /**
         * Realtime Database URL. Leave empty to use the one in google-services.json
         * (present when the database was created before that file was downloaded).
         */
        const val DATABASE_URL: String = ""
    }
}
