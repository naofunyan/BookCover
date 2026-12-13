package com.naofunyan.bookcover.data

import android.Manifest
import android.app.Application
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.storage.DirectFileStorageAccessor
import com.naofunyan.bookcover.storage.FileProbeResult
import com.naofunyan.bookcover.storage.StorageAccessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class KoReaderPatchManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var app: Application
    private lateinit var accessor: DirectFileStorageAccessor

    private class ReadOnlyPlayStubAccessor : StorageAccessor {
        override val flavorName: String = "play"
        override fun hasStoragePermission(): Boolean = true
        override fun isPathCoveredByGrant(path: String): Boolean = true
        override fun getPermissionSummary(): String = "SAF stub"
        override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? = null
        override fun openInputStream(path: String): InputStream? = null
        override fun resolveDirectFile(path: String): File? = null
        override fun probeFileAccess(path: String) = FileProbeResult(false, -1L, false, "Read-only")
    }

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        accessor = DirectFileStorageAccessor(
            context = app,
            allowedReadRoots = listOf(tempFolder.root)
        )
    }

    @Test
    fun ensureAndRemovePatch_writesIdempotentlyAndCleansUpOnlyManagedScript() {
        val koRoot = tempFolder.newFolder("koreader")
        assertFalse(KoReaderPatchManager.isPatchInstalled(accessor, koRoot.absolutePath))

        val firstInstall = KoReaderPatchManager.ensurePatchInstalled(accessor, koRoot.absolutePath)
        assertEquals(KoReaderPatchResult.INSTALLED, firstInstall)

        val patchFile = File(File(koRoot, KoReaderPatchManager.PATCH_DIR_NAME), KoReaderPatchManager.PATCH_FILE_NAME)
        assertTrue(patchFile.exists())
        assertEquals(KoReaderPatchManager.PATCH_LUA_CONTENT, patchFile.readText(Charsets.UTF_8))
        assertTrue(KoReaderPatchManager.isPatchInstalled(accessor, koRoot.absolutePath))

        val secondInstall = KoReaderPatchManager.ensurePatchInstalled(accessor, koRoot.absolutePath)
        assertEquals(KoReaderPatchResult.ALREADY_UP_TO_DATE, secondInstall)

        val firstRemove = KoReaderPatchManager.removePatchIfInstalled(accessor, koRoot.absolutePath)
        assertEquals(KoReaderPatchResult.REMOVED, firstRemove)
        assertFalse(patchFile.exists())
        assertFalse(KoReaderPatchManager.isPatchInstalled(accessor, koRoot.absolutePath))

        val secondRemove = KoReaderPatchManager.removePatchIfInstalled(accessor, koRoot.absolutePath)
        assertEquals(KoReaderPatchResult.ALREADY_ABSENT, secondRemove)
    }

    @Test
    fun removePatch_doesNotDeleteCustomUserScriptWithoutMarker() {
        val koRoot = tempFolder.newFolder("koreader_custom")
        val patchesDir = File(koRoot, KoReaderPatchManager.PATCH_DIR_NAME).apply { mkdirs() }
        val customPatch = File(patchesDir, KoReaderPatchManager.PATCH_FILE_NAME).apply {
            writeText("-- User-authored custom script\nreturn {}\n", Charsets.UTF_8)
        }

        val removeResult = KoReaderPatchManager.removePatchIfInstalled(accessor, koRoot.absolutePath)
        assertEquals(KoReaderPatchResult.ALREADY_ABSENT, removeResult)
        assertTrue("Unmarked user file must be preserved", customPatch.exists())
        assertFalse(KoReaderPatchManager.isPatchInstalled(accessor, koRoot.absolutePath))
    }

    @Test
    fun ensurePatch_returnsRootMissingWhenKoReaderDirectoryAbsent() {
        val missingRoot = File(tempFolder.root, "does_not_exist_koreader")
        val result = KoReaderPatchManager.ensurePatchInstalled(accessor, missingRoot.absolutePath)
        assertEquals(KoReaderPatchResult.ROOT_MISSING, result)
        assertFalse(missingRoot.exists())
    }

    @Test
    fun nonDirectStorageAccessor_returnsSkippedReadOnly() {
        val playAccessor = ReadOnlyPlayStubAccessor()
        assertEquals(
            KoReaderPatchResult.SKIPPED_READ_ONLY,
            KoReaderPatchManager.ensurePatchInstalled(playAccessor, "/storage/emulated/0/koreader")
        )
        assertEquals(
            KoReaderPatchResult.SKIPPED_READ_ONLY,
            KoReaderPatchManager.removePatchIfInstalled(playAccessor, "/storage/emulated/0/koreader")
        )
        assertFalse(KoReaderPatchManager.isPatchInstalled(playAccessor, "/storage/emulated/0/koreader"))
    }

    @Test
    fun patchContentHooksResumeAndPageUpdates_andUpgradesOutdatedManagedPatch() {
        assertTrue(KoReaderPatchManager.PATCH_LUA_CONTENT.contains("ReaderUI:onPageUpdate"))
        assertTrue(KoReaderPatchManager.PATCH_LUA_CONTENT.contains("ReaderUI:onPosUpdate"))
        assertTrue(KoReaderPatchManager.PATCH_LUA_CONTENT.contains("ReaderUI:onResume"))
        assertTrue(KoReaderPatchManager.PATCH_LUA_CONTENT.contains("ReaderUI:onCloseDocument"))

        val koRoot = tempFolder.newFolder("koreader_upgrade")
        val patchesDir = File(koRoot, KoReaderPatchManager.PATCH_DIR_NAME).apply { mkdirs() }
        val patchFile = File(patchesDir, KoReaderPatchManager.PATCH_FILE_NAME).apply {
            writeText("-- ${KoReaderPatchManager.PATCH_MARKER}\n-- old v1 body\n", Charsets.UTF_8)
        }

        val upgradeResult = KoReaderPatchManager.ensurePatchInstalled(accessor, koRoot.absolutePath)
        assertEquals(KoReaderPatchResult.INSTALLED, upgradeResult)
        assertEquals(KoReaderPatchManager.PATCH_LUA_CONTENT, patchFile.readText(Charsets.UTF_8))
    }
}
