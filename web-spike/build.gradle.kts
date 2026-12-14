import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

// Throwaway browser test of option A (Compose Multiplatform on Wasm): does the
// shared :core engine plus a Skia sprite renderer give a usable jigsaw board in
// a browser? See README.md. Not part of the app; delete once decided.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.jetbrains.compose)
}

kotlin {
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName.set("spike")
        browser {
            commonWebpackConfig {
                outputFileName = "spike.js"
            }
        }
        binaries.executable()
    }

    sourceSets {
        wasmJsMain.dependencies {
            implementation(project(":core"))
            implementation(libs.jetbrains.compose.runtime)
            implementation(libs.jetbrains.compose.foundation)
            implementation(libs.jetbrains.compose.ui)
        }
    }
}
