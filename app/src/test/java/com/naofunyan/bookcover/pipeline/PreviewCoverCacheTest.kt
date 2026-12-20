package com.naofunyan.bookcover.pipeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class PreviewCoverCacheTest {

    private fun sampleMetadata(
        uuid: String = "uuid-book-1",
        filePath: String = "/storage/4A21-0000/Books/Rascal.epub",
        fileLastModified: Long = 1700000000000L,
        fileSize: Long = 2048576L,
        extractedAuthor: String? = "Hajime Kamoshida"
    ) = CachedPreviewMetadata(
        uuid = uuid,
        filePath = filePath,
        sourceFormat = "EPUB",
        strategyDescription = "EPUB 3 (properties='cover-image')",
        originalWidth = 1000,
        originalHeight = 1420,
        extractedAuthor = extractedAuthor,
        fileLastModified = fileLastModified,
        fileSize = fileSize
    )

    @Test
    fun testMetadataMatch_safModeIgnoresAccessTimeAndDetectsNewBook() {
        val meta = sampleMetadata()

        // Same book reopened in Play/SAF mode (directFileMtime == null): hits cache
        assertTrue(
            PreviewCoverCache.isMetadataMatch(
                metadata = meta,
                uuid = "uuid-book-1",
                filePath = "/storage/4A21-0000/Books/Rascal.epub",
                directFileMtime = null,
                directFileSize = null
            )
        )

        // New book opened in NeoReader: UUID changed -> misses cache
        assertFalse(
            PreviewCoverCache.isMetadataMatch(
                metadata = meta,
                uuid = "uuid-book-2",
                filePath = "/storage/4A21-0000/Books/Rascal.epub",
                directFileMtime = null,
                directFileSize = null
            )
        )

        // Different path: misses cache
        assertFalse(
            PreviewCoverCache.isMetadataMatch(
                metadata = meta,
                uuid = "uuid-book-1",
                filePath = "/storage/4A21-0000/Books/Other.epub",
                directFileMtime = null,
                directFileSize = null
            )
        )
    }

    @Test
    fun testMetadataMatch_directFileChecksMtimeAndSize() {
        val meta = sampleMetadata(fileLastModified = 1700000000000L, fileSize = 2048576L)

        assertTrue(
            PreviewCoverCache.isMetadataMatch(
                metadata = meta,
                uuid = "uuid-book-1",
                filePath = "/storage/4A21-0000/Books/Rascal.epub",
                directFileMtime = 1700000000000L,
                directFileSize = 2048576L
            )
        )

        assertFalse(
            PreviewCoverCache.isMetadataMatch(
                metadata = meta,
                uuid = "uuid-book-1",
                filePath = "/storage/4A21-0000/Books/Rascal.epub",
                directFileMtime = 1700000009999L,
                directFileSize = 2048576L
            )
        )

        assertFalse(
            PreviewCoverCache.isMetadataMatch(
                metadata = meta,
                uuid = "uuid-book-1",
                filePath = "/storage/4A21-0000/Books/Rascal.epub",
                directFileMtime = 1700000000000L,
                directFileSize = 999999L
            )
        )
    }

    @Test
    fun testWriteAndReadMetadataRoundTrip() {
        val tmpDir = createTempDirectory("preview_cache_test").toFile()
        try {
            val file = File(tmpDir, "meta.properties")
            val original = sampleMetadata(extractedAuthor = "Hajime Kamoshida")
            PreviewCoverCache.writeMetadata(file, original)

            val parsed = PreviewCoverCache.readMetadata(file)
            assertNotNull(parsed)
            assertEquals(original, parsed)

            val noAuthor = sampleMetadata(extractedAuthor = null)
            PreviewCoverCache.writeMetadata(file, noAuthor)
            val parsedNoAuthor = PreviewCoverCache.readMetadata(file)
            assertNotNull(parsedNoAuthor)
            assertNull(parsedNoAuthor?.extractedAuthor)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun testSidecarValidation_andRoundTrip() {
        val tmpDir = createTempDirectory("preview_cache_sidecar_test").toFile()
        try {
            val meta = sampleMetadata().copy(
                sidecarCoverPath = "/storage/4A21-0000/Books/Rascal.jpg",
                sidecarFileLastModified = 1700000001234L,
                sidecarFileSize = 44556L
            )
            val file = File(tmpDir, "meta.properties")
            PreviewCoverCache.writeMetadata(file, meta)
            assertEquals(meta, PreviewCoverCache.readMetadata(file))

            assertTrue(
                PreviewCoverCache.isSidecarValid(
                    meta,
                    com.naofunyan.bookcover.storage.FileStamp(1700000001234L, 44556L)
                )
            )
            assertFalse(
                PreviewCoverCache.isSidecarValid(meta, null)
            )
            assertFalse(
                PreviewCoverCache.isSidecarValid(
                    meta,
                    com.naofunyan.bookcover.storage.FileStamp(1700000009999L, 44556L)
                )
            )
            assertFalse(
                PreviewCoverCache.isSidecarValid(
                    meta,
                    com.naofunyan.bookcover.storage.FileStamp(1700000001234L, 99999L)
                )
            )
            assertTrue(PreviewCoverCache.isSidecarValid(sampleMetadata(), null))
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
