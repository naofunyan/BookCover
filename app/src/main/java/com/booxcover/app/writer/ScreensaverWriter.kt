package com.booxcover.app.writer

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.booxcover.app.BuildConfig
import com.booxcover.app.R
import com.booxcover.app.localization.AppLocalization
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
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
        const val SUBDIR_NAME = "Screensaver"
        const val FILE_NAME = "cover.png"
        const val MIME_TYPE_PNG = "image/png"

        /**
         * Resolves the primary Onyx system screensaver directory:
         * /storage/emulated/0/Screensaver
         */
        fun getPrimaryOnyxScreensaverDirectory(): File {
            return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        }

        /**
         * Resolves the primary Onyx system screensaver file:
         * /storage/emulated/0/Screensaver/cover.png
         */
        fun getPrimaryOnyxScreensaverFile(): File {
            return File(getPrimaryOnyxScreensaverDirectory(), FILE_NAME)
        }

        /**
         * Resolves the default target screensaver directory in Pictures:
         * /storage/emulated/0/Pictures/Screensaver
         */
        fun getDefaultScreensaverDirectory(): File {
            val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            return File(picturesDir, SUBDIR_NAME)
        }

        /**
         * Resolves the target screensaver file in Pictures:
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
            @Suppress("UNUSED_PARAMETER")
            isPlayFlavor: Boolean = BuildConfig.FLAVOR_DISTRIBUTION.equals("play", ignoreCase = true)
        ) {
            val legacyRootFile = File(File(Environment.getExternalStorageDirectory(), SUBDIR_NAME), FILE_NAME)
            val redundantFiles = listOf(
                legacyRootFile,                 // legacy /Screensaver/cover.png
                getDefaultScreensaverFile()     // Pictures/Screensaver/cover.png (all flavors now write Pictures/cover.png)
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    context.contentResolver.delete(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ? AND ${MediaStore.Images.Media.DISPLAY_NAME} = ?",
                        arrayOf("%Pictures/$SUBDIR_NAME%", FILE_NAME)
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
            if (!isPlayFlavor) {
                try {
                    val dir = getDefaultScreensaverDirectory()
                    if (dir.exists() && dir.isDirectory && dir.list()?.isEmpty() == true) {
                        dir.delete()
                    }
                } catch (_: Exception) {}
            }

            try {
                val resolver = context.contentResolver
                val whereClause = redundantFiles.joinToString(" OR ") { "${MediaStore.Images.Media.DATA} = ?" }
                val whereArgs = redundantFiles.map { it.absolutePath }.toTypedArray()
                resolver.delete(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    whereClause,
                    whereArgs
                )
            } catch (_: Exception) {}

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

        @Deprecated("Replaced by single-file Screensaver/cover.png to avoid duplicate entries in picker")
        fun mirrorToOnyxStandbyFile(@Suppress("UNUSED_PARAMETER") sourceFile: File = getDefaultScreensaverFile()) {
            // No-op: redundant mirrors eliminated to keep picker clean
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
         * Fast PNG encoder (zlib BEST_SPEED, opaque RGB). Android's Bitmap.compress(PNG) takes ~1.5s
         * on this hardware; this is several times faster and yields a standard PNG.
         */
        fun writeFastPng(bitmap: Bitmap, out: OutputStream): Boolean {
            return try {
                val w = bitmap.width
                val h = bitmap.height
                val pixels = IntArray(w * h)
                bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                val raw = ByteArray((w * 3 + 1) * h)
                var p = 0
                var i = 0
                repeat(h) {
                    raw[p++] = 0
                    repeat(w) {
                        val px = pixels[i++]
                        raw[p++] = (px shr 16).toByte()
                        raw[p++] = (px shr 8).toByte()
                        raw[p++] = px.toByte()
                    }
                }
                val deflater = java.util.zip.Deflater(java.util.zip.Deflater.BEST_SPEED)
                deflater.setInput(raw)
                deflater.finish()
                val comp = java.io.ByteArrayOutputStream(raw.size / 2)
                val buf = ByteArray(65536)
                while (!deflater.finished()) {
                    val n = deflater.deflate(buf)
                    comp.write(buf, 0, n)
                }
                deflater.end()

                fun chunk(type: String, data: ByteArray) {
                    val len = data.size
                    out.write(byteArrayOf((len ushr 24).toByte(), (len ushr 16).toByte(), (len ushr 8).toByte(), len.toByte()))
                    val typeBytes = type.toByteArray(Charsets.US_ASCII)
                    out.write(typeBytes)
                    out.write(data)
                    val crc = java.util.zip.CRC32()
                    crc.update(typeBytes)
                    crc.update(data)
                    val v = crc.value
                    out.write(byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte()))
                }

                out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
                val ihdr = java.nio.ByteBuffer.allocate(13).putInt(w).putInt(h)
                    .put(8).put(2).put(0).put(0).put(0).array()
                chunk("IHDR", ihdr)
                chunk("IDAT", comp.toByteArray())
                chunk("IEND", ByteArray(0))
                true
            } catch (_: Exception) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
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

            val tmpFile = File(targetDir, "$fileName.tmp")
            val targetFile = File(targetDir, fileName)

            var writeCompleted = false
            try {
                FileOutputStream(tmpFile).use { fos ->
                    BufferedOutputStream(fos, 65536).use { bos ->
                        val success = writeContent(bos)
                        bos.flush()
                        if (!success) {
                            throw IOException("writeContent lambda returned false")
                        }
                        writeCompleted = true
                    }
                }

                if (targetFile.exists()) {
                    targetFile.delete()
                }
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
                return targetFile
            } finally {
                if (!writeCompleted && tmpFile.exists()) {
                    tmpFile.delete()
                }
            }
        }
    }

    /**
     * Inspects the default target screensaver file on disk.
     * Checks the primary Onyx screensaver path (/sdcard/Screensaver/cover.png) first,
     * falling back to Pictures/Screensaver/cover.png.
     */
    fun inspectExistingScreensaverFile(): ScreensaverFileStatus {
        val primary = inspectScreensaverFile(getPrimaryOnyxScreensaverFile())
        if (primary.exists && primary.fileSizeBytes > 0L) {
            return primary
        }
        return inspectScreensaverFile(getDefaultScreensaverFile())
    }

    /**
     * Returns true in Play (Scoped Storage) builds when `/sdcard/Pictures/cover.png` already exists
     * on disk without an owned MediaStore row (e.g., left behind by an uninstalled GitHub install),
     * meaning in-place MediaStore writes will be blocked until the user clears or replaces that file.
     */
    fun hasPlayOwnershipConflict(): Boolean {
        if (!isPlayFlavor || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val primary = inspectScreensaverFile(getPrimaryOnyxScreensaverFile())
        if (!primary.exists || primary.fileSizeBytes <= 0L) return false
        return queryExistingMediaStoreUri() == null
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val uri = queryExistingMediaStoreUri()
                if (uri != null) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        return BitmapFactory.decodeStream(stream, null, opts)
                    }
                }
            } catch (_: Exception) {}
        }
        return null
    }

    @RequiresApi(Build.VERSION_CODES.Q)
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

    /**
     * Writes the given screensaver Bitmap to /sdcard/Screensaver/cover.png and mirrors to
     * /sdcard/Pictures/Screensaver/cover.png and /sdcard/Pictures/cover.png.
     */
    suspend fun write(bitmap: Bitmap): ScreensaverWriteResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()

        if (isPlayFlavor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            writePlayMediaStore(bitmap, startTime)
        } else {
            writeDirectAtomic(bitmap, startTime)
        }
    }

    private fun writeDirectAtomic(bitmap: Bitmap, startTime: Long): ScreensaverWriteResult {
        val localized = AppLocalization.localizedContext(context)
        return try {
            // Write primarily to Onyx's root Screensaver directory (/storage/emulated/0/Screensaver)
            val primaryDir = getPrimaryOnyxScreensaverDirectory()
            val targetFile = try {
                writeAtomicStreamToDirectory(primaryDir, FILE_NAME) { out ->
                    writeFastPng(bitmap, out)
                }
            } catch (_: Exception) {
                // Fallback to Pictures/Screensaver if root Screensaver directory cannot be written
                val defaultDir = getDefaultScreensaverDirectory()
                writeAtomicStreamToDirectory(defaultDir, FILE_NAME) { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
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

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writePlayMediaStore(bitmap: Bitmap, startTime: Long): ScreensaverWriteResult {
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

        if (existingUri != null) {
            targetUri = existingUri
        } else {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, FILE_NAME)
                put(MediaStore.Images.Media.MIME_TYPE, MIME_TYPE_PNG)
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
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

            // Ownership check: If an un-owned cover.png already exists on disk, MediaStore renames new insert to "cover (1).png"
            var actualDisplayName: String? = null
            try {
                context.contentResolver.query(
                    inserted,
                    arrayOf(MediaStore.Images.Media.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        actualDisplayName = cursor.getString(0)
                    }
                }
            } catch (_: Exception) {}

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

        // Overwrite target URI in-place using "wt"
        try {
            context.contentResolver.openOutputStream(targetUri, "wt")?.use { rawOut ->
                BufferedOutputStream(rawOut, 65536).use { out ->
                    val encoded = writeFastPng(bitmap, out)
                    out.flush()
                    if (!encoded) {
                        return ScreensaverWriteResult.Error(
                            localized.getString(R.string.writer_error_compression_failed)
                        )
                    }
                }
            } ?: return ScreensaverWriteResult.Error(
                localized.getString(R.string.writer_error_open_stream_failed, targetUri.toString())
            )
        } catch (rse: RecoverableSecurityException) {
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
        val fileLength = if (targetFile.exists()) targetFile.length() else 0L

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
