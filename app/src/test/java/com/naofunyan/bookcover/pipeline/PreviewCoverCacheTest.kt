package com.naofunyan.bookcover.pipeline

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.Properties
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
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

    @Test
    fun testBookMetadataFields_roundTripAndLegacyFallback() {
        val tmpDir = createTempDirectory("preview_cache_book_meta").toFile()
        try {
            val file = File(tmpDir, "meta.properties")
            val fullMeta = sampleMetadata().copy(
                bookTitle = "Rascal Does Not Dream",
                bookAuthors = "Hajime Kamoshida",
                bookExtension = "epub",
                bookSourceId = "koreader"
            )
            PreviewCoverCache.writeMetadata(file, fullMeta)
            assertEquals(fullMeta, PreviewCoverCache.readMetadata(file))

            // Legacy meta.properties without the new book* keys must parse with empty defaults
            val legacyProps = Properties().apply {
                setProperty("uuid", "uuid-legacy")
                setProperty("filePath", "/storage/emulated/0/Books/Legacy.epub")
                setProperty("sourceFormat", "EPUB")
                setProperty("strategyDescription", "EPUB 2")
                setProperty("originalWidth", "800")
                setProperty("originalHeight", "1200")
                setProperty("hasExtractedAuthor", "false")
                setProperty("extractedAuthor", "")
                setProperty("fileLastModified", "1700000000000")
                setProperty("fileSize", "12345")
            }
            FileOutputStream(file).use { legacyProps.store(it, null) }
            val parsedLegacy = PreviewCoverCache.readMetadata(file)
            assertNotNull(parsedLegacy)
            assertEquals("", parsedLegacy?.bookTitle)
            assertEquals("", parsedLegacy?.bookAuthors)
            assertEquals("", parsedLegacy?.bookExtension)
            assertEquals("", parsedLegacy?.bookSourceId)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun testSaveAsync_hitsMemoryImmediately_persistsAfterAwait_andClearCancelsPendingWrite() = runTest {
        val tmpDir = createTempDirectory("preview_cache_async_test").toFile()
        val dispatcher = StandardTestDispatcher(testScheduler)
        try {
            val cache = PreviewCoverCache(tmpDir, writeDispatcher = dispatcher)
            val meta = sampleMetadata(uuid = "uuid-async", filePath = "/storage/Books/Async.epub").copy(
                bookTitle = "Async Book",
                bookSourceId = "neoreader"
            )
            val bitmap = Bitmap.createBitmap(64, 96, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.RED)
            }

            // Before scheduler advances, in-memory hit works immediately while disk files aren't written yet
            cache.saveAsync(meta, bitmap)
            val immediate = cache.loadLatest()
            assertNotNull(immediate)
            assertEquals("uuid-async", immediate?.metadata?.uuid)
            assertTrue(immediate?.sourcePreviewBitmap === bitmap)
            assertEquals(
                "uuid-async",
                cache.loadIfValid("uuid-async", "/storage/Books/Async.epub", 1700000000000L, 2048576L)?.metadata?.uuid
            )

            // Advancing scheduler flushes to disk so a fresh PreviewCoverCache instance can hydrate it
            testScheduler.advanceUntilIdle()
            cache.awaitPendingWrites()
            val reloaded = PreviewCoverCache(tmpDir, writeDispatcher = dispatcher).loadLatest()
            assertNotNull(reloaded)
            assertEquals("uuid-async", reloaded?.metadata?.uuid)
            assertEquals("Async Book", reloaded?.metadata?.bookTitle)
            assertEquals("neoreader", reloaded?.metadata?.bookSourceId)

            // clear() before a queued saveAsync executes prevents resurrecting cleared files
            val meta2 = sampleMetadata(uuid = "uuid-cleared", filePath = "/storage/Books/Cleared.epub")
            cache.saveAsync(meta2, bitmap)
            cache.clear()
            testScheduler.advanceUntilIdle()
            cache.awaitPendingWrites()
            assertNull(cache.loadLatest())
            assertNull(PreviewCoverCache(tmpDir, writeDispatcher = dispatcher).loadLatest())
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
