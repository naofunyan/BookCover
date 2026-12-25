package com.naofunyan.bookcover

import com.naofunyan.bookcover.telemetry.CrashReporter
import com.naofunyan.bookcover.updates.AppUpdateInstallerFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Automated flavor policy, store-compliance, and manifest-security guardrails for
 * github, fdroid, and play builds. Fails CI if an unapproved permission, exported
 * component, cleartext network config, or backup/telemetry regression is introduced.
 */
class FlavorComplianceTest {

    private val androidNs = "http://schemas.android.com/apk/res/android"

    private fun resolveAppSrcDir(): File {
        val candidates = listOf(
            File("src"),
            File("app/src")
        )
        return candidates.firstOrNull { File(it, "main/AndroidManifest.xml").isFile }
            ?: error("Could not locate app/src from working dir ${File(".").absolutePath}")
    }

    private fun parseXmlFile(file: File): Document {
        assertTrue("Missing XML file: ${file.absolutePath}", file.isFile)
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(file)
    }

    private fun parseManifest(flavor: String): Document =
        parseXmlFile(File(resolveAppSrcDir(), "$flavor/AndroidManifest.xml"))

    private fun Element.androidAttr(name: String): String =
        getAttributeNS(androidNs, name).ifBlank { getAttribute("android:$name") }

    private fun extractPermissions(doc: Document): Set<String> {
        val nodes = doc.getElementsByTagName("uses-permission")
        return (0 until nodes.length).mapNotNull { i ->
            val el = nodes.item(i) as? Element ?: return@mapNotNull null
            el.androidAttr("name").ifBlank { null }
        }.toSet()
    }

    private fun extractServiceNames(doc: Document): Set<String> {
        val nodes = doc.getElementsByTagName("service")
        return (0 until nodes.length).mapNotNull { i ->
            val el = nodes.item(i) as? Element ?: return@mapNotNull null
            el.androidAttr("name").ifBlank { null }
        }.toSet()
    }

    private fun extractExportedComponents(doc: Document): Set<String> {
        val exported = mutableSetOf<String>()
        val appEl = doc.getElementsByTagName("application").item(0) as? Element ?: return exported
        for (tag in listOf("activity", "activity-alias", "service", "receiver", "provider")) {
            val nodes = appEl.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as? Element ?: continue
                val name = el.androidAttr("name")
                val exportedAttr = el.androidAttr("exported")
                assertTrue(
                    "Component <$tag android:name=\"$name\"> must explicitly declare android:exported",
                    exportedAttr == "true" || exportedAttr == "false"
                )
                if (exportedAttr == "true") {
                    exported.add("$tag:$name")
                }
            }
        }
        return exported
    }

    private fun extractMetaData(doc: Document): Map<String, String> {
        val nodes = doc.getElementsByTagName("meta-data")
        val map = mutableMapOf<String, String>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            val name = el.androidAttr("name")
            val value = el.androidAttr("value")
            if (name.isNotBlank()) map[name] = value
        }
        return map
    }

    @Test
    fun `manifest permission allowlists strictly match approved permissions for every flavor`() {
        val mainPerms = extractPermissions(parseManifest("main"))
        val githubPerms = extractPermissions(parseManifest("github"))
        val fdroidPerms = extractPermissions(parseManifest("fdroid"))
        val playPerms = extractPermissions(parseManifest("play"))

        assertEquals(
            "main manifest must declare zero permissions directly",
            emptySet<String>(),
            mainPerms
        )

        val expectedDirectSyncBasePerms = setOf(
            "android.permission.MANAGE_EXTERNAL_STORAGE",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.WAKE_LOCK",
            "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
            "android.permission.RECEIVE_BOOT_COMPLETED",
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.PACKAGE_USAGE_STATS"
        )

        assertEquals(
            "github manifest permissions must match exact allowlist",
            expectedDirectSyncBasePerms + setOf(
                "android.permission.INTERNET",
                "android.permission.REQUEST_INSTALL_PACKAGES"
            ),
            githubPerms
        )

        assertEquals(
            "fdroid manifest permissions must match exact offline allowlist",
            expectedDirectSyncBasePerms,
            fdroidPerms
        )

        assertEquals(
            "play manifest permissions must match exact Play-compliant allowlist",
            setOf(
                "android.permission.INTERNET",
                "android.permission.RECEIVE_BOOT_COMPLETED"
            ),
            playPerms
        )
    }

    @Test
    fun `exported component allowlists strictly match approved components across all manifests`() {
        assertEquals(
            "main exported components must match exact allowlist",
            setOf(
                "activity:.MainActivity",
                "service:.service.QuickSyncTileService",
                "service:.service.PrivacyModeTileService"
            ),
            extractExportedComponents(parseManifest("main"))
        )

        assertEquals(
            "github exported components must match exact allowlist",
            setOf("receiver:.service.BootCompletedReceiver"),
            extractExportedComponents(parseManifest("github"))
        )

        assertEquals(
            "fdroid exported components must match exact allowlist",
            setOf("receiver:.service.BootCompletedReceiver"),
            extractExportedComponents(parseManifest("fdroid"))
        )

        assertEquals(
            "play exported components must match exact allowlist",
            setOf("receiver:.service.BootCompletedReceiver"),
            extractExportedComponents(parseManifest("play"))
        )

        for (flavor in listOf("main", "github", "fdroid", "play")) {
            val doc = parseManifest(flavor)
            assertFalse(
                "$flavor manifest must NOT declare BIND_NOTIFICATION_LISTENER_SERVICE",
                "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE" in extractPermissions(doc)
            )
            assertFalse(
                "$flavor manifest must NOT declare a NotificationListenerService",
                extractServiceNames(doc).any { it.contains("NotificationListener", ignoreCase = true) }
            )
        }
    }

    @Test
    fun `main manifest enforces no backup, no cleartext traffic, and no debuggable flag`() {
        for (flavor in listOf("main", "github", "fdroid", "play")) {
            val appEl = parseManifest(flavor).getElementsByTagName("application").item(0) as? Element
            val debuggable = appEl?.androidAttr("debuggable").orEmpty()
            assertFalse(
                "$flavor manifest must never set android:debuggable=\"true\"",
                debuggable.equals("true", ignoreCase = true)
            )
        }

        val mainDoc = parseManifest("main")
        val appEl = mainDoc.getElementsByTagName("application").item(0) as Element
        assertEquals("false", appEl.androidAttr("allowBackup"))
        assertEquals("@xml/network_security_config", appEl.androidAttr("networkSecurityConfig"))

        // Dev diagnostics UI must never ship in release manifests or ProGuard keep rules
        for (flavor in listOf("main", "github", "fdroid", "play")) {
            val doc = parseManifest(flavor)
            val activities = doc.getElementsByTagName("activity")
            for (i in 0 until activities.length) {
                val el = activities.item(i) as? Element ?: continue
                assertFalse(
                    "$flavor manifest must NOT declare .LegacyUiActivity",
                    el.androidAttr("name").endsWith("LegacyUiActivity")
                )
            }
        }
        val proguardFile = File(resolveAppSrcDir().parentFile, "proguard-rules.pro")
        assertTrue("Missing proguard-rules.pro", proguardFile.isFile)
        assertFalse(
            "proguard-rules.pro must NOT keep LegacyUiActivity",
            proguardFile.readText().contains("LegacyUiActivity")
        )
        val proguardText = proguardFile.readText()
        assertTrue(
            "proguard-rules.pro must strip Log.v/d/i in release builds",
            proguardText.contains("public static int v(...);") &&
                proguardText.contains("public static int d(...);") &&
                proguardText.contains("public static int i(...);")
        )

        // Verify network_security_config.xml blocks cleartext globally
        val nscDoc = parseXmlFile(File(resolveAppSrcDir(), "main/res/xml/network_security_config.xml"))
        val baseConfigs = nscDoc.getElementsByTagName("base-config")
        assertTrue("network_security_config.xml must declare <base-config>", baseConfigs.length > 0)
        val baseConfig = baseConfigs.item(0) as Element
        assertEquals("false", baseConfig.getAttribute("cleartextTrafficPermitted"))

        // Verify backup rules exclude all storage domains
        val expectedDomains = setOf("root", "file", "database", "sharedpref", "external")
        val backupDoc = parseXmlFile(File(resolveAppSrcDir(), "main/res/xml/backup_rules.xml"))
        val backupExcludes = (0 until backupDoc.getElementsByTagName("exclude").length)
            .map { (backupDoc.getElementsByTagName("exclude").item(it) as Element).getAttribute("domain") }
            .toSet()
        assertEquals(expectedDomains, backupExcludes)

        val extractDoc = parseXmlFile(File(resolveAppSrcDir(), "main/res/xml/data_extraction_rules.xml"))
        for (section in listOf("cloud-backup", "device-transfer")) {
            val sectionEl = extractDoc.getElementsByTagName(section).item(0) as Element
            val domains = (0 until sectionEl.getElementsByTagName("exclude").length)
                .map { (sectionEl.getElementsByTagName("exclude").item(it) as Element).getAttribute("domain") }
                .toSet()
            assertEquals("data_extraction_rules.xml <$section> must exclude all domains", expectedDomains, domains)
        }
    }

    @Test
    fun `fdroid manifest stays 100 percent offline with zero Sentry metadata`() {
        val fdroidDoc = parseManifest("fdroid")
        val perms = extractPermissions(fdroidDoc)
        val meta = extractMetaData(fdroidDoc)
        val services = extractServiceNames(fdroidDoc)

        assertFalse("F-Droid manifest must NOT declare INTERNET permission", "android.permission.INTERNET" in perms)
        assertFalse(
            "F-Droid manifest must NOT declare REQUEST_INSTALL_PACKAGES permission",
            "android.permission.REQUEST_INSTALL_PACKAGES" in perms
        )
        assertFalse(
            "F-Droid manifest must NOT include Sentry meta-data",
            meta.keys.any { it.startsWith("io.sentry") }
        )
        assertTrue("F-Droid manifest must declare CoverSyncService", ".service.CoverSyncService" in services)
        assertTrue("F-Droid manifest must declare MANAGE_EXTERNAL_STORAGE", "android.permission.MANAGE_EXTERNAL_STORAGE" in perms)
    }

    @Test
    fun `play manifest stays Google Play policy compliant`() {
        val playDoc = parseManifest("play")
        val perms = extractPermissions(playDoc)
        val services = extractServiceNames(playDoc)
        val meta = extractMetaData(playDoc)

        assertFalse("Play manifest must NOT declare MANAGE_EXTERNAL_STORAGE", "android.permission.MANAGE_EXTERNAL_STORAGE" in perms)
        assertFalse(
            "Play manifest must NOT declare REQUEST_INSTALL_PACKAGES",
            "android.permission.REQUEST_INSTALL_PACKAGES" in perms
        )
        assertFalse("Play manifest must NOT declare FOREGROUND_SERVICE", "android.permission.FOREGROUND_SERVICE" in perms)
        assertFalse(
            "Play manifest must NOT declare FOREGROUND_SERVICE_SPECIAL_USE",
            "android.permission.FOREGROUND_SERVICE_SPECIAL_USE" in perms
        )
        assertFalse(
            "Play manifest must NOT declare REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
            "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" in perms
        )
        assertFalse(
            "Play manifest must NOT declare PACKAGE_USAGE_STATS",
            "android.permission.PACKAGE_USAGE_STATS" in perms
        )
        assertFalse(
            "Play manifest must NOT declare BIND_NOTIFICATION_LISTENER_SERVICE",
            "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE" in perms
        )
        assertFalse("Play manifest must NOT declare CoverSyncService", ".service.CoverSyncService" in services)
        assertTrue(
            "Play manifest must declare ContentTriggerSyncJobService",
            ".service.ContentTriggerSyncJobService" in services
        )
        assertEquals("Sentry auto-init must remain false on Play", "false", meta["io.sentry.auto-init"])
    }

    @Test
    fun `github manifest declares isolated sync FGS and manual Sentry init`() {
        val githubDoc = parseManifest("github")
        val perms = extractPermissions(githubDoc)
        val meta = extractMetaData(githubDoc)
        val serviceNodes = githubDoc.getElementsByTagName("service")

        assertTrue("GitHub manifest must declare INTERNET", "android.permission.INTERNET" in perms)
        assertTrue(
            "GitHub manifest must declare REQUEST_INSTALL_PACKAGES",
            "android.permission.REQUEST_INSTALL_PACKAGES" in perms
        )
        assertTrue("GitHub manifest must declare MANAGE_EXTERNAL_STORAGE", "android.permission.MANAGE_EXTERNAL_STORAGE" in perms)
        assertEquals("Sentry auto-init must remain false on GitHub", "false", meta["io.sentry.auto-init"])

        var foundCoverSyncService = false
        for (i in 0 until serviceNodes.length) {
            val el = serviceNodes.item(i) as? Element ?: continue
            val name = el.androidAttr("name")
            if (name == ".service.CoverSyncService") {
                foundCoverSyncService = true
                val proc = el.androidAttr("process")
                val stopWithTask = el.androidAttr("stopWithTask")
                assertEquals("CoverSyncService must run in :sync process", ":sync", proc)
                assertEquals("CoverSyncService must set stopWithTask=false", "false", stopWithTask)
            }
        }
        assertTrue("GitHub manifest must declare .service.CoverSyncService", foundCoverSyncService)
    }

    @Test
    fun `active flavor BuildConfig matches CrashReporter and AppUpdateInstaller contracts`() {
        val installer = AppUpdateInstallerFactory.create()
        when (BuildConfig.FLAVOR_DISTRIBUTION.lowercase()) {
            "fdroid" -> {
                assertFalse(CrashReporter.isSupported)
                assertEquals("", BuildConfig.SENTRY_DSN)
                assertFalse(installer.isSupported)
            }
            "play" -> {
                assertTrue(CrashReporter.isSupported)
                assertFalse(installer.isSupported)
            }
            "github" -> {
                assertTrue(CrashReporter.isSupported)
                assertTrue(installer.isSupported)
            }
            else -> error("Unexpected FLAVOR_DISTRIBUTION: ${BuildConfig.FLAVOR_DISTRIBUTION}")
        }
    }

    @Test
    fun `production release log calls do not interpolate sensitive paths, URIs, or book titles`() {
        val appSrcDir = resolveAppSrcDir()
        val prodSourceDirs = listOf("main", "github", "fdroid", "play", "sentry", "githubUpdater", "noUpdater")
            .map { File(appSrcDir, "$it/java") }
            .filter { it.isDirectory }
        val forbiddenTokens = listOf(
            "result.reason",
            "result.summary",
            "dir.absolutePath",
            "targetUri",
            "book.title",
            "book.nativeAbsolutePath"
        )
        val warnOrErrorRegex = Regex("""\b(?:Log\.[we]|logWarn)\s*\(""")
        val violations = mutableListOf<String>()

        for (dir in prodSourceDirs) {
            dir.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .forEach { ktFile ->
                    ktFile.readLines().forEachIndexed { idx, line ->
                        if (warnOrErrorRegex.containsMatchIn(line)) {
                            for (token in forbiddenTokens) {
                                if (line.contains(token)) {
                                    violations.add("${ktFile.name}:${idx + 1} interpolates '$token': ${line.trim()}")
                                }
                            }
                        }
                    }
                }
        }

        assertTrue(
            "Found sensitive data interpolated into release-level logs:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }
}
