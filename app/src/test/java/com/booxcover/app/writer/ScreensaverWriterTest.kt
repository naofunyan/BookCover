package com.booxcover.app.writer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class ScreensaverWriterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun testAtomicWriteCreatesTargetFileAndCleansTempFile() {
        val targetDir = tempFolder.newFolder("Screensaver")
        val fileName = "cover.png"
        val payload = "TEST_PAYLOAD_IMAGE_BYTES_12345".toByteArray(Charsets.UTF_8)

        val writtenFile = ScreensaverWriter.writeAtomicStreamToDirectory(
            targetDir = targetDir,
            fileName = fileName
        ) { out ->
            out.write(payload)
            true
        }

        assertTrue("Target file must exist", writtenFile.exists())
        assertEquals(fileName, writtenFile.name)
        assertEquals(payload.size.toLong(), writtenFile.length())
        assertEquals(String(payload, Charsets.UTF_8), writtenFile.readText(Charsets.UTF_8))

        val tmpFile = File(targetDir, "$fileName.tmp")
        assertFalse("Temporary file must be deleted/moved after atomic write", tmpFile.exists())
    }

    @Test
    fun testAtomicWriteReplacesExistingTargetFile() {
        val targetDir = tempFolder.newFolder("Screensaver")
        val fileName = "cover.png"
        val targetFile = File(targetDir, fileName)
        targetFile.writeText("OLD_COVER_CONTENT", Charsets.UTF_8)
        val oldLength = targetFile.length()

        val newPayload = "BRAND_NEW_HIGH_RES_COVER_ART".toByteArray(Charsets.UTF_8)
        val writtenFile = ScreensaverWriter.writeAtomicStreamToDirectory(
            targetDir = targetDir,
            fileName = fileName
        ) { out ->
            out.write(newPayload)
            true
        }

        assertTrue("Target file must exist", writtenFile.exists())
        assertEquals(newPayload.size.toLong(), writtenFile.length())
        assertTrue("File size must change", writtenFile.length() != oldLength)
        assertEquals("BRAND_NEW_HIGH_RES_COVER_ART", writtenFile.readText(Charsets.UTF_8))

        val tmpFile = File(targetDir, "$fileName.tmp")
        assertFalse("Temporary file must not linger", tmpFile.exists())
    }

    @Test
    fun testAtomicWriteFailurePreservesExistingFileAndDeletesTemp() {
        val targetDir = tempFolder.newFolder("Screensaver")
        val fileName = "cover.png"
        val targetFile = File(targetDir, fileName)
        val originalText = "ORIGINAL_SAFE_COVER_DATA"
        targetFile.writeText(originalText, Charsets.UTF_8)

        val tmpFile = File(targetDir, "$fileName.tmp")

        try {
            ScreensaverWriter.writeAtomicStreamToDirectory(
                targetDir = targetDir,
                fileName = fileName
            ) { out ->
                out.write("PARTIAL_CORRUPTED_STREAM".toByteArray(Charsets.UTF_8))
                throw IOException("Simulated disk write error or process termination")
            }
            fail("Expected IOException to be thrown")
        } catch (_: IOException) {
            // Expected
        }

        // Verify original target file remains 100% intact
        assertTrue("Original target file must still exist", targetFile.exists())
        assertEquals(originalText, targetFile.readText(Charsets.UTF_8))

        // Verify partial temp file was cleaned up
        assertFalse("Temp file must be cleaned up on failure", tmpFile.exists())
    }

    @Test
    fun testInspectScreensaverFileReportsAccurateMetadata() {
        val targetDir = tempFolder.newFolder("Screensaver")
        val targetFile = File(targetDir, "cover.png")

        // 1. Non-existent file
        val statusNotExists = ScreensaverWriter.inspectScreensaverFile(targetFile)
        assertFalse("Should report not exists", statusNotExists.exists)
        assertEquals(0L, statusNotExists.fileSizeBytes)
        assertEquals(0L, statusNotExists.lastModifiedMillis)
        assertEquals(targetFile.absolutePath, statusNotExists.absolutePath)

        // 2. Existing file with content
        val data = "COVER_IMAGE_DATA_BYTES"
        targetFile.writeText(data, Charsets.UTF_8)

        val statusExists = ScreensaverWriter.inspectScreensaverFile(targetFile)
        assertTrue("Should report exists", statusExists.exists)
        assertEquals(data.length.toLong(), statusExists.fileSizeBytes)
        assertTrue("mtime should be positive", statusExists.lastModifiedMillis > 0L)
        assertEquals(targetFile.absolutePath, statusExists.absolutePath)
    }
}
