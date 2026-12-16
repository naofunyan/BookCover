import com.android.build.api.variant.BuildConfigField
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import java.io.File
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val debugSentryDsn = (
    System.getenv("SENTRY_DSN_DEBUG")
        ?: (project.findProperty("SENTRY_DSN_DEBUG") as? String)
        ?: localProps.getProperty("SENTRY_DSN_DEBUG")
        ?: ""
).trim().replace("\"", "\\\"")
val releaseSentryDsn = (
    System.getenv("SENTRY_DSN")
        ?: (project.findProperty("SENTRY_DSN") as? String)
        ?: ""
).trim().replace("\"", "\\\"")

android {
    namespace = "com.naofunyan.bookcover"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.naofunyan.bookcover"
        minSdk = 29
        // Intentionally pinned to Android 16 (API 36) to meet Google Play's August 2026 targetSdk requirement
        //noinspection OldTargetApi
        targetSdk = 36
        versionCode = 13
        versionName = "1.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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

    dependenciesInfo {
        // Disables Google-encrypted dependency metadata in APKs/AABs (required for F-Droid & reproducible builds)
        includeInApk = false
        includeInBundle = false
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
            all { test ->
                val robolectricRepoUrl = System.getenv("ROBOLECTRIC_DEPENDENCY_REPO_URL")
                    ?: System.getProperty("robolectric.dependency.repo.url")
                if (!robolectricRepoUrl.isNullOrBlank()) {
                    test.systemProperty("robolectric.dependency.repo.url", robolectricRepoUrl)
                }
                val robolectricRepoId = System.getenv("ROBOLECTRIC_DEPENDENCY_REPO_ID")
                    ?: System.getProperty("robolectric.dependency.repo.id")
                if (!robolectricRepoId.isNullOrBlank()) {
                    test.systemProperty("robolectric.dependency.repo.id", robolectricRepoId)
                }
            }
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

configurations.configureEach {
    val isAppClasspath = name.endsWith("CompileClasspath") || name.endsWith("RuntimeClasspath")
    if (isCanBeResolved && isAppClasspath && !name.startsWith("_internal") && !name.contains("Lint", ignoreCase = true)) {
        resolutionStrategy.activateDependencyLocking()
    }
}

androidComponents {
    onVariants { variant ->
        val dsn = when {
            variant.flavorName == "fdroid" -> ""
            variant.buildType == "release" -> releaseSentryDsn
            else -> debugSentryDsn
        }
        variant.buildConfigFields?.put(
            "SENTRY_DSN",
            BuildConfigField("String", "\"$dsn\"", "Flavor and build-type scoped Sentry DSN")
        )
    }
}

tasks.register("verifyShippedLicenses") {
    group = "verification"
    description = "Verifies all shipped release runtime dependencies across flavors carry GPL-3.0-compatible OSI licenses."

    val gradleUserHome = gradle.gradleUserHomeDir
    val releaseFlavorConfigs = listOf(
        "github" to configurations.named("githubReleaseRuntimeClasspath"),
        "play" to configurations.named("playReleaseRuntimeClasspath"),
        "fdroid" to configurations.named("fdroidReleaseRuntimeClasspath")
    )

    doLast {
        val approvedLicenseKeywords = listOf(
            "apache",
            "mit",
            "bsd",
            "isc",
            "eclipse public license",
            "epl-2.0",
            "public domain",
            "cc0",
            "unicode",
            "bouncy castle"
        )
        val vettedMetadataOnlyPrefixes = listOf(
            "androidx.",
            "org.jetbrains.kotlin",
            "org.jetbrains.kotlinx",
            "org.jetbrains:annotations",
            "com.google.guava:listenablefuture",
            "io.sentry:"
        )
        val xmlFactory = DocumentBuilderFactory.newInstance().apply {
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }

        fun extractPomLicenses(group: String, module: String, version: String): List<String> {
            val verDir = File(gradleUserHome, "caches/modules-2/files-2.1/$group/$module/$version")
            if (!verDir.isDirectory) return emptyList()
            val pomFile = verDir.walkTopDown().firstOrNull { it.isFile && it.name.endsWith(".pom") } ?: return emptyList()
            return runCatching {
                val doc = xmlFactory.newDocumentBuilder().parse(pomFile)
                val licensesNodes = doc.getElementsByTagName("licenses")
                val names = mutableListOf<String>()
                if (licensesNodes.length > 0) {
                    val licenseChildren = (licensesNodes.item(0) as? org.w3c.dom.Element)?.getElementsByTagName("license")
                    if (licenseChildren != null) {
                        for (i in 0 until licenseChildren.length) {
                            val el = licenseChildren.item(i) as? org.w3c.dom.Element ?: continue
                            val nameEl = el.getElementsByTagName("name").item(0)
                            val name = nameEl?.textContent?.trim().orEmpty()
                            if (name.isNotEmpty()) names.add(name)
                        }
                    }
                }
                names
            }.getOrDefault(emptyList())
        }

        for ((flavor, configProvider) in releaseFlavorConfigs) {
            val resolved = configProvider.get().incoming.resolutionResult.allComponents
            val moduleIds = resolved.mapNotNull { it.id as? ModuleComponentIdentifier }.distinctBy { it.displayName }
            if (moduleIds.isEmpty()) {
                throw GradleException("No resolved runtime dependencies found for $flavor release classpath")
            }

            val violations = mutableListOf<String>()
            for (id in moduleIds) {
                if (flavor == "fdroid" && id.group.startsWith("io.sentry")) {
                    violations.add("${id.displayName}: Sentry must NOT be shipped in fdroid flavor")
                    continue
                }
                val licenses = extractPomLicenses(id.group, id.module, id.version)
                if (licenses.isNotEmpty()) {
                    val hasApproved = licenses.any { lic ->
                        val lower = lic.lowercase()
                        approvedLicenseKeywords.any { kw -> lower.contains(kw) }
                    }
                    if (!hasApproved) {
                        violations.add("${id.displayName}: unapproved license(s) $licenses")
                    }
                } else {
                    val coord = "${id.group}:${id.module}"
                    val isVetted = vettedMetadataOnlyPrefixes.any { prefix ->
                        id.group.startsWith(prefix) || coord.startsWith(prefix)
                    }
                    if (!isVetted) {
                        violations.add("${id.displayName}: missing POM license metadata and not in vetted allowlist")
                    }
                }
            }
            if (violations.isNotEmpty()) {
                throw GradleException(
                    "Shipped license verification failed for '$flavor' release:\n" +
                        violations.joinToString("\n") { " - $it" }
                )
            }
            println("verifyShippedLicenses [$flavor]: verified ${moduleIds.size} runtime dependencies (0 violations).")
        }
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

    constraints {
        testImplementation("com.google.guava:guava:33.8.0-jre") {
            because("Mitigates CVE-2026-102554 (HIGH) in transitive unit-test Guava dependency")
        }
    }

    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core.ktx)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
