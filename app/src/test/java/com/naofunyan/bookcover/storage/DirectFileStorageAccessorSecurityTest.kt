package com.naofunyan.bookcover.storage

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.writer.ScreensaverWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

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
}
