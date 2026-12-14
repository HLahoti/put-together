package com.example.puttogether

import android.app.Application
import com.example.puttogether.firebase.FirebaseEmulator

class PutTogetherApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Debug builds made with -PfirebaseEmulatorHost=10.0.2.2 use the local emulators.
        if (BuildConfig.DEBUG && BuildConfig.FIREBASE_EMULATOR_HOST.isNotEmpty()) {
            FirebaseEmulator.connect(this, BuildConfig.FIREBASE_EMULATOR_HOST)
        }
        container = AppContainer(this)
    }
}
