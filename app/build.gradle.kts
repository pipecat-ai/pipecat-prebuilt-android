import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.jetbrains.kotlin.android)
    alias(libs.plugins.jetbrains.kotlin.compose)
}

android {
    namespace = "ai.pipecat.prebuilt"
    compileSdk = 35

    defaultConfig {
        applicationId = "ai.pipecat.prebuilt"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.pipecat.client)
    implementation(libs.pipecat.daily.transport)
    implementation(libs.pipecat.small.webrtc.transport)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.play.services.base)
    implementation(libs.play.services.code.scanner)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// The SDK and transports depend on androidx.core 1.17, whose metadata asks for AGP 8.9.1 and
// compileSdk 36. The app shares the SDK's AGP 8.5.2 when it builds against a local checkout, since
// a composite build allows one AGP version, so the check is skipped.
tasks.matching { it.name.endsWith("AarMetadata") }.configureEach {
    enabled = false
}
