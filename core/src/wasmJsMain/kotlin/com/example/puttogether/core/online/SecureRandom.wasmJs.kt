package com.example.puttogether.core.online

import kotlin.random.Random

/** 32 random bits from the browser's crypto.getRandomValues, as a signed Int. */
@JsFun("() => crypto.getRandomValues(new Int32Array(1))[0]")
private external fun cryptoInt(): Int

private object CryptoRandom : Random() {
    override fun nextBits(bitCount: Int): Int =
        if (bitCount == 0) 0 else cryptoInt().ushr(32 - bitCount) and (-bitCount shr 31)
}

internal actual fun secureRandom(): Random = CryptoRandom
