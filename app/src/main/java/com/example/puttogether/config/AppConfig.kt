package com.example.puttogether.config

import android.os.VibrationEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Every tunable in the app. Change a value here and rebuild; nothing else
 * needs hunting down. Player-facing choices live in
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

        /** Interior pieces fade to this when "Edges only" is on. */
        const val FILTERED_ALPHA: Float = 0.18f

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

        /** Controls fade to this while a piece is held. */
        const val CHROME_DIM_ALPHA: Float = 0.25f
    }

    // ─────────────────────────────────────────────────────────────────────
    // Haptics: one pattern per event. Each step is a composition primitive
    // (API 30+; LOW_TICK/THUD/SPIN need 31+) at a scale, after a delay.
    // Phones missing a primitive fall back to [Step.fallback] or a predefined
    // effect. PRIMITIVE_TICK is too faint on some phones (learnt on Reversi),
    // so taps use a scaled-down CLICK.
    // ─────────────────────────────────────────────────────────────────────
    object Haptics {
        data class Step(val primitive: Int, val scale: Float, val delayMs: Int = 0, val fallback: Int? = null)

        /** Predefined effect (API 29) used when primitives aren't supported. */
        data class Pattern(val steps: List<Step>, val predefined: Int, val oneShotMs: Long)

        private const val CLICK = VibrationEffect.Composition.PRIMITIVE_CLICK
        private const val TICK = VibrationEffect.Composition.PRIMITIVE_TICK
        private const val LOW_TICK = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
        private const val THUD = VibrationEffect.Composition.PRIMITIVE_THUD
        private const val QUICK_RISE = VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
        private const val SLOW_RISE = VibrationEffect.Composition.PRIMITIVE_SLOW_RISE

        val TAP = Pattern(listOf(Step(CLICK, 0.35f)), VibrationEffect.EFFECT_TICK, 10)
        val PICK_UP = Pattern(listOf(Step(LOW_TICK, 0.7f, fallback = CLICK)), VibrationEffect.EFFECT_TICK, 8)
        val SNAP = Pattern(listOf(Step(CLICK, 0.8f)), VibrationEffect.EFFECT_CLICK, 14)
        val MULTI_SNAP = Pattern(listOf(Step(CLICK, 0.9f), Step(CLICK, 0.7f, 45)), VibrationEffect.EFFECT_DOUBLE_CLICK, 24)
        val LOCK = Pattern(listOf(Step(THUD, 0.9f, fallback = CLICK)), VibrationEffect.EFFECT_HEAVY_CLICK, 20)
        val BORDER_DONE = Pattern(listOf(Step(QUICK_RISE, 0.6f), Step(CLICK, 0.8f, 60)), VibrationEffect.EFFECT_DOUBLE_CLICK, 30)
        val COMPLETE = Pattern(
            listOf(Step(SLOW_RISE, 0.7f), Step(CLICK, 0.9f, 80), Step(CLICK, 0.6f, 120)),
            VibrationEffect.EFFECT_HEAVY_CLICK, 40,
        )
        val DENIED = Pattern(listOf(Step(LOW_TICK, 0.5f, fallback = TICK), Step(LOW_TICK, 0.5f, 70, fallback = TICK)), VibrationEffect.EFFECT_DOUBLE_CLICK, 12)
        val PLAYER_JOINED = Pattern(listOf(Step(LOW_TICK, 0.6f, fallback = CLICK)), VibrationEffect.EFFECT_TICK, 10)

        /** Ignore an effect that starts sooner than this after the last one. */
        const val MIN_GAP_MS: Long = 30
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

        /** Download page shared with the room code, for friends without the app. */
        const val DOWNLOAD_URL: String = ""

        /**
         * Realtime Database URL. Leave empty to use the one in google-services.json
         * (present when the database was created before that file was downloaded).
         */
        const val DATABASE_URL: String = ""
    }
}
