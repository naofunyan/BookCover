package com.booxcover.app

import com.booxcover.app.telemetry.CrashReporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Automated flavor policy and store-compliance guardrails for github, fdroid, and play builds.
 * Prevents accidental permission, service, or telemetry regressions across manifests and BuildConfig.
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

    private fun parseManifest(flavor: String): Document {
        val file = File(resolveAppSrcDir(), "$flavor/AndroidManifest.xml")
        assertTrue("Missing manifest for flavor '$flavor': ${file.absolutePath}", file.isFile)
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(file)
    }

    private fun extractPermissions(doc: Document): Set<String> {
        val nodes = doc.getElementsByTagName("uses-permission")
        return (0 until nodes.length).mapNotNull { i ->
            val el = nodes.item(i) as? Element ?: return@mapNotNull null
            el.getAttributeNS(androidNs, "name").ifBlank { el.getAttribute("android:name") }.ifBlank { null }
        }.toSet()
    }

    private fun extractServiceNames(doc: Document): Set<String> {
        val nodes = doc.getElementsByTagName("service")
        return (0 until nodes.length).mapNotNull { i ->
            val el = nodes.item(i) as? Element ?: return@mapNotNull null
            el.getAttributeNS(androidNs, "name").ifBlank { el.getAttribute("android:name") }.ifBlank { null }
        }.toSet()
    }

    private fun extractMetaData(doc: Document): Map<String, String> {
        val nodes = doc.getElementsByTagName("meta-data")
        val map = mutableMapOf<String, String>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            val name = el.getAttributeNS(androidNs, "name").ifBlank { el.getAttribute("android:name") }
            val value = el.getAttributeNS(androidNs, "value").ifBlank { el.getAttribute("android:value") }
            if (name.isNotBlank()) map[name] = value
        }
        return map
    }

    @Test
    fun `main manifest declares no restricted permissions or background services directly`() {
        val mainDoc = parseManifest("main")
        val mainPerms = extractPermissions(mainDoc)

        assertFalse("main manifest must not declare INTERNET (breaks fdroid)", "android.permission.INTERNET" in mainPerms)
        assertFalse(
            "main manifest must not declare MANAGE_EXTERNAL_STORAGE (breaks play)",
            "android.permission.MANAGE_EXTERNAL_STORAGE" in mainPerms
        )
        assertFalse(
            "main manifest must not declare FOREGROUND_SERVICE_SPECIAL_USE (breaks play)",
            "android.permission.FOREGROUND_SERVICE_SPECIAL_USE" in mainPerms
        )

        val appEl = mainDoc.getElementsByTagName("application").item(0) as? Element
        val allowBackup = appEl?.getAttributeNS(androidNs, "allowBackup")
            ?.ifBlank { appEl.getAttribute("android:allowBackup") }
        assertEquals("main manifest must disable Android Auto Backup (privacy + SAF consistency)", "false", allowBackup)
    }

    @Test
    fun `fdroid manifest stays 100 percent offline with zero Sentry metadata`() {
        val fdroidDoc = parseManifest("fdroid")
        val perms = extractPermissions(fdroidDoc)
        val meta = extractMetaData(fdroidDoc)
        val services = extractServiceNames(fdroidDoc)

        assertFalse("F-Droid manifest must NOT declare INTERNET permission", "android.permission.INTERNET" in perms)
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
        assertFalse("Play manifest must NOT declare FOREGROUND_SERVICE", "android.permission.FOREGROUND_SERVICE" in perms)
        assertFalse(
            "Play manifest must NOT declare FOREGROUND_SERVICE_SPECIAL_USE",
            "android.permission.FOREGROUND_SERVICE_SPECIAL_USE" in perms
        )
        assertFalse(
            "Play manifest must NOT declare REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
            "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" in perms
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
        assertTrue("GitHub manifest must declare MANAGE_EXTERNAL_STORAGE", "android.permission.MANAGE_EXTERNAL_STORAGE" in perms)
        assertEquals("Sentry auto-init must remain false on GitHub", "false", meta["io.sentry.auto-init"])

        var foundCoverSyncService = false
        for (i in 0 until serviceNodes.length) {
            val el = serviceNodes.item(i) as? Element ?: continue
            val name = el.getAttributeNS(androidNs, "name").ifBlank { el.getAttribute("android:name") }
            if (name == ".service.CoverSyncService") {
                foundCoverSyncService = true
                val proc = el.getAttributeNS(androidNs, "process").ifBlank { el.getAttribute("android:process") }
                val stopWithTask = el.getAttributeNS(androidNs, "stopWithTask").ifBlank { el.getAttribute("android:stopWithTask") }
                assertEquals("CoverSyncService must run in :sync process", ":sync", proc)
                assertEquals("CoverSyncService must set stopWithTask=false", "false", stopWithTask)
            }
        }
        assertTrue("GitHub manifest must declare .service.CoverSyncService", foundCoverSyncService)
    }

    @Test
    fun `active flavor BuildConfig matches CrashReporter support contract`() {
        when (BuildConfig.FLAVOR_DISTRIBUTION.lowercase()) {
            "fdroid" -> {
                assertFalse(CrashReporter.isSupported)
                assertEquals("", BuildConfig.SENTRY_DSN)
            }
            "github", "play" -> {
                assertTrue(CrashReporter.isSupported)
            }
            else -> error("Unexpected FLAVOR_DISTRIBUTION: ${BuildConfig.FLAVOR_DISTRIBUTION}")
        }
    }
}
