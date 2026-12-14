package com.example.puttogether.spike

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport

@JsFun("() => { const m = document.getElementById('message'); if (m) m.remove(); }")
private external fun hideLoadingMessage()

/** Milliseconds since the browser started loading the page. */
@JsFun("() => performance.now()")
external fun msSinceNavigation(): Double

@JsFun("() => navigator.userAgent")
private external fun userAgent(): String

/** The page's query string, e.g. "?bench" to start the benchmark once loaded. */
@JsFun("() => location.search")
external fun pageQuery(): String

/** Exposes results as window.spikeReport, so scripted browser runs can read them. */
@JsFun("(json) => { window.spikeReport = JSON.parse(json); }")
external fun publishReport(json: String)

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val startup = msSinceNavigation().toInt()
    val agent = userAgent()
    hideLoadingMessage()
    ComposeViewport {
        SpikeApp(startup, agent)
    }
}
