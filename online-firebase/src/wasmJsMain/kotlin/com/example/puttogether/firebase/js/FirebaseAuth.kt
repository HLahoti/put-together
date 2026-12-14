@file:JsModule("firebase/auth")

package com.example.puttogether.firebase.js

import kotlin.js.Promise

external interface Auth : JsAny {
    val currentUser: User?

    /** Resolves once a signed-in user saved by an earlier visit has been restored. */
    fun authStateReady(): Promise<JsAny?>
}

external interface User : JsAny {
    val uid: String
}

external interface UserCredential : JsAny {
    val user: User
}

external fun getAuth(app: FirebaseApp): Auth

external fun signInAnonymously(auth: Auth): Promise<UserCredential>

external fun connectAuthEmulator(auth: Auth, url: String, options: JsAny?)
