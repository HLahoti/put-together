// The only module that imports Firebase. Everything else talks to it through
// the interfaces in :core (com.example.puttogether.core.online).
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.example.puttogether.firebase"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 24
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":core"))

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.database)
    implementation(libs.kotlinx.coroutines.play.services)

    testImplementation(libs.junit)
}
