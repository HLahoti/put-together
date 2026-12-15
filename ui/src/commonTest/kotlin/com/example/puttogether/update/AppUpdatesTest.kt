package com.example.puttogether.update

import com.example.puttogether.data.KeyValueStore
import com.example.puttogether.data.UserSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppVersionsTest {
    @Test
    fun comparesNumbersNotText() {
        assertTrue(AppVersions.isNewer("v1.2", "1.1"))
        assertTrue(AppVersions.isNewer("1.10", "1.9"))
        assertTrue(AppVersions.isNewer("2.0", "1.99.9"))
        assertTrue(AppVersions.isNewer("1.2.1", "1.2"))
        assertFalse(AppVersions.isNewer("1.2", "1.2.0"))
        assertFalse(AppVersions.isNewer("v1.1", "1.1"))
        assertFalse(AppVersions.isNewer("1.0", "1.1"))
        assertFalse(AppVersions.isNewer("latest", "1.1"))
        assertFalse(AppVersions.isNewer("1.2", "debug"))
        assertEquals(listOf(1, 3), AppVersions.parts("v1.3-beta"))
    }
}

class GitHubReleasesTest {
    private fun body(tag: String = "v1.2", asset: String = "PutTogether.apk", draft: Boolean = false, pre: Boolean = false) = """
        {"tag_name":"$tag","name":"Put Together 1.2","draft":$draft,"prerelease":$pre,
         "html_url":"https://github.com/o/r/releases/tag/$tag","body":"### New",
         "assets":[{"name":"notes.txt","browser_download_url":"https://x/notes.txt"},
                   {"name":"$asset","browser_download_url":"https://github.com/o/r/releases/download/$tag/$asset","size":123}]}
    """.trimIndent()

    @Test
    fun readsTheVersionPageAndApk() {
        val r = GitHubReleases.parse(body(), "PutTogether.apk")
        assertEquals(Release("1.2", "https://github.com/o/r/releases/tag/v1.2", "https://github.com/o/r/releases/download/v1.2/PutTogether.apk"), r)
    }

    @Test
    fun skipsWhatPlayersCantInstall() {
        assertNull(GitHubReleases.parse(body(asset = "Other.apk"), "PutTogether.apk"), "no APK attached")
        assertNull(GitHubReleases.parse(body(draft = true), "PutTogether.apk"))
        assertNull(GitHubReleases.parse(body(pre = true), "PutTogether.apk"))
        assertNull(GitHubReleases.parse(body(tag = "nightly"), "PutTogether.apk"))
        assertNull(GitHubReleases.parse("""{"message":"API rate limit exceeded"}""", "PutTogether.apk"))
        assertNull(GitHubReleases.parse("<html>", "PutTogether.apk"))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateCheckerTest {
    private class MapStore : KeyValueStore {
        val map = HashMap<String, String>()
        override fun getBoolean(key: String, default: Boolean) = map[key]?.toBoolean() ?: default
        override fun getFloat(key: String, default: Float) = map[key]?.toFloat() ?: default
        override fun getString(key: String) = map[key]
        override fun putBoolean(key: String, value: Boolean) { map[key] = value.toString() }
        override fun putFloat(key: String, value: Float) { map[key] = value.toString() }
        override fun putString(key: String, value: String) { map[key] = value }
    }

    private class FakeFeed(var release: Release?) : ReleaseFeed {
        var calls = 0
        override suspend fun latest(): Release { calls++; return release ?: throw RuntimeException("offline") }
    }

    private fun rel(v: String) = Release(v, "https://page/$v", "https://apk/$v")
    private val hour = 60 * 60 * 1000L

    private fun checker(scope: CoroutineScope, feed: ReleaseFeed, store: KeyValueStore, settings: UserSettings, clock: () -> Long, current: String = "1.1") =
        UpdateChecker(current, feed, settings, store, scope, clock)

    @Test
    fun offersANewerVersionAndRemembersItAcrossLaunches() = runTest(UnconfinedTestDispatcher()) {
        val store = MapStore(); val settings = UserSettings(MapStore()); var t = 100 * hour
        val feed = FakeFeed(rel("1.2"))
        val c = checker(backgroundScope, feed, store, settings, { t })
        c.checkIfDue()
        assertEquals(rel("1.2"), c.available.value)
        assertEquals(rel("1.2"), c.offer.value)

        // Next launch, an hour later: no new request, the answer is remembered.
        t += hour
        val again = checker(backgroundScope, feed, store, settings, { t })
        again.checkIfDue()
        assertEquals(1, feed.calls)
        assertEquals(rel("1.2"), again.offer.value)

        // Six hours on, it asks again.
        t += 6 * hour
        again.checkIfDue()
        assertEquals(2, feed.calls)
    }

    @Test
    fun nothingToOfferWhenUpToDateOrAfterUpdating() = runTest(UnconfinedTestDispatcher()) {
        val store = MapStore(); val settings = UserSettings(MapStore())
        val c = checker(backgroundScope, FakeFeed(rel("1.1")), store, settings, { 0L })
        c.checkIfDue()
        assertNull(c.available.value)
        assertEquals(UpdateChecker.Status.DONE, c.status.value)

        // Cached 1.2 from before, but this is 1.2 now.
        store.putString("latestVersion", "1.2"); store.putString("latestPage", "p"); store.putString("latestApk", "a")
        assertNull(checker(backgroundScope, FakeFeed(null), store, settings, { 0L }, current = "1.2").offer.value)
    }

    @Test
    fun laterHidesThatVersionButNotTheNextOne() = runTest(UnconfinedTestDispatcher()) {
        val store = MapStore(); val settings = UserSettings(MapStore()); var t = 0L
        val feed = FakeFeed(rel("1.2"))
        val c = checker(backgroundScope, feed, store, settings, { t })
        c.checkIfDue()
        c.later(rel("1.2"))
        assertNull(c.offer.value)
        assertEquals(rel("1.2"), c.available.value, "Settings still shows it")
        assertNull(checker(backgroundScope, feed, store, settings, { t }).offer.value, "put off across launches")

        feed.release = rel("1.3"); t += 7 * hour
        c.checkIfDue()
        assertEquals(rel("1.3"), c.offer.value)
    }

    @Test
    fun offAndOfflineStayQuiet() = runTest(UnconfinedTestDispatcher()) {
        val settings = UserSettings(MapStore())
        settings.setCheckForUpdates(false)
        val feed = FakeFeed(rel("1.2"))
        val c = checker(backgroundScope, feed, MapStore(), settings, { 0L })
        c.checkIfDue()
        assertEquals(0, feed.calls, "no automatic check when it's off")
        c.checkNow()
        assertEquals(1, feed.calls, "Check now still works")
        assertNull(c.offer.value, "and the home screen stays quiet")

        val offline = FakeFeed(null)
        val store = MapStore()
        val d = checker(backgroundScope, offline, store, UserSettings(MapStore()), { 0L })
        d.checkIfDue()
        assertEquals(UpdateChecker.Status.FAILED, d.status.value)
        d.checkIfDue()
        assertEquals(2, offline.calls, "a failed check doesn't count, so it tries again")
    }

    @Test
    fun startedHidesItForThisRunOnly() = runTest(UnconfinedTestDispatcher()) {
        val store = MapStore(); val settings = UserSettings(MapStore())
        val c = checker(backgroundScope, FakeFeed(rel("1.2")), store, settings, { 0L })
        c.checkIfDue()
        c.started(rel("1.2"))
        assertNull(c.offer.value)
        assertEquals(rel("1.2"), checker(backgroundScope, FakeFeed(null), store, settings, { 0L }).offer.value)
    }
}
