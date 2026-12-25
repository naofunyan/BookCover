package com.naofunyan.bookcover.storage

import android.Manifest
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.writer.ScreensaverWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DirectFileStorageAccessorSecurityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun canonicalPathAllowlist_permitsExternalStorageAndRejectsPrivateOrSystemPaths() {
        val fakeExtRoot = File("/storage/emulated/0")
        assertTrue(DirectFileStorageAccessor.isCanonicalPathAllowed("/storage/emulated/0/Books/dune.epub", null, fakeExtRoot))
        assertTrue(DirectFileStorageAccessor.isCanonicalPathAllowed("/storage/emulated/10/Download/book.pdf", null, fakeExtRoot))
        assertTrue(DirectFileStorageAccessor.isCanonicalPathAllowed("/storage/4A21-0000/Manga/vol1.cbz", null, fakeExtRoot))
        assertTrue(DirectFileStorageAccessor.isCanonicalPathAllowed("/mnt/sdcard/Books/note.mobi", null, fakeExtRoot))

        assertFalse(DirectFileStorageAccessor.isCanonicalPathAllowed("/data/data/com.naofunyan.bookcover/shared_prefs/prefs.xml", null, fakeExtRoot))
        assertFalse(DirectFileStorageAccessor.isCanonicalPathAllowed("/data/user/0/com.naofunyan.bookcover/files/secret", null, fakeExtRoot))
        assertFalse(DirectFileStorageAccessor.isCanonicalPathAllowed("/proc/self/environ", null, fakeExtRoot))
        assertFalse(DirectFileStorageAccessor.isCanonicalPathAllowed("/etc/passwd", null, fakeExtRoot))
        assertFalse(DirectFileStorageAccessor.isCanonicalPathAllowed("/sys/kernel/debug", null, fakeExtRoot))
        assertFalse(DirectFileStorageAccessor.isCanonicalPathAllowed("/storage/self/primary/Books/a.epub", null, fakeExtRoot))
        assertFalse(DirectFileStorageAccessor.isCanonicalPathAllowed("/storage/emulated/0/Books/a.epub\u0000.txt", null, fakeExtRoot))
        assertFalse(DirectFileStorageAccessor.isCanonicalPathAllowed("", null, fakeExtRoot))
    }

    @Test
    fun directFileStorageAccessor_blocksTraversalOutsideAllowedRoot() {
        val allowedRoot = tempFolder.newFolder("external_root")
        val privateRoot = tempFolder.newFolder("private_root")
        val allowedBook = File(allowedRoot, "book.epub").apply { writeText("ok-book") }
        val secretFile = File(privateRoot, "secret.xml").apply { writeText("top-secret") }

        val context = ApplicationProvider.getApplicationContext<Application>()
        val accessor = DirectFileStorageAccessor(
            context = context,
            allowedReadRoots = listOf(allowedRoot)
        )

        // Legitimate file inside allowedRoot succeeds
        assertNotNull(accessor.resolveDirectFile(allowedBook.absolutePath))
        assertEquals("ok-book", accessor.openInputStream(allowedBook.absolutePath)!!.bufferedReader().use { it.readText() })

        // Direct path outside allowedRoot is rejected
        assertNull(accessor.resolveDirectFile(secretFile.absolutePath))
        assertNull(accessor.openInputStream(secretFile.absolutePath))
        assertNull(accessor.openParcelFileDescriptor(secretFile.absolutePath))

        // Path traversal escaping allowedRoot via '..' is rejected after canonicalization
        val traversalPath = File(allowedRoot, "../private_root/secret.xml").path
        assertNull(accessor.resolveDirectFile(traversalPath))
        assertNull(accessor.openInputStream(traversalPath))
        assertTrue(accessor.listChildren(File(allowedRoot, "../private_root").path).isEmpty())
    }

    @Test
    @Config(sdk = [29])
    fun directFileStorageAccessor_listChildrenAndIsPathCoveredByGrant() {
        val allowedRoot = tempFolder.newFolder("list_root")
        val subDir = File(allowedRoot, "sub").apply { mkdirs() }
        val fileA = File(allowedRoot, "history.lua").apply { writeText("return {}") }
        val privateRoot = tempFolder.newFolder("private_list_root")
        val privateFile = File(privateRoot, "secret.txt").apply { writeText("nope") }

        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)
        val accessor = DirectFileStorageAccessor(
            context = app,
            allowedReadRoots = listOf(allowedRoot)
        )

        shadowApp.grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        assertTrue(accessor.isPathCoveredByGrant(fileA.absolutePath))
        assertFalse(accessor.isPathCoveredByGrant(privateFile.absolutePath))

        val entries = accessor.listChildren(allowedRoot.absolutePath)
        assertEquals(setOf("sub", "history.lua"), entries.map { it.name }.toSet())
        val subEntry = entries.first { it.name == "sub" }
        assertTrue(subEntry.isDirectory)
        val fileEntry = entries.first { it.name == "history.lua" }
        assertFalse(fileEntry.isDirectory)
        assertEquals(fileA.length(), fileEntry.sizeBytes)
        assertTrue(subDir.isDirectory)

        shadowApp.denyPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        assertFalse(accessor.isPathCoveredByGrant(fileA.absolutePath))
    }

    @Test
    fun directFileStorageAccessor_filtersSymlinkEscapeInListChildren() {
        val allowedRoot = tempFolder.newFolder("sym_allowed")
        val privateRoot = tempFolder.newFolder("sym_private")
        val secretFile = File(privateRoot, "secret.txt").apply { writeText("secret") }
        File(allowedRoot, "normal.txt").apply { writeText("ok") }

        val linkPath = File(allowedRoot, "escape_link.txt").toPath()
        try {
            Files.createSymbolicLink(linkPath, secretFile.toPath())
        } catch (e: Throwable) {
            Assume.assumeNoException("OS/environment does not allow symlink creation", e)
        }

        val context = ApplicationProvider.getApplicationContext<Application>()
        val accessor = DirectFileStorageAccessor(
            context = context,
            allowedReadRoots = listOf(allowedRoot)
        )
        val entries = accessor.listChildren(allowedRoot.absolutePath)
        assertEquals(listOf("normal.txt"), entries.map { it.name })
    }

    @Test
    fun screensaverWriter_rejectsTraversalFileNames() {
        val targetDir = tempFolder.newFolder("Pictures")
        for (badName in listOf("../evil.png", "sub/cover.png", "..\\evil.png", "cover\u0000.png", "..", "")) {
            try {
                ScreensaverWriter.writeAtomicStreamToDirectory(targetDir, badName) { true }
                fail("Expected IOException for unsafe filename '$badName'")
            } catch (_: IOException) {
                // Expected
            }
        }
    }

    @Test
    @Config(sdk = [29])
    fun directFileStorageAccessor_isFileConfirmedMissingGuardsPermissionAndUnmountedRoot() {
        val mountedRoot = tempFolder.newFolder("mounted_books")
        val existingFile = File(mountedRoot, "existing.epub").apply { writeText("ok") }
        val deletedFile = File(mountedRoot, "deleted.epub").apply { writeText("gone") }
        deletedFile.delete()

        val unmountedRoot = File(tempFolder.root, "unmounted_sd")
        val fileOnUnmounted = File(unmountedRoot, "sd_book.epub")

        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)
        val mountedAccessor = DirectFileStorageAccessor(
            context = app,
            allowedReadRoots = listOf(mountedRoot)
        )
        val unmountedAccessor = DirectFileStorageAccessor(
            context = app,
            allowedReadRoots = listOf(unmountedRoot)
        )

        // Without storage permission -> conservatively false
        assertFalse(mountedAccessor.isFileConfirmedMissing(deletedFile.absolutePath))

        shadowApp.grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )

        // Existing file -> false
        assertFalse(mountedAccessor.isFileConfirmedMissing(existingFile.absolutePath))
        // Deleted/moved/renamed file under readable mounted root -> true
        assertTrue(mountedAccessor.isFileConfirmedMissing(deletedFile.absolutePath))
        // Outside allowed root -> false
        assertFalse(mountedAccessor.isFileConfirmedMissing(fileOnUnmounted.absolutePath))
        // Unmounted root (directory does not exist) -> conservatively false
        assertFalse(unmountedAccessor.isFileConfirmedMissing(fileOnUnmounted.absolutePath))
    }
}
