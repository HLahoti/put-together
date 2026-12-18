package com.example.puttogether

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
import com.example.puttogether.ui.AppRoot
import com.example.puttogether.ui.SharedPicture
import com.example.puttogether.ui.together.RoomInvite
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    /** A room code from a tapped room link, until the app has opened it. */
    private val roomLink = MutableStateFlow<String?>(null)

    /** A picture shared from another app's share sheet, until the app has opened it. */
    private val sharedPicture = MutableStateFlow<SharedPicture?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val container = (application as PutTogetherApp).container
        // Only a fresh start: after rotation or process death the link was already handled.
        if (savedInstanceState == null) takeIntent(intent)
        setContent {
            AppRoot(
                container,
                roomLink, onRoomLinkHandled = { roomLink.value = null },
                sharedPicture, onSharedPictureHandled = { sharedPicture.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeIntent(intent)
    }

    private fun takeIntent(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_VIEW -> RoomInvite.codeFromLink(intent.dataString ?: return)?.let { roomLink.value = it }
            Intent.ACTION_SEND -> takeSharedPicture(intent)
        }
    }

    /**
     * The share sheet's "Solo puzzle" and "Puzzle together" entries are two
     * aliases of this activity (AndroidManifest.xml); the intent names the one
     * that was tapped. The read grant for the picture lasts while this activity
     * is alive, which covers making the puzzle: after that it's in the library.
     */
    private fun takeSharedPicture(intent: Intent) {
        if (intent.type?.startsWith("image/") != true) return
        val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) ?: return
        val together = intent.component?.className?.endsWith(".ShareTogether") == true
        sharedPicture.value = SharedPicture(uri.toString(), together)
    }
}
