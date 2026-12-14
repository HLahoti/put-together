package com.example.puttogether.firebase

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase

/**
 * Points Firebase at the local emulators (`firebase emulators:start --only
 * database,auth`), for testing rooms without a real project. Debug builds
 * only: call before anything else touches Firebase.
 */
object FirebaseEmulator {
    const val PROJECT_ID = "demo-puttogether"

    /**
     * The emulator's database for the demo project. The emulator loads
     * database.rules.json only into this namespace, and the browser version
     * uses it too; pass it to RtdbOnlineClient so a google-services.json
     * (which names the real project's database) doesn't send rooms elsewhere.
     */
    fun databaseUrl(host: String, databasePort: Int = 9000) = "http://$host:$databasePort?ns=$PROJECT_ID-default-rtdb"

    fun connect(context: Context, host: String, databasePort: Int = 9000, authPort: Int = 9099) {
        if (FirebaseApp.getApps(context).isEmpty()) {
            val options = FirebaseOptions.Builder()
                .setProjectId(PROJECT_ID)
                .setApplicationId("1:000000000000:android:0000000000000000")
                .setApiKey("demo-api-key")
                .setDatabaseUrl(databaseUrl(host, databasePort))
                .build()
            FirebaseApp.initializeApp(context, options)
        }
        FirebaseDatabase.getInstance().useEmulator(host, databasePort)
        FirebaseAuth.getInstance().useEmulator(host, authPort)
    }
}
