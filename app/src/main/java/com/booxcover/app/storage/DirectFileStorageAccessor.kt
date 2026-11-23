package com.booxcover.app.storage

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import androidx.core.content.ContextCompat
import com.booxcover.app.R
import com.booxcover.app.localization.AppLocalization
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
        val localized = AppLocalization.localizedContext(context)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) {
                localized.getString(R.string.storage_direct_all_granted)
            } else {
                localized.getString(R.string.storage_direct_all_denied)
            }
        } else {
            if (hasStoragePermission()) {
                localized.getString(R.string.storage_direct_legacy_granted)
            } else {
                localized.getString(R.string.storage_direct_legacy_denied)
            }
        }
    }

    override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? {
        val file = File(path)
        return try {
            if (file.exists() && file.isFile && file.canRead()) {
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
            if (file.exists() && file.isFile && file.canRead()) {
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
        return if (file.exists() && file.isFile && file.canRead()) file else null
    }

    override fun probeFileAccess(path: String): FileProbeResult {
        val localized = AppLocalization.localizedContext(context)
        if (!hasStoragePermission()) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = -1L,
                canOpenDescriptor = false,
                statusMessage = localized.getString(R.string.storage_direct_probe_no_perm)
            )
        }

        val file = File(path)
        if (!file.exists() || !file.isFile) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = -1L,
                canOpenDescriptor = false,
                statusMessage = localized.getString(R.string.storage_direct_probe_not_exist, path)
            )
        }

        if (!file.canRead()) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = file.length(),
                canOpenDescriptor = false,
                statusMessage = localized.getString(R.string.storage_direct_probe_unreadable, path)
            )
        }

        return try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                FileProbeResult(
                    isReadable = true,
                    fileSizeBytes = file.length(),
                    canOpenDescriptor = pfd != null && pfd.fd >= 0,
                    statusMessage = localized.getString(
                        R.string.storage_direct_probe_verified,
                        file.length(),
                        pfd?.fd ?: -1
                    )
                )
            }
        } catch (e: Exception) {
            FileProbeResult(
                isReadable = true,
                fileSizeBytes = file.length(),
                canOpenDescriptor = false,
                statusMessage = localized.getString(R.string.storage_direct_probe_pfd_failed, e.message.orEmpty())
            )
        }
    }
}
