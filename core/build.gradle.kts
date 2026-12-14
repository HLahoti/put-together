import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin: no Android, no Firebase. Everything every device must compute
// identically (piece shapes, the board reducer) lives here, plus the
// backend-neutral online interfaces.
//
// Multiplatform: the Android app uses the JVM build, browsers the Wasm build.
// commonTest runs on both, so the frozen-geometry test proves that a browser
// cuts exactly the same pieces as a phone.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        // Tests run in Node (V8). The web spike page repeats the frozen-geometry
        // check in each real browser engine.
        nodejs()
    }

    sourceSets.named("wasmJsMain") {
        // js(), JsAny and friends: stable enough for this, and only used here.
        languageSettings.optIn("kotlin.js.ExperimentalWasmJsInterop")
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
