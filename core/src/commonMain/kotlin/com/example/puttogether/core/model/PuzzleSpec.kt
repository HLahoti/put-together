package com.example.puttogether.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class CutStyle {
    /** Classic knobbed pieces. */
    CLASSIC,

    /** Smaller, rounder tabs: easier to read at a glance. */
    GENTLE,

    /** No tabs: a plain grid, for kids or very large counts. */
    SQUARE,
}

@Serializable
enum class StartLayout {
    /** Pieces start scattered around the frame on the table. */
    SCATTER,

    /** Pieces start in the tray and are pulled onto the table one by one. */
    TRAY,
}

/**
 * Hand-tuned shape knobs, for the "More" options. When absent, the generator
 * derives them from [CutSpec.variation].
 */
@Serializable
data class CutTuning(
    /** How far interior lattice corners wander, as a fraction of a cell (0..0.15). */
    val warp: Double,
    /** How much each tab's position, size and shape vary (0..1). */
    val jitter: Double,
    /** Tab size as a fraction of the cell (≈0.10..0.20). */
    val tabSize: Double,
)

/** Everything that decides piece shapes. */
@Serializable
data class CutSpec(
    val style: CutStyle = CutStyle.CLASSIC,
    /** Bumped whenever a generator's output changes; old versions stay for old saves. */
    val generatorVersion: Int = 1,
    val seed: Long,
    /** The one user-facing knob: 0 = uniform pieces, 1 = very varied. */
    val variation: Double = 0.5,
    val tuning: CutTuning? = null,
)

/**
 * A complete puzzle, minus the photo itself. The same spec and the same image
 * give the same puzzle on every device; a room sends only this plus the photo.
 */
@Serializable
data class PuzzleSpec(
    /** SHA-256 (hex) of the image bytes this puzzle uses. */
    val imageHash: String,
    /** Width / height of the (cropped) image. */
    val aspect: Double,
    val rows: Int,
    val cols: Int,
    val cut: CutSpec,
    /** Pieces start turned and can be rotated. */
    val rotation: Boolean = false,
    /** Pieces lock into an outline on the table when placed at their spot. */
    val frame: Boolean = true,
    val start: StartLayout = StartLayout.SCATTER,
    /** Where pieces start, so no initial ops are ever needed. */
    val layoutSeed: Long,
) {
    val pieceCount: Int get() = rows * cols

    /** Puzzle width in units: one unit per column. */
    val width: Double get() = cols.toDouble()

    /** Puzzle height in units. */
    val height: Double get() = cols / aspect
}
