import java.util.Properties

// Single source of truth for the version: version.properties (e.g. 1.0, 1.1, 1.2 ...).
val versionProps = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}
val appVersionName: String = versionProps.getProperty("VERSION_NAME", "1.0").trim()
val appVersionCode: Int = appVersionName.split(".").let { parts ->
    (parts.getOrNull(0)?.toIntOrNull() ?: 1) * 1000 + (parts.getOrNull(1)?.toIntOrNull() ?: 0)
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.ali.slidedeck"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ali.slidedeck"
        minSdk = 29
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        ndk { abiFilters += "arm64-v8a" }
    }

    // Fixed key committed to the repo so every release is signed the same way
    // and installs as an in-place update over the previous one.
    signingConfigs {
        create("slidedeck") {
            storeFile = file("slidedeck.keystore")
            storePassword = "slidedeck"
            keyAlias = "slidedeck"
            keyPassword = "slidedeck"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("slidedeck")
        }
        release {
            signingConfig = signingConfigs.getByName("slidedeck")
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures { compose = true }

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
}
