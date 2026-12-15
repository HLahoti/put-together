package com.example.puttogether.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * The newest release from GitHub's API ([url], AppConfig.Online.LATEST_RELEASE_API).
 * Sends nothing about the player: a plain GET with a generic User-Agent, which GitHub requires.
 */
class HttpReleaseFeed(private val url: String, private val apkName: String) : ReleaseFeed {
    override suspend fun latest(): Release = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "PutTogether-Android")
            if (c.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${c.responseCode}")
            val body = c.inputStream.bufferedReader().use { it.readText() }
            GitHubReleases.parse(body, apkName) ?: throw IOException("No installable release")
        } finally {
            c.disconnect()
        }
    }
}
