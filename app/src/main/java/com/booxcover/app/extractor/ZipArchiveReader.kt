package com.booxcover.app.extractor

import android.os.ParcelFileDescriptor
import com.booxcover.app.storage.StorageAccessor
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

interface ZipArchiveAccess : AutoCloseable {
    fun getEntryNames(): List<String>
    fun openEntryStream(entryName: String): InputStream?
    fun findEntryNameIgnoreCase(entryName: String): String?
}

class RandomAccessZipArchive(
    private val zipFile: ZipFile,
    private val pfdToClose: ParcelFileDescriptor? = null
) : ZipArchiveAccess {

    private val entryNamesList: List<String> by lazy {
        val list = mutableListOf<String>()
        val entries = zipFile.entries()
        while (entries.hasMoreElements()) {
            list.add(entries.nextElement().name)
        }
        list
    }

    private val lowercaseMap: Map<String, String> by lazy {
        entryNamesList.associateBy { it.lowercase() }
    }

    override fun getEntryNames(): List<String> = entryNamesList

    override fun openEntryStream(entryName: String): InputStream? {
        val entry = zipFile.getEntry(entryName) ?: return null
        return zipFile.getInputStream(entry)
    }

    override fun findEntryNameIgnoreCase(entryName: String): String? {
        if (zipFile.getEntry(entryName) != null) return entryName
        return lowercaseMap[entryName.lowercase()]
    }

    override fun close() {
        try {
            zipFile.close()
        } catch (_: Exception) {}
        try {
            pfdToClose?.close()
        } catch (_: Exception) {}
    }
}

class SequentialZipArchive(
    private val streamProvider: () -> InputStream?
) : ZipArchiveAccess {

    private val entryNamesList: List<String> by lazy {
        val list = mutableListOf<String>()
        streamProvider()?.use { rawIn ->
            ZipInputStream(rawIn).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    list.add(entry.name)
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        list
    }

    private val lowercaseMap: Map<String, String> by lazy {
        entryNamesList.associateBy { it.lowercase() }
    }

    override fun getEntryNames(): List<String> = entryNamesList

    companion object {
        private const val MAX_SEQUENTIAL_ENTRY_BYTES = 25 * 1024 * 1024 // 25 MB safety cap
    }

    override fun openEntryStream(entryName: String): InputStream? {
        return try {
            streamProvider()?.use { rawIn ->
                ZipInputStream(rawIn).use { zis ->
                    var entry: ZipEntry? = zis.nextEntry
                    while (entry != null) {
                        if (entry.name == entryName || entry.name.equals(entryName, ignoreCase = true)) {
                            // Read bounded bytes into memory so the returned InputStream is independent and seekable
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(16384)
                            var total = 0
                            while (true) {
                                val read = zis.read(buf)
                                if (read <= 0) break
                                total += read
                                if (total > MAX_SEQUENTIAL_ENTRY_BYTES) {
                                    return null
                                }
                                out.write(buf, 0, read)
                            }
                            return ByteArrayInputStream(out.toByteArray())
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun findEntryNameIgnoreCase(entryName: String): String? {
        if (entryNamesList.contains(entryName)) return entryName
        return lowercaseMap[entryName.lowercase()]
    }

    override fun close() {
        // Stateless, nothing to close permanently
    }
}

object ZipArchiveReader {

    /**
     * Attempts to open the ZIP archive in the fastest mode available:
     * 1. Direct File handle via ZipFile (zero-copy random access)
     * 2. ParcelFileDescriptor via /proc/self/fd/<fd> ZipFile
     * 3. Fallback to SequentialZipArchive (stream-based)
     */
    fun open(storageAccessor: StorageAccessor, path: String): ZipArchiveAccess? {
        // Strategy 1: Direct File handle
        val directFile = storageAccessor.resolveDirectFile(path)
        if (directFile != null && directFile.exists() && directFile.canRead()) {
            try {
                val zf = ZipFile(directFile)
                return RandomAccessZipArchive(zf)
            } catch (_: Exception) {}
        }

        // Strategy 2: ParcelFileDescriptor via /proc/self/fd/<fd>
        val pfd = storageAccessor.openParcelFileDescriptor(path)
        if (pfd != null) {
            try {
                val procFile = File("/proc/self/fd/${pfd.fd}")
                if (procFile.exists()) {
                    val zf = ZipFile(procFile)
                    return RandomAccessZipArchive(zf, pfd)
                }
            } catch (_: Exception) {
                // SELinux or Android sandbox blocked /proc/self/fd
            }
            try {
                pfd.close()
            } catch (_: Exception) {}
        }

        // Strategy 3: Sequential stream-based reading fallback
        val testStream = storageAccessor.openInputStream(path)
        if (testStream != null) {
            try {
                testStream.close()
                return SequentialZipArchive { storageAccessor.openInputStream(path) }
            } catch (_: Exception) {}
        }

        return null
    }
}
