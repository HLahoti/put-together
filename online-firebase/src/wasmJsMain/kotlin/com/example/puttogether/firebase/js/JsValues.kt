package com.example.puttogether.firebase.js

// Converts between plain Kotlin values (maps, lists, strings, numbers,
// booleans, null) and JS values, directly rather than through JSON text, so
// numbers cross without being printed and re-parsed.

private fun newObject(): JsAny = js("({})")

private fun newArray(): JsAny = js("([])")

private fun setNumber(o: JsAny, k: String, v: Double): Unit = js("{ o[k] = v; }")

private fun setString(o: JsAny, k: String, v: String): Unit = js("{ o[k] = v; }")

private fun setBoolean(o: JsAny, k: String, v: Boolean): Unit = js("{ o[k] = v; }")

private fun setValue(o: JsAny, k: String, v: JsAny?): Unit = js("{ o[k] = v; }")

private fun pushValue(a: JsAny, v: JsAny?): Unit = js("{ a.push(v); }")

private fun typeOf(v: JsAny): String = js("(Array.isArray(v) ? 'array' : typeof v)")

private fun keysOf(o: JsAny): JsArray<JsString> = js("Object.keys(o)")

private fun propOf(o: JsAny, k: String): JsAny? = js("o[k]")

private fun lengthOf(a: JsAny): Int = js("a.length")

private fun itemOf(a: JsAny, i: Int): JsAny? = js("a[i]")

private fun numberOf(v: JsAny): Double = js("v")

private fun booleanOf(v: JsAny): Boolean = js("v")

private fun stringOf(v: JsAny): String = js("v")

/** A Kotlin map, list or scalar as a JS value. */
fun toJs(value: Any?): JsAny? {
    if (value == null) return null
    return when (value) {
        is Map<*, *> -> newObject().also { o -> value.forEach { (k, v) -> put(o, k.toString(), v) } }
        is List<*> -> newArray().also { a -> value.forEach { pushValue(a, toJs(it)) } }
        is String -> value.toJsString()
        is Boolean -> value.toJsBoolean()
        is Number -> value.toDouble().toJsNumber()
        else -> error("Can't send a ${value::class.simpleName} to the database")
    }
}

private fun put(o: JsAny, k: String, v: Any?) {
    when (v) {
        null -> setValue(o, k, null)
        is String -> setString(o, k, v)
        is Boolean -> setBoolean(o, k, v)
        is Int -> setNumber(o, k, v.toDouble())
        is Long -> setNumber(o, k, v.toDouble())
        is Float -> setNumber(o, k, v.toDouble())
        is Double -> setNumber(o, k, v)
        is Map<*, *>, is List<*> -> setValue(o, k, toJs(v))
        else -> error("Can't send a ${v::class.simpleName} to the database")
    }
}

/** A JS value as Kotlin: objects become maps, arrays lists, numbers Doubles. */
fun fromJs(value: JsAny?): Any? {
    if (value == null) return null
    return when (typeOf(value)) {
        "string" -> stringOf(value)
        "number" -> numberOf(value)
        "boolean" -> booleanOf(value)
        "array" -> List(lengthOf(value)) { fromJs(itemOf(value, it)) }
        "object" -> {
            val keys = keysOf(value)
            buildMap { for (i in 0 until keys.length) { val k = keys[i]!!.toString(); put(k, fromJs(propOf(value, k))) } }
        }
        else -> null
    }
}

/** Calls a JS function that takes no arguments (such as a listener's detach function). */
fun callJs(f: JsAny): Unit = js("{ f(); }")
