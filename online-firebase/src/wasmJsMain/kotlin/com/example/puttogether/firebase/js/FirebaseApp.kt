@file:JsModule("firebase/app")

package com.example.puttogether.firebase.js

// Hand-written bindings for the few Firebase JS SDK calls this module makes.

external interface FirebaseApp : JsAny

external fun initializeApp(options: JsAny, name: String): FirebaseApp
