package com.example.puttogether

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.puttogether.ui.AppRoot
import com.example.puttogether.ui.together.RoomInvite
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    /** A room code from a tapped room link, until the app has opened it. */
    private val roomLink = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val container = (application as PutTogetherApp).container
        // Only a fresh start: after rotation or process death the link was already handled.
        if (savedInstanceState == null) takeRoomLink(intent)
        setContent { AppRoot(container, roomLink, onRoomLinkHandled = { roomLink.value = null }) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeRoomLink(intent)
    }

    private fun takeRoomLink(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        RoomInvite.codeFromLink(intent.dataString ?: return)?.let { roomLink.value = it }
    }
}
