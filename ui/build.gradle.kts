import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

// The UI shared by the Android app and the browser version: every screen
// (home, new puzzle, play, settings, lobby, room), the puzzle library, glass
// and theme. What differs per platform comes
// in through small interfaces (BoardPainters, PictureCodec, Photo, BlobStore,
// KeyValueStore, Haptics, RoomSharing) chosen in each platform's container, plus the
// expect/actual functions in com.example.puttogether.platform.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "com.example.puttogether.ui"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 24
        withHostTest {}   // runs commonTest on the JVM
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            // Shared tests run on the JVM (withHostTest above); browser tests would need a
            // bundled Skiko runtime this library module doesn't build.
            testTask { enabled = false }
        }
    }

    sourceSets.all {
        // Uuid for library ids, Clock for timestamps.
        languageSettings.optIn("kotlin.uuid.ExperimentalUuidApi")
        languageSettings.optIn("kotlin.time.ExperimentalTime")
    }

    sourceSets.named("wasmJsMain") {
        // js(), JsAny and friends: stable enough for this, and only used here.
        languageSettings.optIn("kotlin.js.ExperimentalWasmJsInterop")
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
            api(libs.jetbrains.compose.runtime)
            api(libs.jetbrains.compose.foundation)
            api(libs.jetbrains.compose.ui)
            api(libs.jetbrains.compose.material3)
            api(libs.jetbrains.compose.material.icons.extended)
            api(libs.jetbrains.lifecycle.viewmodel.compose)
            api(libs.jetbrains.lifecycle.runtime.compose)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.backdrop)
            implementation(libs.kyant.shapes)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
        }
    }
}

// Goes with the disabled browser test task above: nothing here needs a Skiko test runtime.
tasks.matching { it.name == "checkComposeUiTestConfigurationForWasmJs" }.configureEach { enabled = false }
