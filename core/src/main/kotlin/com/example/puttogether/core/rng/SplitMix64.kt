package com.example.puttogether.core.rng

/**
 * A small PRNG with a fixed, documented algorithm (SplitMix64), so a seed gives
 * the same numbers on every device and every app version.
 *
 * kotlin.random's `Random(seed)` only promises a repeatable sequence within one
 * Kotlin runtime version. Two players on different app versions must still cut
 * identical pieces from the same seed, so the puzzle engine never uses it.
 *
 * Only exact arithmetic is used on the results (no trig), so the doubles that
 * come out of the generators are bit-identical across JVMs too.
 */
class SplitMix64(seed: Long) {
    private var state: Long = seed

    fun nextLong(): Long {
        state += GOLDEN_GAMMA
        var z = state
        z = (z xor (z ushr 30)) * MIX_1
        z = (z xor (z ushr 27)) * MIX_2
        return z xor (z ushr 31)
    }

    /** Uniform in [0, 1). */
    fun nextDouble(): Double = (nextLong() ushr 11) * DOUBLE_UNIT

    /** Uniform in [-1, 1). */
    fun nextSigned(): Double = nextDouble() * 2.0 - 1.0

    fun nextBoolean(): Boolean = nextLong() < 0

    /** Uniform in [0, bound). */
    fun nextInt(bound: Int): Int {
        require(bound > 0) { "bound must be positive" }
        return ((nextLong() ushr 1) % bound).toInt()
    }

    /** Fisher–Yates shuffle, in place. */
    fun shuffle(values: IntArray) {
        for (i in values.lastIndex downTo 1) {
            val j = nextInt(i + 1)
            val t = values[i]
            values[i] = values[j]
            values[j] = t
        }
    }

    companion object {
        private val GOLDEN_GAMMA = 0x9E3779B97F4A7C15uL.toLong()
        private val MIX_1 = 0xBF58476D1CE4E5B9uL.toLong()
        private val MIX_2 = 0x94D049BB133111EBuL.toLong()
        private const val DOUBLE_UNIT = 1.0 / (1L shl 53)

        /**
         * One well-spread seed from several values, e.g. (seed, edge kind, row, col),
         * so every edge gets its own stream regardless of generation order.
         */
        fun seedOf(vararg parts: Long): Long {
            var h = 0x5DEECE66DL
            for (p in parts) h = SplitMix64(h xor p).nextLong()
            return h
        }

        /** A fresh random seed, for new puzzles. Not used where results must repeat. */
        fun randomSeed(): Long = SplitMix64(System.nanoTime() xor System.currentTimeMillis()).nextLong()
    }
}
