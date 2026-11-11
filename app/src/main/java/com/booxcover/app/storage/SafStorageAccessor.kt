package com.booxcover.app.storage

import android.annotation.SuppressLint
import android.content.Context
import android.content.UriPermission
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.InputStream

class SafStorageAccessor(private val context: Context) : StorageAccessor {

    companion object {
        const val PREFS_NAME = "booxcover_storage_prefs"
        const val KEY_SAF_TREE_URI = "saf_tree_uri"

        /**
         * Pure function to resolve relative path segments between a nativeAbsolutePath
         * and the granted SAF tree document ID.
         *
         * @param nativePath Absolute file path e.g. "/storage/emulated/0/Books/SciFi/Novel.epub"
         *                   or "/storage/4A21-0000/Download/Rascal.epub"
         * @param treeDocId Document ID from the picked tree e.g. "primary:Books" or "4A21-0000:Download"
         * @return Ordered list of child file names to traverse, or null if outside the granted volume/tree.
         */
        @SuppressLint("SdCardPath")
        fun resolveRelativeSegments(nativePath: String, treeDocId: String): List<String>? {
            val normalizedNative = if (nativePath.startsWith("/sdcard/")) {
                "/storage/emulated/0/" + nativePath.removePrefix("/sdcard/")
            } else {
                nativePath
            }

            val colonIdx = treeDocId.indexOf(':')
            val treeVolume = if (colonIdx >= 0) treeDocId.substring(0, colonIdx) else treeDocId
            val treeSubPath = if (colonIdx >= 0) treeDocId.substring(colonIdx + 1).trim('/') else ""

            val volumePrefix = if (treeVolume.equals("primary", ignoreCase = true)) {
                "/storage/emulated/0/"
            } else {
                "/storage/$treeVolume/"
            }

            if (!normalizedNative.startsWith(volumePrefix, ignoreCase = true)) {
                return null
            }

            val subPathInVolume = normalizedNative.substring(volumePrefix.length).trim('/')

            val relativePath = if (treeSubPath.isNotEmpty()) {
                if (subPathInVolume.equals(treeSubPath, ignoreCase = true)) {
                    ""
                } else if (subPathInVolume.startsWith("$treeSubPath/", ignoreCase = true)) {
                    subPathInVolume.substring(treeSubPath.length).trim('/')
                } else {
                    return null
                }
            } else {
                subPathInVolume
            }

            return relativePath.split('/').filter { it.isNotEmpty() }
        }
    }

    override val flavorName: String = "play"

    fun getSavedTreeUri(): Uri? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uriStr = prefs.getString(KEY_SAF_TREE_URI, null) ?: return null
        return try {
            uriStr.toUri()
        } catch (_: Exception) {
            null
        }
    }

    fun saveTreeUri(uri: Uri) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putString(KEY_SAF_TREE_URI, uri.toString()) }
    }

    override fun hasStoragePermission(): Boolean {
        val saved = getSavedTreeUri() ?: return false
        val persistedList: List<UriPermission> = context.contentResolver.persistedUriPermissions
        return persistedList.any { it.uri == saved && it.isReadPermission }
    }

    override fun getPermissionSummary(): String {
        val saved = getSavedTreeUri()
        return if (saved != null && hasStoragePermission()) {
            "SAF Tree Granted: ${saved.lastPathSegment ?: saved.toString()}"
        } else {
            "SAF Tree Picker: NOT CONFIGURED"
        }
    }

    /**
     * Resolves a native path to a DocumentFile content Uri by traversing the granted tree.
     */
    private fun resolveDocumentFile(path: String): DocumentFile? {
        val treeUri = getSavedTreeUri() ?: return null
        val treeDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Exception) {
            return null
        } ?: return null

        val segments = resolveRelativeSegments(path, treeDocId) ?: return null
        var current: DocumentFile = DocumentFile.fromTreeUri(context, treeUri) ?: return null

        for (segment in segments) {
            current = current.findFile(segment) ?: return null
        }
        return current
    }

    override fun openParcelFileDescriptor(path: String): ParcelFileDescriptor? {
        val docFile = resolveDocumentFile(path) ?: return null
        return try {
            context.contentResolver.openFileDescriptor(docFile.uri, "r")
        } catch (_: Exception) {
            null
        }
    }

    override fun openInputStream(path: String): InputStream? {
        val docFile = resolveDocumentFile(path) ?: return null
        return try {
            context.contentResolver.openInputStream(docFile.uri)
        } catch (_: Exception) {
            null
        }
    }

    override fun resolveDirectFile(path: String): File? {
        // Scoped storage under Play flavor operates via DocumentFile content URIs
        return null
    }

    override fun probeFileAccess(path: String): FileProbeResult {
        val savedUri = getSavedTreeUri()
        if (savedUri == null || !hasStoragePermission()) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = -1L,
                canOpenDescriptor = false,
                statusMessage = "SAF tree root has not been selected or persistable permission was lost"
            )
        }

        val treeDocId = try {
            DocumentsContract.getTreeDocumentId(savedUri)
        } catch (e: Exception) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = -1L,
                canOpenDescriptor = false,
                statusMessage = "Failed to parse tree document ID: ${e.message}"
            )
        }

        val segments = resolveRelativeSegments(path, treeDocId)
        if (segments == null) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = -1L,
                canOpenDescriptor = false,
                statusMessage = "Book path ($path) is outside granted tree volume ($treeDocId)"
            )
        }

        val docFile = resolveDocumentFile(path)
        if (docFile == null || !docFile.exists()) {
            return FileProbeResult(
                isReadable = false,
                fileSizeBytes = -1L,
                canOpenDescriptor = false,
                statusMessage = "DocumentFile could not be found along path: ${segments.joinToString("/")}"
            )
        }

        val length = docFile.length()
        return try {
            context.contentResolver.openFileDescriptor(docFile.uri, "r")?.use { pfd ->
                FileProbeResult(
                    isReadable = true,
                    fileSizeBytes = length,
                    canOpenDescriptor = pfd.fd >= 0,
                    statusMessage = "SAF DocumentFile verified: $length bytes, fd=${pfd.fd}"
                )
            } ?: FileProbeResult(
                isReadable = false,
                fileSizeBytes = length,
                canOpenDescriptor = false,
                statusMessage = "Failed to open ParcelFileDescriptor from ${docFile.uri}"
            )
        } catch (e: Exception) {
            FileProbeResult(
                isReadable = false,
                fileSizeBytes = length,
                canOpenDescriptor = false,
                statusMessage = "Exception opening PFD: ${e.message}"
            )
        }
    }
}
