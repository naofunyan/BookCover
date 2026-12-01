package com.naofunyan.bookcover.writer

import android.app.Application
import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.app.RemoteAction
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ScreensaverWriterMediaStoreTest {

    private lateinit var context: Context
    private lateinit var provider: FakeMediaStoreProvider
    private lateinit var writer: ScreensaverWriter
    private lateinit var backingDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        backingDir = File(context.cacheDir, "fake_mediastore").apply {
            deleteRecursively()
            mkdirs()
        }
        val info = ProviderInfo().apply { authority = MediaStore.AUTHORITY }
        provider = Robolectric.buildContentProvider(FakeMediaStoreProvider::class.java)
            .create(info)
            .get()
        provider.backingDir = backingDir
        writer = ScreensaverWriter(context, isPlayFlavor = true)
        ScreensaverWriter.getPrimaryOnyxScreensaverFile().delete()
    }

    @After
    fun tearDown() {
        ScreensaverWriter.getPrimaryOnyxScreensaverFile().delete()
        backingDir.deleteRecursively()
    }

    private fun testBitmap(): Bitmap =
        Bitmap.createBitmap(32, 48, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(20, 40, 60))
        }

    @Test
    fun freshInsert_setsPendingWritesValidPngAndPublishesPendingZero() = runTest {
        val bmp = testBitmap()
        val result = writer.write(bmp)
        bmp.recycle()

        assertTrue("Expected Success, got $result", result is ScreensaverWriteResult.Success)
        val success = result as ScreensaverWriteResult.Success
        assertEquals("MediaStore.insert + openOutputStream(\"wt\")", success.writeMethod)
        assertEquals(1, provider.rows.size)

        val row = provider.rows.values.single()
        assertEquals(ScreensaverWriter.FILE_NAME, row.displayName)
        assertEquals(1, row.initialPending)
        assertEquals(0, row.currentPending)
        assertEquals("wt", row.lastOpenMode)

        // Verify written bytes start with the 8-byte PNG signature
        val bytes = row.backingFile.readBytes()
        assertTrue("Expected non-empty PNG bytes", bytes.size > 32)
        assertEquals(0x89.toByte(), bytes[0])
        assertEquals(0x50.toByte(), bytes[1])
        assertEquals(0x4E.toByte(), bytes[2])
        assertEquals(0x47.toByte(), bytes[3])
    }

    @Test
    fun existingOwnedRow_overwritesInPlaceWithoutCreatingDuplicates() = runTest {
        // Seed an existing owned cover.png row
        val existingUri = provider.seedRow(id = 77L, displayName = ScreensaverWriter.FILE_NAME)

        val bmp = testBitmap()
        val result = writer.write(bmp)
        bmp.recycle()

        assertTrue("Expected Success, got $result", result is ScreensaverWriteResult.Success)
        val success = result as ScreensaverWriteResult.Success
        assertEquals("MediaStore in-place openOutputStream(\"wt\")", success.writeMethod)
        assertEquals(existingUri.toString(), success.mediaStoreUri)
        assertEquals(1, provider.rows.size)
        assertEquals(0, provider.insertCount)
        assertEquals("wt", provider.rows[77L]!!.lastOpenMode)
        assertTrue(provider.rows[77L]!!.backingFile.length() > 32L)
    }

    @Test
    fun ownershipConflict_whenMediaStoreRenamesInsertToCover1_deletesStrayRowAndFlagsNotOwner() = runTest {
        provider.renameInsertedDisplayNameTo = "cover (1).png"

        val bmp = testBitmap()
        val result = writer.write(bmp)
        bmp.recycle()

        assertTrue("Expected Error, got $result", result is ScreensaverWriteResult.Error)
        val err = result as ScreensaverWriteResult.Error
        assertTrue(err.isNotOwnerError)
        assertEquals("MediaStoreNameConflictException", err.exceptionType)
        assertTrue("Stray renamed row must be deleted", provider.rows.isEmpty())
        assertEquals(1, provider.deleteCount)
    }

    @Test
    fun ownershipConflict_whenAndroid13RenamesOnPublishPendingZero_deletesStrayRowAndFlagsNotOwner() = runTest {
        provider.renamePublishedDisplayNameTo = "cover (1).png"

        val bmp = testBitmap()
        val result = writer.write(bmp)
        bmp.recycle()

        assertTrue("Expected Error, got $result", result is ScreensaverWriteResult.Error)
        val err = result as ScreensaverWriteResult.Error
        assertTrue(err.isNotOwnerError)
        assertEquals("MediaStoreNameConflictException", err.exceptionType)
        assertTrue("Stray renamed row after IS_PENDING=0 must be deleted", provider.rows.isEmpty())
        assertEquals(1, provider.deleteCount)
    }

    @Test
    fun recoverableSecurityException_cleansUpPendingRowAndFlagsNotOwner() = runTest {
        val icon = Icon.createWithBitmap(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent("android.settings.SETTINGS"),
            PendingIntent.FLAG_IMMUTABLE
        )
        val rse = RecoverableSecurityException(
            SecurityException("Not owner of cover.png"),
            "Modify cover.png",
            RemoteAction(icon, "Allow", "Allow modify", pendingIntent)
        )
        provider.openFileException = rse

        val bmp = testBitmap()
        val result = writer.write(bmp)
        bmp.recycle()

        assertTrue(result is ScreensaverWriteResult.Error)
        val err = result as ScreensaverWriteResult.Error
        assertTrue(err.isNotOwnerError)
        assertEquals("RecoverableSecurityException", err.exceptionType)
        assertTrue("Pending insert row must be cleaned up on RSE", provider.rows.isEmpty())
        assertEquals(1, provider.deleteCount)
    }

    @Test
    fun securityException_cleansUpPendingRowAndFlagsNotOwner() = runTest {
        provider.openFileException = SecurityException("Denied by Scoped Storage")

        val bmp = testBitmap()
        val result = writer.write(bmp)
        bmp.recycle()

        assertTrue(result is ScreensaverWriteResult.Error)
        val err = result as ScreensaverWriteResult.Error
        assertTrue(err.isNotOwnerError)
        assertEquals("SecurityException", err.exceptionType)
        assertTrue("Pending insert row must be cleaned up on SecurityException", provider.rows.isEmpty())
        assertEquals(1, provider.deleteCount)
    }

    @Test
    fun hasPlayOwnershipConflict_detectsUnownedDiskFileAndClearsWhenOwnedRowExists() {
        val primaryFile = ScreensaverWriter.getPrimaryOnyxScreensaverFile()
        primaryFile.parentFile?.mkdirs()

        // No file on disk => no conflict
        assertFalse(writer.hasPlayOwnershipConflict())

        // Un-owned file on disk without MediaStore row => conflict
        primaryFile.writeBytes(byteArrayOf(1, 2, 3, 4))
        assertTrue(writer.hasPlayOwnershipConflict())

        // Non-Play writer never reports Play ownership conflict
        val directWriter = ScreensaverWriter(context, isPlayFlavor = false)
        assertFalse(directWriter.hasPlayOwnershipConflict())

        // Once an owned MediaStore row exists => no conflict
        provider.seedRow(id = 10L, displayName = ScreensaverWriter.FILE_NAME)
        assertFalse(writer.hasPlayOwnershipConflict())
    }

    @Test
    @Config(sdk = [29])
    fun android10ScopedStorage_inspectAndWriteReportValidStatusFromMediaStoreWhenDirectFileUnavailable() = runTest {
        val primaryFile = ScreensaverWriter.getPrimaryOnyxScreensaverFile()
        primaryFile.delete()
        assertFalse("Precondition: direct file must not exist on disk", primaryFile.exists())

        val bmp = testBitmap()
        val result = writer.write(bmp)
        bmp.recycle()

        assertTrue("Expected Success on Android 10, got $result", result is ScreensaverWriteResult.Success)
        val success = result as ScreensaverWriteResult.Success
        assertTrue("Expected positive fileSizeBytes on API 29 even without FUSE File access", success.fileSizeBytes > 32L)

        // Direct File still does not exist, yet MediaStore inspection must report valid existing file
        assertFalse(primaryFile.exists())
        val status = writer.inspectExistingScreensaverFile()
        assertTrue("Expected inspectExistingScreensaverFile() to fall back to MediaStore on API 29", status.exists)
        assertEquals(primaryFile.absolutePath, status.absolutePath)
        assertEquals(success.fileSizeBytes, status.fileSizeBytes)

        // Thumbnail decode must also fall back to MediaStore stream when direct File is unavailable
        val thumb = writer.loadThumbnailBitmap(sampleSize = 2)
        try {
            val decoded = requireNotNull(thumb) {
                "Expected non-null thumbnail bitmap from MediaStore fallback"
            }
            assertTrue("Expected positive thumbnail dimensions", decoded.width > 0 && decoded.height > 0)
        } finally {
            thumb?.recycle()
        }
    }

    @Test
    fun cleanupRedundantScreensaverFiles_preservesKeepFilePathWhileDeletingOthers() {
        val dir = ScreensaverWriter.getDefaultScreensaverDirectory()
        dir.mkdirs()
        val activeFallbackFile = File(dir, ScreensaverWriter.FILE_NAME).apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val legacyRootDir = File(
            android.os.Environment.getExternalStorageDirectory(),
            ScreensaverWriter.SUBDIR_NAME
        ).apply { mkdirs() }
        val legacyRootFile = File(legacyRootDir, ScreensaverWriter.FILE_NAME).apply {
            writeBytes(byteArrayOf(5, 6, 7, 8))
        }
        try {
            ScreensaverWriter.cleanupRedundantScreensaverFiles(
                context = context,
                keepFilePath = activeFallbackFile.absolutePath
            )
            assertTrue(
                "Active fallback screensaver file must not be deleted when passed as keepFilePath",
                activeFallbackFile.exists()
            )
            assertFalse(
                "Legacy root /Screensaver/cover.png should still be cleaned up",
                legacyRootFile.exists()
            )

            // Without keepFilePath, redundant Pictures/Screensaver/cover.png is cleaned up normally
            ScreensaverWriter.cleanupRedundantScreensaverFiles(
                context = context,
                keepFilePath = null
            )
            assertFalse(
                "Redundant Pictures/Screensaver/cover.png should be deleted when not kept",
                activeFallbackFile.exists()
            )
        } finally {
            activeFallbackFile.delete()
            legacyRootFile.delete()
        }
    }

    @Test
    fun orphanedMediaStoreRow_isDeletedAndReplacedWithFreshInsert() = runTest {
        provider.seedRow(id = 99L, displayName = ScreensaverWriter.FILE_NAME)
        provider.orphanedIds.add(99L)

        val bmp = testBitmap()
        val result = writer.write(bmp)
        bmp.recycle()

        assertTrue("Expected orphaned MediaStore row recovery to succeed, got $result", result is ScreensaverWriteResult.Success)
        assertFalse("Orphaned row 99 must be deleted", provider.rows.containsKey(99L))
        assertEquals(1, provider.rows.size)
        assertEquals(1, provider.insertCount)
        assertEquals(1, provider.deleteCount)
        assertTrue(provider.rows.values.single().backingFile.length() > 32L)
    }

    data class FakeMediaRow(
        val id: Long,
        var displayName: String,
        val initialPending: Int,
        var currentPending: Int,
        val backingFile: File,
        var lastOpenMode: String? = null
    )

    class FakeMediaStoreProvider : ContentProvider() {
        lateinit var backingDir: File
        val rows = linkedMapOf<Long, FakeMediaRow>()
        val orphanedIds = mutableSetOf<Long>()
        var nextId = 1L
        var insertCount = 0
        var deleteCount = 0
        var renameInsertedDisplayNameTo: String? = null
        var renamePublishedDisplayNameTo: String? = null
        var openFileException: Throwable? = null

        fun seedRow(id: Long, displayName: String): Uri {
            val file = File(backingDir, "row_$id.png").apply { writeBytes(byteArrayOf(0)) }
            rows[id] = FakeMediaRow(id, displayName, 0, 0, file)
            if (nextId <= id) nextId = id + 1
            return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
        }

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor {
            val cols = projection ?: arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME)
            val cursor = MatrixCursor(cols)
            val idFromUri = runCatching { ContentUris.parseId(uri) }.getOrNull()?.takeIf { it >= 0 }
            val matched = if (idFromUri != null) {
                listOfNotNull(rows[idFromUri])
            } else {
                rows.values.filter { it.displayName == ScreensaverWriter.FILE_NAME }
            }
            for (row in matched) {
                val values = Array<Any?>(cols.size) { idx ->
                    when (cols[idx]) {
                        MediaStore.Images.Media._ID -> row.id
                        MediaStore.Images.Media.DISPLAY_NAME -> row.displayName
                        MediaStore.Images.Media.SIZE -> row.backingFile.length()
                        MediaStore.Images.Media.DATE_MODIFIED -> row.backingFile.lastModified() / 1000L
                        else -> null
                    }
                }
                cursor.addRow(values)
            }
            return cursor
        }

        override fun insert(uri: Uri, values: ContentValues?): Uri {
            insertCount++
            val id = nextId++
            val requestedName = values?.getAsString(MediaStore.Images.Media.DISPLAY_NAME) ?: ScreensaverWriter.FILE_NAME
            val actualName = renameInsertedDisplayNameTo ?: requestedName
            val pending = values?.getAsInteger(MediaStore.Images.Media.IS_PENDING) ?: 0
            val file = File(backingDir, "row_$id.png")
            rows[id] = FakeMediaRow(id, actualName, pending, pending, file)
            return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val id = ContentUris.parseId(uri)
            if (id in orphanedIds) {
                throw java.io.FileNotFoundException("Simulated orphaned MediaStore row $id")
            }
            openFileException?.let { throw it }
            val row = rows[id] ?: error("Missing row for $uri")
            row.lastOpenMode = mode
            row.backingFile.parentFile?.mkdirs()
            if (mode == "r") {
                return ParcelFileDescriptor.open(row.backingFile, ParcelFileDescriptor.MODE_READ_ONLY)
            }
            if (!row.backingFile.exists()) row.backingFile.createNewFile()
            return ParcelFileDescriptor.open(
                row.backingFile,
                ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_CREATE
            )
        }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
            val id = runCatching { ContentUris.parseId(uri) }.getOrNull() ?: return 0
            val row = rows[id] ?: return 0
            values?.getAsInteger(MediaStore.Images.Media.IS_PENDING)?.let { pending ->
                row.currentPending = pending
                if (pending == 0) {
                    renamePublishedDisplayNameTo?.let { row.displayName = it }
                }
            }
            return 1
        }

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            val id = runCatching { ContentUris.parseId(uri) }.getOrNull()
            return if (id != null && rows.remove(id) != null) {
                deleteCount++
                1
            } else {
                0
            }
        }

        override fun getType(uri: Uri): String = ScreensaverWriter.MIME_TYPE_PNG
    }
}
