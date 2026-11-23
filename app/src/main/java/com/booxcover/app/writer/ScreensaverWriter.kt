package com.booxcover.app.writer

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.booxcover.app.BuildConfig
import com.booxcover.app.R
import com.booxcover.app.localization.AppLocalization
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

data class ScreensaverFileStatus(
    val exists: Boolean,
    val absolutePath: String,
    val fileSizeBytes: Long,
    val lastModifiedMillis: Long
)

sealed class ScreensaverWriteResult {
    data class Success(
        val filePath: String,
        val fileSizeBytes: Long,
        val writeMethod: String,
        val mediaStoreUri: String?,
        val scannedUri: String?,
        val elapsedMs: Long
    ) : ScreensaverWriteResult()

    data class Error(
        val reason: String,
        val exceptionType: String? = null,
        val isNotOwnerError: Boolean = false
    ) : ScreensaverWriteResult()
}

class ScreensaverWriter(
    private val context: Context,
    private val isPlayFlavor: Boolean = BuildConfig.FLAVOR_DISTRIBUTION.equals("play", ignoreCase = true)
) {

    companion object {
        private const val TAG = "ScreensaverWriter"
        const val SUBDIR_NAME = "Screensaver"
        const val FILE_NAME = "cover.png"
        const val DISPLAY_RELATIVE_PATH = "Pictures/cover.png"
        const val MIME_TYPE_PNG = "image/png"

        private fun logWarn(msg: String) {
            try {
                Log.w(TAG, msg)
            } catch (_: Throwable) {
                // Safe no-op in JVM unit tests
            }
        }

        /**
         * Resolves the primary Onyx system screensaver directory:
         * /storage/emulated/0/Pictures
         */
        fun getPrimaryOnyxScreensaverDirectory(): File {
            return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        }

        /**
         * Resolves the primary Onyx system screensaver file:
         * /storage/emulated/0/Pictures/cover.png
         */
        fun getPrimaryOnyxScreensaverFile(): File {
            return File(getPrimaryOnyxScreensaverDirectory(), FILE_NAME)
        }

        /**
         * Resolves the legacy fallback screensaver directory in Pictures:
         * /storage/emulated/0/Pictures/Screensaver
         */
        fun getDefaultScreensaverDirectory(): File {
            val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            return File(picturesDir, SUBDIR_NAME)
        }

        /**
         * Resolves the legacy fallback screensaver file in Pictures:
         * /storage/emulated/0/Pictures/Screensaver/cover.png
         */
        fun getDefaultScreensaverFile(): File {
            return File(getDefaultScreensaverDirectory(), FILE_NAME)
        }

        /**
         * Cleans up redundant legacy mirror files so only a single cover.png appears
         * in the Boox Screensaver picker for the active build flavor.
         */
        fun cleanupRedundantScreensaverFiles(
            context: Context,
            isPlayFlavor: Boolean = BuildConfig.FLAVOR_DISTRIBUTION.equals("play", ignoreCase = true),
            keepFilePath: String? = null
        ) {
            val normalizedKeepPath = keepFilePath?.let {
                try {
                    File(it).canonicalPath
                } catch (_: Exception) {
                    File(it).absolutePath
                }
            }
            fun isKeptFile(file: File): Boolean {
                if (normalizedKeepPath == null) return false
                val candidate = try {
                    file.canonicalPath
                } catch (_: Exception) {
                    file.absolutePath
                }
                return candidate == normalizedKeepPath
            }

            val legacyRootFile = File(File(Environment.getExternalStorageDirectory(), SUBDIR_NAME), FILE_NAME)
            val defaultScreensaverFile = getDefaultScreensaverFile()
            val keepDefaultScreensaver = isKeptFile(defaultScreensaverFile)
            val redundantFiles = listOf(
                legacyRootFile,                 // legacy /Screensaver/cover.png
                defaultScreensaverFile          // Pictures/Screensaver/cover.png (all flavors now write Pictures/cover.png)
            ).filterNot { isKeptFile(it) }

            if (!keepDefaultScreensaver) {
                try {
                    context.contentResolver.delete(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        "${MediaStore.Images.Media.RELATIVE_PATH} = ? AND ${MediaStore.Images.Media.DISPLAY_NAME} = ?",
                        arrayOf("${Environment.DIRECTORY_PICTURES}/$SUBDIR_NAME/", FILE_NAME)
                    )
                } catch (_: Exception) {}
            }
            val pathsToScan = mutableListOf<String>()
            for (targetFile in redundantFiles) {
                try {
                    if (targetFile.exists()) {
                        targetFile.delete()
                        pathsToScan.add(targetFile.absolutePath)
                    }
                } catch (_: Exception) {}
            }
            if (!isPlayFlavor && !keepDefaultScreensaver) {
                try {
                    val dir = getDefaultScreensaverDirectory()
                    if (dir.exists() && dir.isDirectory && dir.list()?.isEmpty() == true) {
                        dir.delete()
                    }
                } catch (_: Exception) {}
            }

            val mediaStoreDataTargets = listOf(legacyRootFile).filterNot { isKeptFile(it) }
            if (mediaStoreDataTargets.isNotEmpty()) {
                try {
                    val resolver = context.contentResolver
                    val whereClause = mediaStoreDataTargets.joinToString(" OR ") { "${MediaStore.Images.Media.DATA} = ?" }
                    val whereArgs = mediaStoreDataTargets.map { it.absolutePath }.toTypedArray()
                    resolver.delete(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        whereClause,
                        whereArgs
                    )
                } catch (_: Exception) {}
            }

            if (pathsToScan.isNotEmpty()) {
                try {
                    MediaScannerConnection.scanFile(
                        context,
                        pathsToScan.toTypedArray(),
                        Array(pathsToScan.size) { MIME_TYPE_PNG },
                        null
                    )
                } catch (_: Exception) {}
            }
        }

        /**
         * Inspects the on-disk status of a target screensaver file.
         */
        fun inspectScreensaverFile(targetFile: File = getDefaultScreensaverFile()): ScreensaverFileStatus {
            val exists = targetFile.exists() && targetFile.isFile
            return ScreensaverFileStatus(
                exists = exists,
                absolutePath = targetFile.absolutePath,
                fileSizeBytes = if (exists) targetFile.length() else 0L,
                lastModifiedMillis = if (exists) targetFile.lastModified() else 0L
            )
        }

        /**
         * Streaming RGB PNG encoder (zlib BEST_SPEED, opaque RGB) processing in 64-row strips.
         * Keeps working RAM under ~2 MB even on 13.3" panels while producing a standard multi-IDAT PNG.
         */
        internal fun encodeRgbStripsToPng(
            width: Int,
            height: Int,
            out: OutputStream,
            readStripPixels: (y: Int, stripHeight: Int, dest: IntArray) -> Unit
        ): Boolean {
            if (width <= 0 || height <= 0) return false
            val stripRows = 64.coerceAtMost(height)
            val pixelStrip = IntArray(width * stripRows)
            val rawRowBytes = width * 3 + 1
            val rawStrip = ByteArray(rawRowBytes * stripRows)
            val compBuf = ByteArray(65536)
            val crc = java.util.zip.CRC32()
            val headerBuf = ByteArray(8)
            val crcBuf = ByteArray(4)
            val idatType = "IDAT".toByteArray(Charsets.US_ASCII)

            fun writeIntBE(buf: ByteArray, offset: Int, value: Int) {
                buf[offset] = (value ushr 24).toByte()
                buf[offset + 1] = (value ushr 16).toByte()
                buf[offset + 2] = (value ushr 8).toByte()
                buf[offset + 3] = value.toByte()
            }

            fun writeChunk(typeBytes: ByteArray, data: ByteArray, length: Int) {
                writeIntBE(headerBuf, 0, length)
                System.arraycopy(typeBytes, 0, headerBuf, 4, 4)
                out.write(headerBuf, 0, 8)
                if (length > 0) {
                    out.write(data, 0, length)
                }
                crc.reset()
                crc.update(typeBytes, 0, 4)
                if (length > 0) {
                    crc.update(data, 0, length)
                }
                writeIntBE(crcBuf, 0, crc.value.toInt())
                out.write(crcBuf, 0, 4)
            }

            val deflater = java.util.zip.Deflater(java.util.zip.Deflater.BEST_SPEED)
            try {
                // PNG magic signature + IHDR chunk
                out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
                val ihdr = java.nio.ByteBuffer.allocate(13).putInt(width).putInt(height)
                    .put(8).put(2).put(0).put(0).put(0).array()
                writeChunk("IHDR".toByteArray(Charsets.US_ASCII), ihdr, ihdr.size)

                var y = 0
                while (y < height) {
                    val rows = minOf(stripRows, height - y)
                    readStripPixels(y, rows, pixelStrip)
                    var p = 0
                    var i = 0
                    repeat(rows) {
                        rawStrip[p++] = 0 // Filter type 0 (None)
                        repeat(width) {
                            val px = pixelStrip[i++]
                            rawStrip[p++] = (px shr 16).toByte()
                            rawStrip[p++] = (px shr 8).toByte()
                            rawStrip[p++] = px.toByte()
                        }
                    }
                    deflater.setInput(rawStrip, 0, p)
                    while (!deflater.needsInput()) {
                        val n = deflater.deflate(compBuf)
                        if (n > 0) {
                            writeChunk(idatType, compBuf, n)
                        } else {
                            break
                        }
                    }
                    y += rows
                }

                deflater.finish()
                while (!deflater.finished()) {
                    val n = deflater.deflate(compBuf)
                    if (n > 0) {
                        writeChunk(idatType, compBuf, n)
                    } else if (deflater.needsInput()) {
                        break
                    }
                }

                writeChunk("IEND".toByteArray(Charsets.US_ASCII), ByteArray(0), 0)
                return true
            } finally {
                deflater.end()
            }
        }

        /**
         * Fast PNG encoder (zlib BEST_SPEED, opaque RGB). Android's Bitmap.compress(PNG) takes ~1.5s
         * on this hardware; this streams 64-row strips to stay memory-safe while remaining several times faster.
         */
        fun writeFastPng(bitmap: Bitmap, out: OutputStream): Boolean {
            var bytesWritten = false
            val trackingOut = object : OutputStream() {
                override fun write(b: Int) {
                    bytesWritten = true
                    out.write(b)
                }

                override fun write(b: ByteArray, off: Int, len: Int) {
                    if (len > 0) bytesWritten = true
                    out.write(b, off, len)
                }

                override fun flush() {
                    out.flush()
                }
            }
            return try {
                encodeRgbStripsToPng(bitmap.width, bitmap.height, trackingOut) { y, rows, dest ->
                    bitmap.getPixels(dest, 0, bitmap.width, 0, y, bitmap.width, rows)
                }
            } catch (_: Exception) {
                if (!bytesWritten) {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                } else {
                    false
                }
            }
        }

        /**
         * Atomic file writer: writes to a temporary file, calls fsync on the kernel file descriptor,
         * and safely replaces the target file.
         */
        fun writeAtomicStreamToDirectory(
            targetDir: File,
            fileName: String = FILE_NAME,
            writeContent: (OutputStream) -> Boolean
        ): File {
            if (!targetDir.exists() && !targetDir.mkdirs()) {
                throw IOException("Failed to create target directory: ${targetDir.absolutePath}")
            }

            val pid = try {
                android.os.Process.myPid()
            } catch (_: Throwable) {
                0
            }
            val tmpFile = File(targetDir, "$fileName.$pid.tmp")
            val targetFile = File(targetDir, fileName)

            try {
                FileOutputStream(tmpFile).use { fos ->
                    BufferedOutputStream(fos, 65536).use { bos ->
                        val success = writeContent(bos)
                        bos.flush()
                        if (!success) {
                            throw IOException("writeContent lambda returned false")
                        }
                        try {
                            fos.fd.sync()
                        } catch (_: IOException) {
                            // Some virtual/FUSE filesystems do not support fsync
                        }
                    }
                }

                if (!tmpFile.renameTo(targetFile)) {
                    if (targetFile.exists()) {
                        targetFile.delete()
                    }
                    if (!tmpFile.renameTo(targetFile)) {
                        tmpFile.copyTo(targetFile, overwrite = true)
                    }
                }
                return targetFile
            } finally {
                if (tmpFile.exists()) {
                    try {
                        tmpFile.delete()
                    } catch (_: Exception) {}
                }
            }
        }
    }

    /**
     * Inspects the default target screensaver file on disk.
     * Checks the primary Onyx screensaver path (/storage/emulated/0/Pictures/cover.png) first,
     * falling back to owned MediaStore metadata on Play Android 10+ (where Scoped Storage hides
     * direct File.exists() on API 29 without FUSE pass-through) and then Pictures/Screensaver/cover.png.
     */
    fun inspectExistingScreensaverFile(): ScreensaverFileStatus {
        val primaryFile = getPrimaryOnyxScreensaverFile()
        val primary = inspectScreensaverFile(primaryFile)
        if (primary.exists && primary.fileSizeBytes > 0L) {
            return primary
        }
        if (isPlayFlavor) {
            val mediaStatus = try {
                queryExistingMediaStoreStatus(primaryFile.absolutePath)
            } catch (_: Exception) {
                null
            }
            if (mediaStatus != null) {
                return mediaStatus
            }
        }
        return inspectScreensaverFile(getDefaultScreensaverFile())
    }

    /**
     * Returns true in Play (Scoped Storage) builds when `/sdcard/Pictures/cover.png` already exists
     * on disk without an owned MediaStore row (e.g., left behind by an uninstalled GitHub install),
     * meaning in-place MediaStore writes will be blocked until the user clears or replaces that file.
     */
    fun hasPlayOwnershipConflict(): Boolean {
        if (!isPlayFlavor) return false
        return try {
            val primary = inspectScreensaverFile(getPrimaryOnyxScreensaverFile())
            if (!primary.exists || primary.fileSizeBytes <= 0L) return false
            queryExistingMediaStoreUri() == null
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Decodes a compact thumbnail of the active cover.png file for UI preview strips.
     */
    fun loadThumbnailBitmap(sampleSize: Int = 8): Bitmap? {
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize.coerceAtLeast(1)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val status = inspectExistingScreensaverFile()
        if (status.exists) {
            try {
                BitmapFactory.decodeFile(status.absolutePath, opts)?.let { return it }
            } catch (_: Exception) {}
        }
        try {
            val uri = queryExistingMediaStoreUri()
            if (uri != null) {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    return BitmapFactory.decodeStream(stream, null, opts)
                }
            }
        } catch (_: Exception) {}
        return null
    }

    private fun queryExistingMediaStoreUri(): android.net.Uri? {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME)
        val selection = "(${MediaStore.Images.Media.RELATIVE_PATH} = ? OR ${MediaStore.Images.Media.DATA} = ?) AND ${MediaStore.Images.Media.DISPLAY_NAME} = ?"
        val selectionArgs = arrayOf(
            "${Environment.DIRECTORY_PICTURES}/",
            getPrimaryOnyxScreensaverFile().absolutePath,
            FILE_NAME
        )
        context.contentResolver.query(collection, projection, selection, selectionArgs, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID))
                return ContentUris.withAppendedId(collection, id)
            }
        }
        return null
    }

    private fun queryExistingMediaStoreStatus(primaryPath: String): ScreensaverFileStatus? {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_MODIFIED
        )
        val selection = "(${MediaStore.Images.Media.RELATIVE_PATH} = ? OR ${MediaStore.Images.Media.DATA} = ?) AND ${MediaStore.Images.Media.DISPLAY_NAME} = ?"
        val selectionArgs = arrayOf(
            "${Environment.DIRECTORY_PICTURES}/",
            primaryPath,
            FILE_NAME
        )
        context.contentResolver.query(collection, projection, selection, selectionArgs, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID))
                val uri = ContentUris.withAppendedId(collection, id)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
                var sizeBytes = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                if (sizeBytes <= 0L) {
                    sizeBytes = try {
                        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                            afd.length.takeIf { it > 0L } ?: 0L
                        } ?: 0L
                    } catch (_: Exception) {
                        0L
                    }
                }
                if (sizeBytes <= 0L) return null
                val dateIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
                val dateModifiedSec = if (dateIdx >= 0 && !cursor.isNull(dateIdx)) cursor.getLong(dateIdx) else 0L
                val lastModifiedMillis = if (dateModifiedSec > 0L) dateModifiedSec * 1000L else 0L
                return ScreensaverFileStatus(
                    exists = true,
                    absolutePath = primaryPath,
                    fileSizeBytes = sizeBytes,
                    lastModifiedMillis = lastModifiedMillis
                )
            }
        }
        return null
    }

    private fun queryMediaStoreSizeBytes(uri: android.net.Uri): Long {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.Images.Media.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else 0L
            } ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    /**
     * Writes the given screensaver Bitmap to /storage/emulated/0/Pictures/cover.png
     * (via MediaStore on Play Android 10+ builds, or direct atomic write otherwise).
     */
    suspend fun write(bitmap: Bitmap): ScreensaverWriteResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()

        if (isPlayFlavor) {
            writePlayMediaStore(bitmap, startTime)
        } else {
            writeDirectAtomic(bitmap, startTime)
        }
    }

    private fun writeDirectAtomic(bitmap: Bitmap, startTime: Long): ScreensaverWriteResult {
        val localized = AppLocalization.localizedContext(context)
        return try {
            // Write primarily to /storage/emulated/0/Pictures/cover.png
            val primaryDir = getPrimaryOnyxScreensaverDirectory()
            val targetFile = try {
                writeAtomicStreamToDirectory(primaryDir, FILE_NAME) { out ->
                    writeFastPng(bitmap, out)
                }
            } catch (e: Exception) {
                logWarn("Primary Pictures/cover.png write failed (${e.javaClass.simpleName}); falling back to Pictures/Screensaver")
                // Fallback to Pictures/Screensaver if Pictures/cover.png cannot be written
                val defaultDir = getDefaultScreensaverDirectory()
                writeAtomicStreamToDirectory(defaultDir, FILE_NAME) { out ->
                    writeFastPng(bitmap, out)
                }
            }

            // Fire-and-forget media scan on the single primary screensaver file
            try {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(targetFile.absolutePath),
                    arrayOf(MIME_TYPE_PNG),
                    null
                )
            } catch (_: Exception) {}

            ScreensaverWriteResult.Success(
                filePath = targetFile.absolutePath,
                fileSizeBytes = targetFile.length(),
                writeMethod = "Atomic stream ($FILE_NAME.tmp -> $FILE_NAME)",
                mediaStoreUri = null,
                scannedUri = null,
                elapsedMs = System.currentTimeMillis() - startTime
            )
        } catch (e: Exception) {
            ScreensaverWriteResult.Error(
                reason = localized.getString(R.string.writer_error_atomic_failed, e.message.orEmpty()),
                exceptionType = e.javaClass.simpleName,
                isNotOwnerError = false
            )
        }
    }

    private fun writePlayMediaStore(
        bitmap: Bitmap,
        startTime: Long,
        allowOrphanRetry: Boolean = true
    ): ScreensaverWriteResult {
        val localized = AppLocalization.localizedContext(context)
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val relativePath = "${Environment.DIRECTORY_PICTURES}/"

        val existingUri: android.net.Uri? = try {
            queryExistingMediaStoreUri()
        } catch (e: Exception) {
            return ScreensaverWriteResult.Error(
                reason = localized.getString(R.string.writer_error_mediastore_query, e.message.orEmpty()),
                exceptionType = e.javaClass.simpleName
            )
        }

        val targetUri: android.net.Uri
        var isNewInsert = false

        fun queryDisplayName(uri: android.net.Uri): String? {
            return try {
                context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.Images.Media.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            } catch (_: Exception) {
                null
            }
        }

        if (existingUri != null) {
            targetUri = existingUri
        } else {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, FILE_NAME)
                put(MediaStore.Images.Media.MIME_TYPE, MIME_TYPE_PNG)
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }

            val inserted = try {
                context.contentResolver.insert(collection, values)
            } catch (e: Exception) {
                return ScreensaverWriteResult.Error(
                    reason = localized.getString(R.string.writer_error_mediastore_insert, e.message.orEmpty()),
                    exceptionType = e.javaClass.simpleName
                )
            } ?: return ScreensaverWriteResult.Error(
                reason = localized.getString(R.string.writer_error_mediastore_null_uri),
                exceptionType = "NullUriException"
            )

            // Ownership check (Android 10-12): MediaStore may rename on insert if un-owned cover.png exists
            val actualDisplayName = queryDisplayName(inserted)
            if (actualDisplayName != null && actualDisplayName != FILE_NAME) {
                // Delete the unwanted renamed row
                try {
                    context.contentResolver.delete(inserted, null, null)
                } catch (_: Exception) {}

                return ScreensaverWriteResult.Error(
                    reason = localized.getString(
                        R.string.writer_error_mediastore_not_owner,
                        FILE_NAME,
                        actualDisplayName
                    ),
                    exceptionType = "MediaStoreNameConflictException",
                    isNotOwnerError = true
                )
            }

            targetUri = inserted
            isNewInsert = true
        }

        fun cleanupFailedPendingInsert() {
            if (isNewInsert) {
                try {
                    context.contentResolver.delete(targetUri, null, null)
                } catch (_: Exception) {}
            }
        }

        fun recoverOrphanedRowAndRetry(): ScreensaverWriteResult? {
            if (isNewInsert || !allowOrphanRetry) return null
            logWarn("Existing MediaStore row $targetUri appears orphaned; removing stale row and retrying fresh insert")
            try {
                context.contentResolver.delete(targetUri, null, null)
            } catch (_: Exception) {}
            return writePlayMediaStore(bitmap, startTime, allowOrphanRetry = false)
        }

        // Overwrite target URI in-place using "wt"
        var writtenBytes = 0L
        try {
            val rawOut = context.contentResolver.openOutputStream(targetUri, "wt")
            if (rawOut == null) {
                recoverOrphanedRowAndRetry()?.let { return it }
                cleanupFailedPendingInsert()
                return ScreensaverWriteResult.Error(
                    localized.getString(R.string.writer_error_open_stream_failed, targetUri.toString())
                )
            }
            rawOut.use { stream ->
                val countingOut = object : OutputStream() {
                    override fun write(b: Int) {
                        stream.write(b)
                        writtenBytes++
                    }

                    override fun write(b: ByteArray, off: Int, len: Int) {
                        stream.write(b, off, len)
                        writtenBytes += len
                    }

                    override fun flush() {
                        stream.flush()
                    }
                }
                BufferedOutputStream(countingOut, 65536).use { out ->
                    val encoded = writeFastPng(bitmap, out)
                    out.flush()
                    if (!encoded) {
                        cleanupFailedPendingInsert()
                        return ScreensaverWriteResult.Error(
                            localized.getString(R.string.writer_error_compression_failed)
                        )
                    }
                }
            }

            if (isNewInsert) {
                val publishValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                context.contentResolver.update(targetUri, publishValues, null, null)

                // Ownership check (Android 13+): MediaProvider keeps DISPLAY_NAME="cover.png" while
                // IS_PENDING=1 (.pending-*-cover.png) and only renames to "cover (1).png" on publish.
                val publishedDisplayName = queryDisplayName(targetUri)
                if (publishedDisplayName != null && publishedDisplayName != FILE_NAME) {
                    cleanupFailedPendingInsert()
                    return ScreensaverWriteResult.Error(
                        reason = localized.getString(
                            R.string.writer_error_mediastore_not_owner,
                            FILE_NAME,
                            publishedDisplayName
                        ),
                        exceptionType = "MediaStoreNameConflictException",
                        isNotOwnerError = true
                    )
                }
            }
        } catch (fnfe: FileNotFoundException) {
            recoverOrphanedRowAndRetry()?.let { return it }
            cleanupFailedPendingInsert()
            return ScreensaverWriteResult.Error(
                reason = localized.getString(R.string.writer_error_mediastore_write, fnfe.message.orEmpty()),
                exceptionType = fnfe.javaClass.simpleName
            )
        } catch (rse: RecoverableSecurityException) {
            cleanupFailedPendingInsert()
            return ScreensaverWriteResult.Error(
                reason = localized.getString(
                    R.string.writer_error_mediastore_rse,
                    FILE_NAME,
                    rse.message.orEmpty()
                ),
                exceptionType = "RecoverableSecurityException",
                isNotOwnerError = true
            )
        } catch (se: SecurityException) {
            cleanupFailedPendingInsert()
            return ScreensaverWriteResult.Error(
                reason = localized.getString(
                    R.string.writer_error_mediastore_sec,
                    FILE_NAME,
                    se.message.orEmpty()
                ),
                exceptionType = se.javaClass.simpleName,
                isNotOwnerError = true
            )
        } catch (e: Exception) {
            cleanupFailedPendingInsert()
            return ScreensaverWriteResult.Error(
                reason = localized.getString(R.string.writer_error_mediastore_write, e.message.orEmpty()),
                exceptionType = e.javaClass.simpleName
            )
        }

        val targetFile = getPrimaryOnyxScreensaverFile()
        try {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(targetFile.absolutePath),
                arrayOf(MIME_TYPE_PNG),
                null
            )
        } catch (_: Exception) {}
        val diskLength = if (targetFile.exists()) targetFile.length() else 0L
        val fileLength = when {
            diskLength > 0L -> diskLength
            else -> queryMediaStoreSizeBytes(targetUri).takeIf { it > 0L } ?: writtenBytes
        }

        return ScreensaverWriteResult.Success(
            filePath = targetFile.absolutePath,
            fileSizeBytes = fileLength,
            writeMethod = if (isNewInsert) "MediaStore.insert + openOutputStream(\"wt\")" else "MediaStore in-place openOutputStream(\"wt\")",
            mediaStoreUri = targetUri.toString(),
            scannedUri = targetUri.toString(),
            elapsedMs = System.currentTimeMillis() - startTime
        )
    }
}
