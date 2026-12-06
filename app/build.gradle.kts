import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Kept in local.properties so it never goes to git.
val reportEmail: String = Properties().also { p: Properties ->
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { p.load(it) }
}.getProperty("reportEmail", "")

// Optional sign-in (item 27): Firebase config from local.properties, never in git. Blank = the
// app builds and works, and the Account section says sign-in isn't set up.
val localProps: Properties = Properties().also { p -> rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { p.load(it) } }
fun local(key: String): String = localProps.getProperty(key, "")

android {
    namespace = "com.tsuyoku"
    // Gemma for the AI coach, downloaded by Play on demand (not in APKs).
    compileSdk = 36

    defaultConfig {
        // Where "Report" on an AI message sends it (Play's AI-generated content policy). Set
        // reportEmail in local.properties (not in git); blank opens the share sheet instead.
        buildConfigField("String", "REPORT_EMAIL", "\"$reportEmail\"")
        for (k in listOf("firebaseApiKey", "firebaseAppId", "firebaseProjectId", "googleWebClientId"))
            buildConfigField("String", k.uppercase(), "\"${local(k)}\"")
        applicationId = "com.brunocute.tsuyoku"
        minSdk = 26
        targetSdk = 35
        versionCode = 28
        // Versions: 1.1, 1.2, 1.3 ... per feature build; small fix builds add a part (1.5.1, 1.5.2);
        // a major overhaul moves to the next number (2.1). versionCode just counts up.
        versionName = "2.2.1"

        // Phones only: arm64 and 32-bit arm native code. `-Pemulator` adds x86/x86_64 for the
        // Android emulator on a PC; `-PphoneOnly` keeps just arm64 for the smallest USB install.
        ndk {
            abiFilters += when {
                project.hasProperty("emulator") -> listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
                project.hasProperty("phoneOnly") -> listOf("arm64-v8a")
                else -> listOf("arm64-v8a", "armeabi-v7a")
            }
        }

        // WeatherAPI.com key from local.properties (gitignored). Empty means "Weather not set up".
        val localProps = Properties().apply {
            rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
        }
        val weatherKey = localProps.getProperty("WEATHER_API_KEY", "").trim().filter { it.isLetterOrDigit() }
        buildConfigField("String", "WEATHER_API_KEY", "\"$weatherKey\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Release speed for USB testing: not debuggable (Compose runs much faster), debug-signed.
        create("fast") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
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
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(libs.androidx.health.connect)
    implementation(libs.androidx.work.runtime)
    // Activity Recognition Transition API (Phase 6 walk/run detection) only; runs use the platform GPS.
    implementation(libs.play.services.location)
    // Home screen widgets (Part B).
    implementation(libs.androidx.glance.appwidget)
    // Health Connect brings Guava at runtime; declaring the same version keeps CameraX's
    // ListenableFuture visible at compile time (otherwise an empty placeholder wins).
    implementation(libs.guava)
    // Installs the Compose libraries' baseline profiles on USB installs too (Play does this itself).
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    // Optional Google sign-in and cloud backup (item 27).
    implementation(platform("com.google.firebase:firebase-bom:33.16.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    // On-phone AI coach messages (Part 3): LiteRT-LM (Apache-2.0) runs Gemma 4 E2B or Qwen3 0.6B
    // downloaded on request. Fully local; no cloud AI, no keys.
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.19.1")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.camera.video)

    // Bundled models (fast + accurate): run fully on-device, no Play Services download.
    implementation(libs.mlkit.pose.detection)
    implementation(libs.mlkit.pose.detection.accurate)

    // Vector map for runs; tiles from OpenFreeMap (free, no API key).
    implementation(libs.maplibre.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
