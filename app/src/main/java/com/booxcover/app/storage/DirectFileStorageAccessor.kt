package com.booxcover.app.storage

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

class DirectFileStorageAccessor(
    private val context: Context,
    override val flavorName: String = "github"
) : StorageAccessor {

    override fun hasStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val readPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            val writePerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            readPerm && writePerm
        }
    }

    override fun getPermissionSummary(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) {
                "All Files Access (MANAGE_EXTERNAL_STORAGE): GRANTED"
            } else {
                "All Files Access (MANAGE_EXTERNAL_STORAGE): NOT GRANTED"
            }
        } else {
            if (hasStoragePermission()) {
                "Legacy Storage (READ/WRITE_EXTERNAL_STORAGE): GRANTED"
            } else {
                "Legacy Storage (READ/WRITE_EXTERNAL_STORAGE): NOT GRANTED"
            }
        }
    }

    override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? {
        val file = File(path)
        return try {
            if (file.exists() && file.canRead()) {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun openInputStream(path: String): InputStream? {
        val file = File(path)
        return try {
            if (file.exists() && file.canRead()) {
                FileInputStream(file)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun resolveDirectFile(path: String): File? {
        val file = File(path)
        return if (file.exists() && file.canRead()) file else null
    }

    override fun probeFileAccess(path: String): FileProbeResult {
        if (!hasStoragePermission()) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = -1L,
                canOpenDescriptor = false,
                statusMessage = "Storage permission not granted"
            )
        }

        val file = File(path)
        if (!file.exists()) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = -1L,
                canOpenDescriptor = false,
                statusMessage = "File does not exist: $path"
            )
        }

        if (!file.canRead()) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = file.length(),
                canOpenDescriptor = false,
                statusMessage = "File exists but cannot be read (permission issue): $path"
            )
        }

        return try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                FileProbeResult(
                    isReadable = true,
                    fileSizeBytes = file.length(),
                    canOpenDescriptor = pfd != null && pfd.fd >= 0,
                    statusMessage = "Direct file access verified: ${file.length()} bytes, fd=${pfd?.fd}"
                )
            }
        } catch (e: Exception) {
            FileProbeResult(
                isReadable = true,
                fileSizeBytes = file.length(),
                canOpenDescriptor = false,
                statusMessage = "Readable but PFD open failed: ${e.message}"
            )
        }
    }
}
