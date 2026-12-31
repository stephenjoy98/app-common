// The shared Android library used by every app by @stephenjoy98 (theme, settings tiles, About parts, apps list,
// icons). Plugin versions come from the root project: app-common's own when built alone, the app's when included.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Whether app-common is built by itself, not as part of an app. Tests that need Robolectric are in src/testAlone and only run then: its
// libraries are large, and Maven Central refuses (429) machines that ask often, which failed apps' builds for a test they don't need.
val alone = rootDir == projectDir.parentFile

android {
    namespace = "io.github.stephenjoy98.common"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // Compose's runtime traces what it does; in unit tests that Android call may do nothing.
    testOptions {
        unitTests.isReturnDefaultValues = true
        // Robolectric draws real pages in PredictiveBackPagesTest.
        unitTests.isIncludeAndroidResources = alone
        // It downloads a whole Android for that, by itself: from Google's copy of Maven Central, as the real one refuses machines that ask often.
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.id", "google-maven-central")
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        }
    }
    if (alone) sourceSets.getByName("test").java.srcDir("src/testAlone/java")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.09.01")
    api(composeBom)
    api("androidx.compose.ui:ui")
    api("androidx.compose.foundation:foundation")
    api("androidx.compose.material3:material3")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // Which way up a photo is (pictures/Photos.kt).
    implementation("androidx.exifinterface:exifinterface:1.4.1")
    // The haptics engine (haptics/): vibration patterns with fallbacks for every phone. 0.2.2 is the last release
    // built with the apps' Kotlin 2.2.21; 0.3 needs Kotlin 2.3, 0.4 Kotlin 2.4 and Compose 1.12.
    implementation("top.ltfan.multihaptic:multihaptic-core:0.2.2")
    testImplementation("junit:junit:4.13.2")
    if (alone) {
        testImplementation("org.robolectric:robolectric:4.16")
        testImplementation(composeBom)
        testImplementation("androidx.compose.ui:ui-test-junit4")
        // Its manifest has the empty activity the pages are shown in.
        testImplementation("androidx.compose.ui:ui-test-manifest")
    }
}
