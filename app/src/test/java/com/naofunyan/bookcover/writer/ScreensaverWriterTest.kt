package com.naofunyan.bookcover.writer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.InflaterInputStream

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

        // Verify partial temp file was cleaned up (regardless of process-unique PID suffix)
        assertFalse("Temp file must be cleaned up on failure", tmpFile.exists())
        assertTrue(
            "No .tmp files should linger in target directory after failure",
            targetDir.listFiles()?.none { it.name.endsWith(".tmp") } == true
        )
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

    @Test
    fun testStreamingRgbPngEncoderProducesValidDecodablePngAcrossMultipleStrips() {
        val width = 140
        val height = 150 // spans 3 strips (64 + 64 + 22)
        val out = ByteArrayOutputStream()

        val ok = ScreensaverWriter.encodeRgbStripsToPng(width, height, out) { yStart, stripHeight, dest ->
            var idx = 0
            for (y in yStart until (yStart + stripHeight)) {
                for (x in 0 until width) {
                    val r = (x * 255 / width) and 0xFF
                    val g = (y * 255 / height) and 0xFF
                    val b = ((x + y) and 0xFF)
                    dest[idx++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
        assertTrue("Encoder must succeed", ok)

        val pngBytes = out.toByteArray()
        val din = DataInputStream(ByteArrayInputStream(pngBytes))
        val signature = ByteArray(8)
        din.readFully(signature)
        assertTrue(
            "Valid PNG signature required",
            signature.contentEquals(
                byteArrayOf(
                    0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
                )
            )
        )

        var parsedWidth = -1
        var parsedHeight = -1
        var sawIend = false
        val idatData = ByteArrayOutputStream()

        while (din.available() > 0) {
            val length = din.readInt()
            val typeBytes = ByteArray(4)
            din.readFully(typeBytes)
            val data = ByteArray(length)
            din.readFully(data)
            val actualCrc = din.readInt()

            val crc = CRC32().apply {
                update(typeBytes)
                update(data)
            }.value.toInt()
            val chunkType = String(typeBytes, Charsets.US_ASCII)
            assertEquals("CRC mismatch for chunk $chunkType", crc, actualCrc)

            when (chunkType) {
                "IHDR" -> {
                    assertEquals(13, length)
                    val ihdr = DataInputStream(ByteArrayInputStream(data))
                    parsedWidth = ihdr.readInt()
                    parsedHeight = ihdr.readInt()
                    assertEquals(8, ihdr.readUnsignedByte()) // 8-bit depth
                    assertEquals(2, ihdr.readUnsignedByte()) // Truecolor RGB
                    assertEquals(0, ihdr.readUnsignedByte()) // Deflate
                    assertEquals(0, ihdr.readUnsignedByte()) // Adaptive filtering
                    assertEquals(0, ihdr.readUnsignedByte()) // No interlace
                }
                "IDAT" -> idatData.write(data)
                "IEND" -> {
                    assertEquals(0, length)
                    sawIend = true
                }
            }
        }

        assertTrue("PNG must contain IEND chunk", sawIend)
        assertEquals(width, parsedWidth)
        assertEquals(height, parsedHeight)

        val rawScanlines = InflaterInputStream(ByteArrayInputStream(idatData.toByteArray())).use {
            it.readBytes()
        }
        val stride = 1 + width * 3
        assertEquals(height * stride, rawScanlines.size)

        // Spot-check filter bytes and pixels in strip 1, strip 2, and strip 3
        val sampleCoords = listOf(0 to 0, 70 to 63, 70 to 64, 139 to 149)
        for ((x, y) in sampleCoords) {
            val rowOffset = y * stride
            assertEquals("Filter byte must be 0 at row $y", 0, rawScanlines[rowOffset].toInt() and 0xFF)
            val pixelOffset = rowOffset + 1 + x * 3
            val actualR = rawScanlines[pixelOffset].toInt() and 0xFF
            val actualG = rawScanlines[pixelOffset + 1].toInt() and 0xFF
            val actualB = rawScanlines[pixelOffset + 2].toInt() and 0xFF
            val actualRgb = (actualR shl 16) or (actualG shl 8) or actualB

            val expectedR = (x * 255 / width) and 0xFF
            val expectedG = (y * 255 / height) and 0xFF
            val expectedB = ((x + y) and 0xFF)
            val expectedRgb = (expectedR shl 16) or (expectedG shl 8) or expectedB
            assertEquals("Pixel mismatch at ($x,$y)", expectedRgb, actualRgb)
        }
    }
}
