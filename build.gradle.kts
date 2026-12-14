// Top-level build file. Modules:
//   :core             pure Kotlin: cut generation, board model, snapping, sessions, online interfaces
//   :online-firebase  Android library: the only module that imports Firebase
//   :app              Android app: Compose UI, rendering, photos, storage, haptics, AppContainer
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.google.services) apply false
}
