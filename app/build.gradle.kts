plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Signing comes from environment variables only. No key or password belongs in this repository.
val keystorePath: String? = System.getenv("HEYP_KEYSTORE_FILE")?.takeIf { file(it).exists() }

android {
    namespace = "ke.co.converters.heycca"
    compileSdk = 36
    defaultConfig {
        applicationId = "ke.co.converters.heycca"
        minSdk = 29
        targetSdk = 36
        versionCode = 17
        versionName = "1.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            // The Redmi Note 13 Pro is arm64. The emulator tests add x86_64 with -PemulatorAbi.
            abiFilters += "arm64-v8a"
            if (project.hasProperty("emulatorAbi")) abiFilters += "x86_64"
        }
    }
    signingConfigs {
        if (keystorePath != null) create("personal") {
            storeFile = file(keystorePath)
            storePassword = System.getenv("HEYP_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("HEYP_KEY_ALIAS")
            keyPassword = System.getenv("HEYP_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("personal")
        }
        debug {
            signingConfigs.findByName("personal")?.let { signingConfig = it }
        }
    }
    // Device administration can make Google Play Protect block a downloaded APK, so it is opt-in.
    if (project.hasProperty("deviceOwner")) sourceSets.getByName("debug").manifest.srcFile("src/owner/AndroidManifest.xml")
    buildFeatures {
        compose = true
        aidl = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        // Compressed libraries keep the download small. Only the JNI bridge and runtime are used.
        resources.excludes += setOf("META-INF/versions/9/OSGI-INF/MANIFEST.MF", "org/bouncycastle/pqc/**", "org/bouncycastle/x509/*.properties")
        jniLibs.useLegacyPackaging = true
        jniLibs.excludes += setOf("**/libsherpa-onnx-c-api.so", "**/libsherpa-onnx-cxx-api.so")
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.12.1")
    implementation(platform("androidx.compose:compose-bom:2025.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.datastore:datastore-preferences:1.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    // Talks to this phone's own Wireless debugging. Apache 2.0.
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.87")
    implementation("com.github.k2-fsa.sherpa-onnx:sherpa-onnx:v2.0.4")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")

    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.12.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
