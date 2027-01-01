plugins {
    // AGP 9 compiles Kotlin itself, so the kotlin.android plugin is gone;
    // serialization still needs its own compiler plugin.
    id("com.android.library") version "9.3.1"
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.20"
    // The picker is Compose. Pinned to the same Kotlin the serialization
    // plugin uses, because the Compose compiler is tied to the compiler it
    // runs inside and a mismatch fails the build rather than degrading.
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20"
}

android {
    namespace = "com.reclack.walletkit"
    compileSdk = 36

    defaultConfig {
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The engine client is plain Kotlin, so its tests run on the JVM without
    // Robolectric. Only the keystore-backed session store needs a device.
    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    publishing {
        singleVariant("release") { withSourcesJar() }
    }
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:5.1.0")
    implementation("androidx.security:security-crypto:1.1.0")
    // Custom Tabs: the checkout opens over the app rather than
    // throwing the person out to a browser task.
    implementation("androidx.browser:browser:1.8.0")

    // The wallet picker. api rather than implementation for the BOM and the
    // runtime, because a host app composing WalletPicker into its own tree
    // needs the same Compose on both sides.
    //
    // Not the newest BOM: from 1.12, Compose demands compileSdk 37 of
    // everything that depends on it. An SDK that forces every app taking it
    // onto a brand new compileSdk for the sake of one sheet is an SDK people
    // pin to the previous version of. 2026.06.01 is the last BOM whose
    // Compose asks for 35, which this library's 36 satisfies. Raise both
    // together when the apps are ready, not for the picker's sake.
    val composeBom = platform("androidx.compose:compose-bom:2026.06.01")
    api(composeBom)
    androidTestImplementation(composeBom)
    api("androidx.compose.ui:ui")
    api("androidx.compose.runtime:runtime")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    // Previews only; the tooling artifact itself is not shipped.
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.compose.ui:ui-tooling-preview")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:5.1.0")
}
