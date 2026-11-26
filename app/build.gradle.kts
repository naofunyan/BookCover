import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.booxcover.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.booxcover.app"
        minSdk = 29
        // Intentionally pinned to Android 16 (API 36) to meet Google Play's August 2026 targetSdk requirement
        //noinspection OldTargetApi
        targetSdk = 36
        versionCode = 10
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        val localProps = Properties().apply {
            val f = rootProject.file("local.properties")
            if (f.exists()) f.inputStream().use { load(it) }
        }
        val sentryDsn = (
            System.getenv("SENTRY_DSN")
                ?: (project.findProperty("SENTRY_DSN") as? String)
                ?: localProps.getProperty("SENTRY_DSN")
                ?: ""
        ).trim().replace("\"", "\\\"")
        buildConfigField("String", "SENTRY_DSN", "\"$sentryDsn\"")
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("github") {
            dimension = "distribution"
            isDefault = true
            buildConfigField("String", "FLAVOR_DISTRIBUTION", "\"github\"")
        }
        create("fdroid") {
            dimension = "distribution"
            buildConfigField("String", "FLAVOR_DISTRIBUTION", "\"fdroid\"")
            buildConfigField("String", "SENTRY_DSN", "\"\"")
        }
        create("play") {
            dimension = "distribution"
            buildConfigField("String", "FLAVOR_DISTRIBUTION", "\"play\"")
        }
    }

    sourceSets {
        named("github") {
            java.directories.add("src/sentry/java")
            kotlin.directories.add("src/sentry/java")
            java.directories.add("src/githubUpdater/java")
            kotlin.directories.add("src/githubUpdater/java")
        }
        named("play") {
            java.directories.add("src/sentry/java")
            kotlin.directories.add("src/sentry/java")
            java.directories.add("src/noUpdater/java")
            kotlin.directories.add("src/noUpdater/java")
        }
        named("fdroid") {
            java.directories.add("src/github/java")
            kotlin.directories.add("src/github/java")
            java.directories.add("src/noUpdater/java")
            kotlin.directories.add("src/noUpdater/java")
        }
        named("testGithub") {
            java.directories.add("src/testSentry/java")
            kotlin.directories.add("src/testSentry/java")
            java.directories.add("src/testDirectSync/java")
            kotlin.directories.add("src/testDirectSync/java")
            java.directories.add("src/testGithubUpdater/java")
            kotlin.directories.add("src/testGithubUpdater/java")
        }
        named("testFdroid") {
            java.directories.add("src/testDirectSync/java")
            kotlin.directories.add("src/testDirectSync/java")
        }
        named("testPlay") {
            java.directories.add("src/testSentry/java")
            kotlin.directories.add("src/testSentry/java")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    bundle {
        @Suppress("UnstableApiUsage")
        language {
            enableSplit = false
        }
    }

    val releaseKeystoreFile = (System.getenv("KEYSTORE_FILE") ?: (project.findProperty("KEYSTORE_FILE") as? String))
        ?.takeIf { it.isNotEmpty() }
        ?.let { file(it) }
        ?.takeIf { it.exists() }

    signingConfigs {
        create("release") {
            if (releaseKeystoreFile != null) {
                storeFile = releaseKeystoreFile
                storePassword = System.getenv("KEYSTORE_PASSWORD") ?: (project.findProperty("KEYSTORE_PASSWORD") as? String)
                keyAlias = System.getenv("KEY_ALIAS") ?: (project.findProperty("KEY_ALIAS") as? String)
                keyPassword = System.getenv("KEY_PASSWORD") ?: (project.findProperty("KEY_PASSWORD") as? String)
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (releaseKeystoreFile != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
        lintConfig = file("lint.xml")
        disable += setOf(
            "GradleDependency",
            "AndroidGradlePluginVersion",
            "NewerVersionAvailable"
        )
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.documentfile)
    implementation(libs.kotlinx.coroutines.android)

    "githubImplementation"(libs.sentry.android)
    "playImplementation"(libs.sentry.android)

    debugImplementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.tooling.preview)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core.ktx)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
