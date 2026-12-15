package com.example.puttogether.web

import kotlinx.coroutines.await
import kotlin.js.Promise

// The handful of browser APIs the shell uses.

internal fun hideLoadingMessage(): Unit = js("{ const m = document.getElementById('message'); if (m) m.remove(); }")

/** The first screen is drawn: index.html stops showing startup errors in place of the app. */
internal fun markStarted(): Unit = js("{ window.putTogetherStarted = true; }")

internal fun showLoadingMessage(text: String): Unit = js("{ const m = document.getElementById('message'); if (m) m.textContent = text; }")

/** The site's address, e.g. "https://put-together.pages.dev". */
internal fun origin(): String = js("location.origin")

internal fun pathname(): String = js("location.pathname")

/** Served from this computer or the local network (web/serve.sh), not from the published site. */
internal fun isLocalHost(): Boolean = js(
    "/^(localhost|127\\.|10\\.|192\\.168\\.|172\\.(1[6-9]|2\\d|3[01])\\.|\\[::1\\])/.test(location.hostname)",
)

internal fun search(): String = js("location.search")

/** Changes the address bar without loading anything or adding a history entry (the entry keeps its state). */
internal fun replaceUrl(path: String): Unit = js("{ history.replaceState(history.state, '', path); }")

internal fun localStorageGet(key: String): String? = js("{ try { return localStorage.getItem(key); } catch (e) { return null; } }")

internal fun localStorageSet(key: String, value: String): Unit = js("{ try { localStorage.setItem(key, value); } catch (e) {} }")

/** Opens the system share sheet when the browser has one; false if it doesn't. */
internal fun shareText(text: String): Boolean = js("{ if (!navigator.share) return false; navigator.share({ text: text }).catch(() => {}); return true; }")

internal fun copyText(text: String): Unit = js("{ if (navigator.clipboard) navigator.clipboard.writeText(text).catch(() => {}); }")

/** True on phones and tablets, where a share sheet is the natural way to send a link. */
internal fun isTouchDevice(): Boolean = js("matchMedia('(pointer: coarse)').matches")

/** A string from window.putTogetherConfig (set by config.js), by dotted path; null if absent. */
internal fun configString(path: String): String? = js(
    "{ let v = window.putTogetherConfig; for (const k of path.split('.')) { if (v == null) return null; v = v[k]; } return v == null ? null : String(v); }",
)

private fun fetchBytes(url: String): Promise<JsAny> = js("fetch(url).then(r => { if (!r.ok) throw new Error(r.status); return r.arrayBuffer(); }).then(b => new Uint8Array(b))")

/** Downloads [url] (relative to the site) as bytes. */
internal suspend fun download(url: String): ByteArray = fetchBytes(url).await<JsAny>().toByteArray()

// ── History: the browser's back button ──────────────────────────────────

/**
 * Adds a history entry (marked, so the navigator can tell its own entries
 * apart) showing [path], without loading anything.
 */
internal fun pushMarkedState(path: String, mark: String): Unit = js("{ history.pushState({ puttogether: mark }, '', path); }")

/** True when the current history entry is one [pushMarkedState] added with [mark]. */
internal fun onMarkedState(mark: String): Boolean = js("!!(history.state && history.state.puttogether === mark)")

internal fun historyBack(): Unit = js("{ history.back(); }")

/** Calls [onPop] whenever the back (or forward) button moves through history. */
internal fun onPopState(onPop: () -> Unit): Unit = js("{ window.addEventListener('popstate', () => onPop()); }")

/** Asks the browser to keep this site's saved puzzles even when space runs low. Best effort. */
internal fun requestPersistentStorage(): Unit = js("{ try { if (navigator.storage && navigator.storage.persist) navigator.storage.persist().catch(() => {}); } catch (e) {} }")
