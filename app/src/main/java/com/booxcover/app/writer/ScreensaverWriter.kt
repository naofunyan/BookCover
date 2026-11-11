package com.booxcover.app.writer

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.booxcover.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds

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
        const val SCAN_TIMEOUT_MS = 1500L

        /**
         * Resolves the default target screensaver directory in standard external storage:
         * /storage/emulated/0/Pictures/Screensaver
         */
        fun getDefaultScreensaverDirectory(): File {
            val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            return File(picturesDir, SUBDIR_NAME)
        }

        /**
         * Resolves the default target screensaver file:
         * /storage/emulated/0/Pictures/Screensaver/cover.png
         */
        fun getDefaultScreensaverFile(): File {
            return File(getDefaultScreensaverDirectory(), FILE_NAME)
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
         * Atomic file writer: writes to a temporary file, calls fsync on the kernel file descriptor,
         * and atomically moves it to the target file using REPLACE_EXISTING.
         * If writing fails, any pre-existing target file remains intact and the temp file is cleaned up.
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
                    val success = writeContent(fos)
                    fos.flush()
                    fos.fd.sync()
                    if (!success) {
                        throw IOException("writeContent lambda returned false")
                    }
                    writeCompleted = true
                }

                Files.move(
                    tmpFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
                return targetFile
            } finally {
                if (!writeCompleted && tmpFile.exists()) {
                    tmpFile.delete()
                }
            }
        }

        /**
         * Asynchronously notifies the system MediaScannerConnection of a newly written file
         * with a safety timeout to prevent hanging if the media scanner service is busy.
         */
        suspend fun scanFileAsync(
            context: Context,
            filePath: String,
            mimeType: String = MIME_TYPE_PNG,
            timeoutMs: Long = SCAN_TIMEOUT_MS
        ): String? {
            return withTimeoutOrNull(timeoutMs.milliseconds) {
                suspendCancellableCoroutine { cont ->
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(filePath),
                        arrayOf(mimeType)
                    ) { _, uri ->
                        if (cont.isActive) {
                            cont.resume(uri?.toString())
                        }
                    }
                }
            }
        }
    }

    /**
     * Inspects the default target screensaver file on disk.
     */
    fun inspectExistingScreensaverFile(): ScreensaverFileStatus {
        return inspectScreensaverFile(getDefaultScreensaverFile())
    }

    /**
     * Writes the given screensaver Bitmap to /sdcard/Pictures/Screensaver/cover.png.
     * Uses atomic Files.move on github flavor (and pre-Q Android) and MediaStore in-place overwrite
     * with ownership conflict detection on play flavor (API 29+).
     */
    suspend fun write(bitmap: Bitmap): ScreensaverWriteResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()

        if (isPlayFlavor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            writePlayMediaStore(bitmap, startTime)
        } else {
            writeDirectAtomic(bitmap, startTime)
        }
    }

    private suspend fun writeDirectAtomic(bitmap: Bitmap, startTime: Long): ScreensaverWriteResult {
        return try {
            val targetDir = getDefaultScreensaverDirectory()
            val targetFile = writeAtomicStreamToDirectory(targetDir, FILE_NAME) { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }

            val scannedUri = scanFileAsync(context, targetFile.absolutePath)
            ScreensaverWriteResult.Success(
                filePath = targetFile.absolutePath,
                fileSizeBytes = targetFile.length(),
                writeMethod = "Atomic Files.move ($FILE_NAME.tmp -> $FILE_NAME)",
                mediaStoreUri = null,
                scannedUri = scannedUri,
                elapsedMs = System.currentTimeMillis() - startTime
            )
        } catch (e: Exception) {
            ScreensaverWriteResult.Error(
                reason = "Atomic file write failed: ${e.message}",
                exceptionType = e.javaClass.simpleName,
                isNotOwnerError = false
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun writePlayMediaStore(bitmap: Bitmap, startTime: Long): ScreensaverWriteResult {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val relativePath = "${Environment.DIRECTORY_PICTURES}/$SUBDIR_NAME/"
        val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME)
        val selection = "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ? AND ${MediaStore.Images.Media.DISPLAY_NAME} = ?"
        val selectionArgs = arrayOf("%Pictures/$SUBDIR_NAME%", FILE_NAME)

        var existingUri: android.net.Uri? = null
        try {
            context.contentResolver.query(collection, projection, selection, selectionArgs, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID))
                    existingUri = ContentUris.withAppendedId(collection, id)
                }
            }
        } catch (e: Exception) {
            return ScreensaverWriteResult.Error(
                reason = "Querying MediaStore failed: ${e.message}",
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
                    reason = "Inserting MediaStore entry failed: ${e.message}",
                    exceptionType = e.javaClass.simpleName
                )
            } ?: return ScreensaverWriteResult.Error(
                reason = "MediaStore insert returned null URI",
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
                    reason = "Existing '$FILE_NAME' is not owned by BooxCover (MediaStore assigned '$actualDisplayName')",
                    exceptionType = "MediaStoreNameConflictException",
                    isNotOwnerError = true
                )
            }

            targetUri = inserted
            isNewInsert = true
        }

        // Overwrite target URI in-place using "wt"
        try {
            context.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
                val compressed = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
                if (!compressed) {
                    return ScreensaverWriteResult.Error("Bitmap compression failed")
                }
            } ?: return ScreensaverWriteResult.Error("Failed to open output stream for $targetUri")
        } catch (rse: RecoverableSecurityException) {
            return ScreensaverWriteResult.Error(
                reason = "Existing '$FILE_NAME' is not owned by BooxCover: ${rse.message}",
                exceptionType = "RecoverableSecurityException",
                isNotOwnerError = true
            )
        } catch (se: SecurityException) {
            return ScreensaverWriteResult.Error(
                reason = "SecurityException accessing '$FILE_NAME': ${se.message}",
                exceptionType = se.javaClass.simpleName,
                isNotOwnerError = true
            )
        } catch (e: Exception) {
            return ScreensaverWriteResult.Error(
                reason = "Writing to MediaStore failed: ${e.message}",
                exceptionType = e.javaClass.simpleName
            )
        }

        val targetFile = getDefaultScreensaverFile()
        val scannedUri = scanFileAsync(context, targetFile.absolutePath)
        val fileLength = if (targetFile.exists()) targetFile.length() else 0L

        return ScreensaverWriteResult.Success(
            filePath = targetFile.absolutePath,
            fileSizeBytes = fileLength,
            writeMethod = if (isNewInsert) "MediaStore.insert + openOutputStream(\"wt\")" else "MediaStore in-place openOutputStream(\"wt\")",
            mediaStoreUri = targetUri.toString(),
            scannedUri = scannedUri ?: targetUri.toString(),
            elapsedMs = System.currentTimeMillis() - startTime
        )
    }
}
