package com.example.puttogether.core.hash

/**
 * SHA-256 (FIPS 180-4) in plain Kotlin, so every platform names a picture by
 * the same hash without a platform crypto API (the browser's is async-only).
 * Fast enough for photos: a few MB hash in well under a second.
 */
object Sha256 {

    /** The hash of [bytes] as 64 lowercase hex digits, as `PuzzleSpec.imageHash` stores it. */
    fun hex(bytes: ByteArray): String {
        val digest = digest(bytes)
        val out = CharArray(64)
        for (i in digest.indices) {
            val b = digest[i].toInt() and 0xff
            out[i * 2] = HEX[b ushr 4]
            out[i * 2 + 1] = HEX[b and 0x0f]
        }
        return out.concatToString()
    }

    fun digest(bytes: ByteArray): ByteArray {
        val h = H0.copyOf()
        val w = IntArray(64)
        val bitLength = bytes.size.toLong() * 8
        // Message, then 0x80, zeros, and the 64-bit length: a whole number of 64-byte blocks.
        val padded = ((bytes.size + 9 + 63) / 64) * 64
        var offset = 0
        while (offset < padded) {
            for (t in 0 until 16) {
                var word = 0
                for (k in 0 until 4) word = (word shl 8) or byteAt(bytes, offset + t * 4 + k, padded, bitLength)
                w[t] = word
            }
            for (t in 16 until 64) {
                val s0 = w[t - 15].rotateRight(7) xor w[t - 15].rotateRight(18) xor (w[t - 15] ushr 3)
                val s1 = w[t - 2].rotateRight(17) xor w[t - 2].rotateRight(19) xor (w[t - 2] ushr 10)
                w[t] = w[t - 16] + s0 + w[t - 7] + s1
            }
            var a = h[0]; var b = h[1]; var c = h[2]; var d = h[3]
            var e = h[4]; var f = h[5]; var g = h[6]; var hh = h[7]
            for (t in 0 until 64) {
                val s1 = e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)
                val ch = (e and f) xor (e.inv() and g)
                val t1 = hh + s1 + ch + K[t] + w[t]
                val s0 = a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)
                val maj = (a and b) xor (a and c) xor (b and c)
                val t2 = s0 + maj
                hh = g; g = f; f = e; e = d + t1
                d = c; c = b; b = a; a = t1 + t2
            }
            h[0] += a; h[1] += b; h[2] += c; h[3] += d
            h[4] += e; h[5] += f; h[6] += g; h[7] += hh
            offset += 64
        }
        val out = ByteArray(32)
        for (i in 0 until 8) for (k in 0 until 4) out[i * 4 + k] = (h[i] ushr (24 - k * 8)).toByte()
        return out
    }

    /** Byte [i] of the padded message. */
    private fun byteAt(bytes: ByteArray, i: Int, padded: Int, bitLength: Long): Int = when {
        i < bytes.size -> bytes[i].toInt() and 0xff
        i == bytes.size -> 0x80
        i >= padded - 8 -> ((bitLength ushr ((padded - 1 - i) * 8)) and 0xff).toInt()
        else -> 0
    }

    private val HEX = "0123456789abcdef".toCharArray()

    private val H0 = intArrayOf(
        0x6a09e667, -0x4498517b, 0x3c6ef372, -0x5ab00ac6, 0x510e527f, -0x64fa9774, 0x1f83d9ab, 0x5be0cd19,
    )

    private val K = longArrayOf(
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
        0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
        0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
        0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
    ).map { it.toInt() }.toIntArray()
}
