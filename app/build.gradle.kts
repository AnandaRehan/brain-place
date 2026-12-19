import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.devtools.ksp)
}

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
    namespace = "com.ehan.brainplace"
    compileSdk = 37
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.ehan.brainplace"
        // kmpai's llama.cpp library ships a manifest with minSdk 26.
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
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

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    bundle {
        language {
            // All UI locales ship in the base APK so the in-app language switch
            // works without Play Core language splits.
            enableSplit = false
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)

    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kmpai.llm)
    implementation(libs.litertlm.android)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
