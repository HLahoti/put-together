import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    // Applied only when app/google-services.json exists, so the app still
    // builds and solo play works without a Firebase project; Together shows
    // a "not set up" message instead.
    alias(libs.plugins.google.services) apply false
}

if (project.file("google-services.json").exists()) {
    apply(plugin = libs.plugins.google.services.get().pluginId)
}

// Release signing comes from keystore.properties at the repo root (gitignored).
// Without it, release builds fall back to the debug key, so a fresh clone still
// produces an installable APK.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) FileInputStream(f).use { load(it) }
}

android {
    namespace = "com.example.puttogether"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // Must match the Android app registered in the Firebase console.
        applicationId = "com.harshlahoti.puttogether"
        minSdk = 24
        targetSdk = 37
        versionCode = 7
        versionName = "1.6"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // The website whose room links (/r/CODE) open in the app: the host of
        // AppConfig.Online.WEB_URL. It must serve .well-known/assetlinks.json with
        // this app's signing certificate (web/src/wasmJsMain/resources/).
        manifestPlaceholders["webHost"] = "puttogether.pages.dev"

        // Debug only: build with -PfirebaseEmulatorHost=10.0.2.2 to use the local
        // Firebase emulators instead of a real project (see SETUP.md).
        val emulatorHost = (project.findProperty("firebaseEmulatorHost") as String?).orEmpty()
        buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"$emulatorHost\"")
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"\"")
            // Full R8 shrinking. kotlinx.serialization, Navigation and Firebase
            // ship their own keep rules. (Limiting it with packageScope broke class
            // access in coroutines at startup.) Test release builds before publishing.
            optimization {
                enable = true
            }
            signingConfig = signingConfigs.findByName("release")
                ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    // Sound effects (shared with the browser version): assets/sounds/…, stored
    // uncompressed so SoundPool can read them straight from the APK.
    sourceSets.getByName("main").assets.srcDir(rootProject.file("shared-assets"))
    androidResources {
        noCompress += "ogg"
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":ui"))
    implementation(project(":online-firebase"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.exifinterface)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.backdrop)
    implementation(libs.kyant.shapes)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
