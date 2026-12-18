import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

// Release signing can come from environment variables (CI), Gradle properties
// (~/.gradle/gradle.properties), or the git-ignored local.properties file:
//   RELEASE_STORE_FILE, RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD
// Set all four or none.
val localProperties = Properties().apply {
    val localFile = rootProject.file("local.properties")
    if (localFile.exists()) {
        localFile.inputStream().use(::load)
    }
}

fun readSecret(key: String): String? = sequenceOf(
    providers.environmentVariable(key).orNull,
    providers.gradleProperty(key).orNull,
    localProperties.getProperty(key),
).firstOrNull { !it.isNullOrBlank() }
    ?.trim()
    ?.removeSurrounding("\"")
    ?.removeSurrounding("'")
    ?.takeIf { it.isNotBlank() }

val signingKeys = listOf(
    "RELEASE_STORE_FILE",
    "RELEASE_STORE_PASSWORD",
    "RELEASE_KEY_ALIAS",
    "RELEASE_KEY_PASSWORD",
)

val releaseSigning: Map<String, String> = signingKeys.mapNotNull { key ->
    readSecret(key)?.let { key to it }
}.toMap()
val releaseSigningComplete = releaseSigning.size == signingKeys.size

// Only tasks that actually package a release need signing. Unit tests, lint and
// compilation for the release variant must keep working without a keystore.
// Match by prefix + "Release" so flavored tasks (e.g. assembleProdRelease) work too.
val releasePackagingPrefixes =
    Regex("^(assemble|bundle|package|install|publish|sign)", RegexOption.IGNORE_CASE)
val requestedTasks = gradle.startParameter.taskNames.map { it.substringAfterLast(':') }
val requiresReleaseSigning = requestedTasks.any { task ->
    task.contains("Release", ignoreCase = true) && releasePackagingPrefixes.containsMatchIn(task)
}

// Android Studio's "Generate Signed Bundle / APK" wizard injects its own signing
// configuration, so do not block it when RELEASE_* is not configured.
val hasInjectedSigning = providers.gradleProperty("android.injected.signing.store.file").isPresent

if (!hasInjectedSigning) {
    val missingKeys = signingKeys - releaseSigning.keys
    if (releaseSigning.isNotEmpty() && missingKeys.isNotEmpty()) {
        val message = "Incomplete release signing config. Missing: $missingKeys"
        if (requiresReleaseSigning) {
            error("$message. Configure all four RELEASE_* values (see local.properties.example).")
        } else {
            logger.warn("$message (ignored for this build)")
        }
    }
    if (requiresReleaseSigning && releaseSigning.isEmpty()) {
        error(
            "Release signing is not configured. Set ${signingKeys.joinToString()} as environment " +
                "variables, Gradle properties, or entries in local.properties. " +
                "See local.properties.example.",
        )
    }
}

android {
    namespace = "com.example.template"
    // Compose 1.12.x (BOM 2026.09.00) requires compileSdk 37.
    // targetSdk stays at 36, so runtime behavior is unchanged.
    compileSdk = 37

    defaultConfig {
        applicationId = "com.example.template"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseSigningComplete) {
            create("release") {
                // Also resolve relative paths against the repository root.
                storeFile = rootProject.file(releaseSigning.getValue("RELEASE_STORE_FILE"))
                storePassword = releaseSigning.getValue("RELEASE_STORE_PASSWORD")
                keyAlias = releaseSigning.getValue("RELEASE_KEY_ALIAS")
                keyPassword = releaseSigning.getValue("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            if (!providers.gradleProperty("noDebugSuffix").isPresent) {
                applicationIdSuffix = ".debug"
                versionNameSuffix = "-debug"
                // Launcher label override lives in app/src/debug/res/values/strings.xml.
            }
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // Robolectric needs the merged manifest and resources.
            isIncludeAndroidResources = true
            all {
                // Robolectric downloads its android-all jars itself at test runtime,
                // outside Gradle's repositories. Maven Central rate-limits bursty CI
                // downloads with HTTP 429, so use Google's mirror of Maven Central.
                it.systemProperty(
                    "robolectric.dependency.repo.url",
                    "https://maven-central.storage-download.googleapis.com/maven2",
                )
                it.systemProperty("robolectric.dependency.repo.id", "mavenCentralMirror")
            }
        }
    }
}

roborazzi {
    // Screenshots are written here instead of build/outputs/roborazzi.
    // CI verifies them with `verifyRoborazziDebug`; update them with `recordRoborazziDebug`.
    outputDir.set(file("src/test/screenshots"))
}

tasks.withType<Test>().configureEach {
    // Gradle's default 512 MB test heap is tight for Robolectric + Compose.
    maxHeapSize = "2g"
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)

    // implementation(libs.androidx.compose.material.icons.core)
    // implementation(libs.androidx.compose.material.icons.extended)

    // implementation(libs.androidx.media3.ui)
    // implementation(libs.androidx.media3.ui.compose)
    // implementation(libs.androidx.media3.ui.compose.material3)
    // implementation(libs.androidx.media3.exoplayer)

    debugImplementation(libs.androidx.compose.ui.tooling)
    // Registers ComponentActivity in the manifest so Compose tests can launch it.
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.runner)
}
