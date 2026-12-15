package com.example.puttogether.web

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.window.ComposeViewport
import com.example.puttogether.ui.theme.AppFonts
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    MainScope().launch {
        val fonts = try {
            loadFonts()
        } catch (e: Throwable) {
            showLoadingMessage("Couldn't load Put Together. Check your connection and reload the page.")
            return@launch
        }
        val container = WebContainer(fonts)
        hideLoadingMessage()
        ComposeViewport {
            WebApp(container)
            // After two drawn frames the app is up: from here, index.html stops turning errors into its startup-failure page.
            LaunchedEffect(Unit) {
                withFrameNanos { }
                withFrameNanos { }
                markStarted()
            }
        }
    }
}

/** The browser has no system fonts Skia can use, so the app brings Roboto (see resources/fonts). */
private suspend fun loadFonts(): AppFonts = kotlinx.coroutines.coroutineScope {
    fun font(file: String, weight: FontWeight) = async { Font("puttogether-$file", download("/fonts/$file"), weight) }
    val light = font("Roboto-Light.ttf", FontWeight.Light)
    val regular = font("Roboto-Regular.ttf", FontWeight.Normal)
    val medium = font("Roboto-Medium.ttf", FontWeight.Medium)
    val mono = font("RobotoMono-Medium.ttf", FontWeight.Medium)
    AppFonts(
        text = FontFamily(light.await(), regular.await(), medium.await()),
        code = FontFamily(mono.await()),
    )
}
