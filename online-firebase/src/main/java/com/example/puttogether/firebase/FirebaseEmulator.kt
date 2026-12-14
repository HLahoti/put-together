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

    fun connect(context: Context, host: String, databasePort: Int = 9000, authPort: Int = 9099) {
        if (FirebaseApp.getApps(context).isEmpty()) {
            val options = FirebaseOptions.Builder()
                .setProjectId(PROJECT_ID)
                .setApplicationId("1:000000000000:android:0000000000000000")
                .setApiKey("demo-api-key")
                // The emulator loads database.rules.json into the project's default namespace.
                .setDatabaseUrl("http://$host:$databasePort?ns=$PROJECT_ID-default-rtdb")
                .build()
            FirebaseApp.initializeApp(context, options)
        }
        FirebaseDatabase.getInstance().useEmulator(host, databasePort)
        FirebaseAuth.getInstance().useEmulator(host, authPort)
    }
}
