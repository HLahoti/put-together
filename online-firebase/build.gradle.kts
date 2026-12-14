import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

// The only module that imports Firebase. Everything else talks to it through
// the interfaces in :core (com.example.puttogether.core.online).
//
//   commonMain   the database layout and wire format, shared by both clients
//   androidMain  the Firebase Android SDK
//   wasmJsMain   the Firebase JS SDK, for the browser
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
}

kotlin {
    android {
        namespace = "com.example.puttogether.firebase"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 24
        withHostTest {}   // runs commonTest on the JVM too, so both platforms check RtdbWire
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    sourceSets.named("wasmJsMain") {
        // js(), JsAny and friends: stable enough for this, and only used here.
        languageSettings.optIn("kotlin.js.ExperimentalWasmJsInterop")
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
            implementation(libs.kotlinx.serialization.json)
        }
        androidMain.dependencies {
            implementation(project.dependencies.platform(libs.firebase.bom))
            implementation(libs.firebase.auth)
            implementation(libs.firebase.database)
            implementation(libs.kotlinx.coroutines.play.services)
        }
        wasmJsMain.dependencies {
            implementation(npm("firebase", libs.versions.firebaseJs.get()))
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
