package com.example.puttogether.update

import com.example.puttogether.data.KeyValueStore
import com.example.puttogether.data.UserSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A published version of the app: [version] like "1.2", its release notes page and its APK. */
data class Release(val version: String, val pageUrl: String, val downloadUrl: String)

/** Where the newest published version is found. Throws when it can't be reached. */
fun interface ReleaseFeed {
    suspend fun latest(): Release
}

/** Version names like "1.2", "v1.10" or "1.2.1". */
object AppVersions {
    /** The numbers in [version] ("v1.10-beta" → [1, 10]), or null when it isn't a version. */
    fun parts(version: String): List<Int>? {
        val core = version.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
        if (core.isEmpty()) return null
        return core.split('.').map { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return null }
    }

    /** True when [candidate] is a later version than [current] (1.10 is later than 1.9; 1.2 and 1.2.0 are the same). */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = parts(candidate) ?: return false
        val b = parts(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** "v1.2" → "1.2". */
    fun display(version: String): String = version.trim().removePrefix("v").removePrefix("V")
}

/** Reads GitHub's "latest release" answer (GET /repos/{owner}/{repo}/releases/latest). */
object GitHubReleases {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The release in [body], or null when it isn't one players can install:
     * a draft or pre-release, a tag that isn't a version, or no [apkName] attached.
     */
    fun parse(body: String, apkName: String): Release? {
        val o = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        if (o.flag("draft") || o.flag("prerelease")) return null
        val tag = o.text("tag_name") ?: return null
        if (AppVersions.parts(tag) == null) return null
        val page = o.text("html_url") ?: return null
        val apk = runCatching { o["assets"]?.jsonArray }.getOrNull()
            ?.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            ?.firstOrNull { it.text("name") == apkName }
            ?.text("browser_download_url")
            ?: return null
        return Release(AppVersions.display(tag), page, apk)
    }

    private fun JsonObject.text(key: String): String? = runCatching { get(key)?.jsonPrimitive?.contentOrNull }.getOrNull()
    private fun JsonObject.flag(key: String): Boolean = runCatching { get(key)?.jsonPrimitive?.booleanOrNull }.getOrNull() ?: false
}

/**
 * Finds out whether there's a newer version than this one ([currentVersion]),
 * so players don't have to go looking. Asks [feed] at most every [intervalMs]
 * (when [UserSettings.checkForUpdates] is on, or [checkNow] is pressed), and
 * remembers the answer in [store] between launches.
 *
 * [offer] is what the home screen shows: a newer version the player hasn't
 * put off with [later]. [available] is any newer version, for Settings.
 */
class UpdateChecker(
    private val currentVersion: String,
    private val feed: ReleaseFeed,
    private val settings: UserSettings,
    private val store: KeyValueStore,
    scope: CoroutineScope,
    private val now: () -> Long,
    private val intervalMs: Long = DEFAULT_INTERVAL_MS,
) {
    enum class Status { IDLE, CHECKING, DONE, FAILED }

    private val scope = scope
    private var job: Job? = null

    private val _status = MutableStateFlow(Status.IDLE)
    /** The last check this run: FAILED when the feed couldn't be reached. */
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _available = MutableStateFlow(cachedRelease()?.takeIf { isNewer(it) })
    /** A newer version than this one, as of the last successful check (kept across launches). */
    val available: StateFlow<Release?> = _available.asStateFlow()

    private val putOff = MutableStateFlow(store.getString(K_PUT_OFF))
    private val startedThisRun = MutableStateFlow<String?>(null)

    val offer: StateFlow<Release?> = combine(_available, putOff, startedThisRun, settings.checkForUpdates) { r, off, started, on ->
        r?.takeIf { on && it.version != off && it.version != started }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /** At launch: checks unless it's off or the last check was recent. */
    fun checkIfDue() {
        if (!settings.checkForUpdates.value) return
        val last = store.getString(K_CHECKED_AT)?.toLongOrNull()
        // A clock set back (age < 0) counts as due, so it can't silence checks for days.
        if (last != null && now() - last in 0 until intervalMs) return
        check()
    }

    /** Settings' "Check now": asks straight away, even when automatic checks are off. */
    fun checkNow() = check()

    /** "Later" on the home screen: don't offer this version again (a newer one still is). */
    fun later(release: Release) {
        putOff.value = release.version
        store.putString(K_PUT_OFF, release.version)
    }

    /** The player went to download [release]: stop offering it for the rest of this run. */
    fun started(release: Release) {
        startedThisRun.value = release.version
    }

    private fun check() {
        if (job?.isActive == true) return
        _status.value = Status.CHECKING
        job = scope.launch {
            try {
                val latest = feed.latest()
                store.putString(K_VERSION, latest.version)
                store.putString(K_PAGE, latest.pageUrl)
                store.putString(K_APK, latest.downloadUrl)
                store.putString(K_CHECKED_AT, now().toString())
                _available.value = latest.takeIf { isNewer(it) }
                _status.value = Status.DONE
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Offline, GitHub busy, rate-limited: say nothing; the next launch tries again.
                _status.value = Status.FAILED
            }
        }
    }

    private fun isNewer(r: Release) = AppVersions.isNewer(r.version, currentVersion)

    private fun cachedRelease(): Release? {
        val v = store.getString(K_VERSION) ?: return null
        val page = store.getString(K_PAGE) ?: return null
        val apk = store.getString(K_APK) ?: return null
        return Release(v, page, apk)
    }

    companion object {
        /** Six hours: a new release reaches players the same day without asking GitHub on every launch. */
        const val DEFAULT_INTERVAL_MS: Long = 6 * 60 * 60 * 1000L

        private const val K_VERSION = "latestVersion"
        private const val K_PAGE = "latestPage"
        private const val K_APK = "latestApk"
        private const val K_CHECKED_AT = "checkedAt"
        private const val K_PUT_OFF = "putOff"
    }
}
