package com.example.puttogether.web

// Moving bytes between Kotlin and JS. Wasm can't hand a ByteArray to JS
// directly, so these copy, four bytes per call through an Int32Array view
// (browsers are little-endian), which keeps a photo's megabytes quick.

private fun newWords(count: Int): JsAny = js("new Int32Array(count)")

private fun setWord(words: JsAny, i: Int, v: Int): Unit = js("{ words[i] = v; }")

private fun getWord(words: JsAny, i: Int): Int = js("words[i]")

private fun bytesView(words: JsAny, length: Int): JsAny = js("new Uint8Array(words.buffer, 0, length)")

private fun byteLength(bytes: JsAny): Int = js("bytes.length")

/** A Uint8Array (or Int8Array) as whole 32-bit words, padded with zeros. */
private fun wordsOf(bytes: JsAny): JsAny = js(
    "(() => { const b = new Uint8Array((bytes.length + 3) & ~3); b.set(new Uint8Array(bytes.buffer, bytes.byteOffset, bytes.length)); return new Int32Array(b.buffer); })()",
)

/** This array as a new Uint8Array. */
internal fun ByteArray.toUint8Array(): JsAny {
    val words = newWords((size + 3) / 4)
    var w = 0
    var i = 0
    while (i < size) {
        var v = 0
        for (k in 0 until 4) {
            if (i + k < size) v = v or ((this[i + k].toInt() and 0xff) shl (8 * k))
        }
        setWord(words, w++, v)
        i += 4
    }
    return bytesView(words, size)
}

/** A Uint8Array or Int8Array from JS as a Kotlin ByteArray. */
internal fun JsAny.toByteArray(): ByteArray {
    val size = byteLength(this)
    val words = wordsOf(this)
    val out = ByteArray(size)
    var i = 0
    var w = 0
    while (i < size) {
        val v = getWord(words, w++)
        for (k in 0 until 4) {
            if (i + k < size) out[i + k] = (v ushr (8 * k)).toByte()
        }
        i += 4
    }
    return out
}

/** RGBA pixels from an Int32Array view of ImageData, as bytes in the same order. */
internal fun rgbaWordsToBytes(words: JsAny, pixels: Int): ByteArray {
    val out = ByteArray(pixels * 4)
    for (p in 0 until pixels) {
        val v = getWord(words, p)
        val o = p * 4
        out[o] = v.toByte()
        out[o + 1] = (v ushr 8).toByte()
        out[o + 2] = (v ushr 16).toByte()
        out[o + 3] = (v ushr 24).toByte()
    }
    return out
}
