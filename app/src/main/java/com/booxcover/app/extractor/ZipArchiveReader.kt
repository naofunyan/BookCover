package com.booxcover.app.extractor

import android.os.ParcelFileDescriptor
import com.booxcover.app.storage.StorageAccessor
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.Locale
import java.util.zip.Inflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

interface ZipArchiveAccess : AutoCloseable {
    fun getEntryNames(): List<String>
    fun openEntryStream(entryName: String): InputStream?
    fun findEntryNameIgnoreCase(entryName: String): String?
}

private const val MAX_ZIP_ENTRY_BYTES = 25 * 1024 * 1024 // 25 MB safety cap across all ZIP strategies

/**
 * Enforces a hard byte ceiling on streamed ZIP entries (e.g. from [ZipFile.getInputStream])
 * so forged or unknown-size zip bombs cannot exhaust heap/CPU.
 */
private class BoundedInputStream(
    delegate: InputStream,
    private val maxBytes: Long
) : FilterInputStream(delegate) {
    private var bytesRead: Long = 0L

    override fun read(): Int {
        val value = super.read()
        if (value != -1) {
            bytesRead++
            if (bytesRead > maxBytes) {
                throw IOException("ZIP entry exceeds safety cap of $maxBytes bytes")
            }
        }
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val count = super.read(b, off, len)
        if (count > 0) {
            bytesRead += count
            if (bytesRead > maxBytes) {
                throw IOException("ZIP entry exceeds safety cap of $maxBytes bytes")
            }
        }
        return count
    }
}

class RandomAccessZipArchive(
    private val zipFile: ZipFile,
    private val closeables: List<AutoCloseable> = emptyList()
) : ZipArchiveAccess {

    constructor(zipFile: ZipFile, pfdToClose: ParcelFileDescriptor?) : this(
        zipFile = zipFile,
        closeables = listOfNotNull(pfdToClose)
    )

    private val entryNamesList: List<String> by lazy {
        val list = mutableListOf<String>()
        try {
            val entries = zipFile.entries()
            while (entries.hasMoreElements()) {
                list.add(entries.nextElement().name)
            }
        } catch (_: Exception) {}
        list
    }

    private val lowercaseMap: Map<String, String> by lazy {
        entryNamesList.associateBy { it.lowercase(Locale.ROOT) }
    }

    override fun getEntryNames(): List<String> = entryNamesList

    override fun openEntryStream(entryName: String): InputStream? {
        return try {
            val entry = zipFile.getEntry(entryName) ?: return null
            if (entry.size > MAX_ZIP_ENTRY_BYTES) return null
            BoundedInputStream(zipFile.getInputStream(entry), MAX_ZIP_ENTRY_BYTES.toLong())
        } catch (_: Exception) {
            null
        }
    }

    override fun findEntryNameIgnoreCase(entryName: String): String? {
        val exactMatch = try {
            zipFile.getEntry(entryName) != null
        } catch (_: Exception) {
            false
        }
        if (exactMatch) return entryName
        return lowercaseMap[entryName.lowercase(Locale.ROOT)]
    }

    override fun close() {
        try {
            zipFile.close()
        } catch (_: Exception) {}
        closeables.forEach { closeable ->
            try {
                closeable.close()
            } catch (_: Exception) {}
        }
    }
}

/**
 * True O(1) random-access ZIP reader backed directly by a seekable [FileChannel].
 *
 * Critical for Google Play (SAF / Scoped Storage) on Android 11+: SELinux blocks opening
 * `/proc/self/fd/<fd>` by path with [ZipFile], but `FileInputStream(pfd.fileDescriptor).channel`
 * is directly seekable! Reading only the EOCD + Central Directory + target entry reduces a
 * 10 MB EPUB / 100 MB CBZ cover extraction from ~60 MB of sequential FUSE I/O (~1.5s) down
 * to ~200 KB (~40ms).
 */
class FileChannelZipArchive private constructor(
    private val channel: FileChannel,
    private val entriesByName: LinkedHashMap<String, CdEntry>,
    private val closeables: List<AutoCloseable>
) : ZipArchiveAccess {

    private data class CdEntry(
        val name: String,
        val method: Int,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localHeaderOffset: Long
    )

    companion object {
        private const val EOCD_SIG = 0x06054b50
        private const val CD_SIG = 0x02014b50
        private const val LOCAL_SIG = 0x04034b50
        private const val METHOD_STORED = 0
        private const val METHOD_DEFLATED = 8
        private const val MAX_EOCD_SEARCH_BYTES = 65557L // 22-byte EOCD + max 65535-byte comment
        private const val MAX_CD_BYTES = 16 * 1024 * 1024L
        internal const val MAX_ENTRY_BYTES = MAX_ZIP_ENTRY_BYTES
        // Extra trailing dummy byte required by java.util.zip.Inflater(nowrap = true)
        private val DUMMY_DEFLATE_BYTE = byteArrayOf(0)

        fun open(channel: FileChannel, closeables: List<AutoCloseable> = emptyList()): FileChannelZipArchive? {
            return try {
                val fileSize = channel.size()
                if (fileSize < 22L) return null

                val tailLen = minOf(fileSize, MAX_EOCD_SEARCH_BYTES).toInt()
                val tailBuf = readFullyAt(channel, fileSize - tailLen, tailLen) ?: return null
                val tailLe = ByteBuffer.wrap(tailBuf).order(ByteOrder.LITTLE_ENDIAN)

                var eocdPos = -1
                for (pos in (tailLen - 22) downTo 0) {
                    if (tailLe.getInt(pos) == EOCD_SIG) {
                        val commentLen = tailLe.getShort(pos + 20).toInt() and 0xFFFF
                        if (pos + 22 + commentLen == tailLen) {
                            eocdPos = pos
                            break
                        }
                    }
                }
                if (eocdPos < 0) return null

                val entryCount = tailLe.getShort(eocdPos + 10).toInt() and 0xFFFF
                val cdSize = tailLe.getInt(eocdPos + 12).toLong() and 0xFFFFFFFFL
                val cdOffset = tailLe.getInt(eocdPos + 16).toLong() and 0xFFFFFFFFL

                // Bail out cleanly on ZIP64 or malformed bounds so SequentialZipArchive can handle it
                if (entryCount == 0xFFFF || cdSize == 0xFFFFFFFFL || cdOffset == 0xFFFFFFFFL) return null
                if (cdSize <= 0L || cdSize > MAX_CD_BYTES || cdOffset + cdSize > fileSize) return null

                val cdBytes = readFullyAt(channel, cdOffset, cdSize.toInt()) ?: return null
                val cdLe = ByteBuffer.wrap(cdBytes).order(ByteOrder.LITTLE_ENDIAN)

                val entries = LinkedHashMap<String, CdEntry>(entryCount.coerceAtLeast(16))
                var p = 0
                val cdLen = cdBytes.size
                while (p + 46 <= cdLen) {
                    if (cdLe.getInt(p) != CD_SIG) break
                    val method = cdLe.getShort(p + 10).toInt() and 0xFFFF
                    val compSize = cdLe.getInt(p + 20).toLong() and 0xFFFFFFFFL
                    val uncompSize = cdLe.getInt(p + 24).toLong() and 0xFFFFFFFFL
                    val nameLen = cdLe.getShort(p + 28).toInt() and 0xFFFF
                    val extraLen = cdLe.getShort(p + 30).toInt() and 0xFFFF
                    val commentLen = cdLe.getShort(p + 32).toInt() and 0xFFFF
                    val localOffset = cdLe.getInt(p + 42).toLong() and 0xFFFFFFFFL

                    // Per-entry ZIP64 sentinel sizes/offsets require ZIP64 extra-field parsing; bail to fallback
                    if (compSize == 0xFFFFFFFFL || uncompSize == 0xFFFFFFFFL || localOffset == 0xFFFFFFFFL) {
                        return null
                    }
                    if (p + 46 + nameLen > cdLen) break
                    val name = String(cdBytes, p + 46, nameLen, Charsets.UTF_8)
                    entries[name] = CdEntry(
                        name = name,
                        method = method,
                        compressedSize = compSize,
                        uncompressedSize = uncompSize,
                        localHeaderOffset = localOffset
                    )
                    p += 46 + nameLen + extraLen + commentLen
                }

                if (entries.isEmpty()) return null
                FileChannelZipArchive(channel, entries, closeables)
            } catch (_: OutOfMemoryError) {
                null
            } catch (_: Exception) {
                null
            }
        }

        private fun readFullyAt(channel: FileChannel, offset: Long, length: Int): ByteArray? {
            if (length < 0 || offset < 0L) return null
            val out = ByteArray(length)
            val bb = ByteBuffer.wrap(out)
            var pos = offset
            while (bb.hasRemaining()) {
                val n = channel.read(bb, pos)
                if (n <= 0) return null
                pos += n
            }
            return out
        }
    }

    private val entryNamesList: List<String> = entriesByName.keys.toList()
    private val lowercaseMap: Map<String, String> by lazy {
        entryNamesList.associateBy { it.lowercase(Locale.ROOT) }
    }

    // 1-slot cache avoids re-reading/re-inflating the cover image across decodeBounds + Exif + decodeStream
    @Volatile
    private var lastDecodedEntry: Pair<String, ByteArray>? = null

    override fun getEntryNames(): List<String> = entryNamesList

    override fun findEntryNameIgnoreCase(entryName: String): String? {
        if (entriesByName.containsKey(entryName)) return entryName
        return lowercaseMap[entryName.lowercase(Locale.ROOT)]
    }

    override fun openEntryStream(entryName: String): InputStream? {
        val exactName = findEntryNameIgnoreCase(entryName) ?: return null
        lastDecodedEntry?.let { (cachedName, cachedBytes) ->
            if (cachedName == exactName) {
                return ByteArrayInputStream(cachedBytes)
            }
        }
        // Release prior cached entry before allocating buffers for a different entry to avoid heap spikes
        lastDecodedEntry = null

        val entry = entriesByName[exactName] ?: return null
        if (entry.compressedSize < 0L || entry.compressedSize > MAX_ENTRY_BYTES) return null
        if (entry.uncompressedSize > MAX_ENTRY_BYTES) return null

        val rawBytes = try {
            synchronized(channel) {
                val localHeader = readFullyAt(channel, entry.localHeaderOffset, 30) ?: return null
                val lhLe = ByteBuffer.wrap(localHeader).order(ByteOrder.LITTLE_ENDIAN)
                if (lhLe.getInt(0) != LOCAL_SIG) return null
                val localNameLen = lhLe.getShort(26).toInt() and 0xFFFF
                val localExtraLen = lhLe.getShort(28).toInt() and 0xFFFF
                val dataOffset = entry.localHeaderOffset + 30L + localNameLen + localExtraLen
                readFullyAt(channel, dataOffset, entry.compressedSize.toInt()) ?: return null
            }
        } catch (_: OutOfMemoryError) {
            return null
        } catch (_: Exception) {
            return null
        }

        val decodedBytes = when (entry.method) {
            METHOD_STORED -> rawBytes
            METHOD_DEFLATED -> inflateBounded(rawBytes, entry.uncompressedSize) ?: return null
            else -> return null
        }

        lastDecodedEntry = exactName to decodedBytes
        return ByteArrayInputStream(decodedBytes)
    }

    private fun inflateBounded(compressed: ByteArray, expectedUncompressedSize: Long = -1L): ByteArray? {
        val inflater = Inflater(true) // raw DEFLATE (nowrap = true)
        return try {
            inflater.setInput(compressed)
            var dummyFed = false
            val initialCap = if (expectedUncompressedSize in 1L..MAX_ENTRY_BYTES.toLong()) {
                expectedUncompressedSize.toInt()
            } else {
                minOf(compressed.size * 2, 65536).coerceAtLeast(1024)
            }
            val out = ByteArrayOutputStream(initialCap)
            val buf = ByteArray(16384)
            var total = 0
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n > 0) {
                    total += n
                    if (total > MAX_ENTRY_BYTES) return null
                    out.write(buf, 0, n)
                } else if (inflater.needsInput()) {
                    if (!dummyFed) {
                        dummyFed = true
                        inflater.setInput(DUMMY_DEFLATE_BYTE)
                    } else {
                        break
                    }
                } else if (inflater.needsDictionary()) {
                    break
                }
            }
            out.toByteArray()
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    override fun close() {
        lastDecodedEntry = null
        closeables.forEach { closeable ->
            try {
                closeable.close()
            } catch (_: Exception) {}
        }
        try {
            channel.close()
        } catch (_: Exception) {}
    }
}

class SequentialZipArchive(
    private val streamProvider: () -> InputStream?
) : ZipArchiveAccess {

    private val entryNamesList: List<String> by lazy {
        val list = mutableListOf<String>()
        try {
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
        } catch (_: Exception) {}
        list
    }

    private val lowercaseMap: Map<String, String> by lazy {
        entryNamesList.associateBy { it.lowercase(Locale.ROOT) }
    }

    // 1-slot cache prevents scanning the entire ZIP 3 times during decodeBounds + Exif + decodeStream
    @Volatile
    private var lastDecodedEntry: Pair<String, ByteArray>? = null

    override fun getEntryNames(): List<String> = entryNamesList

    companion object {
        private const val MAX_SEQUENTIAL_ENTRY_BYTES = 25 * 1024 * 1024 // 25 MB safety cap
    }

    override fun openEntryStream(entryName: String): InputStream? {
        lastDecodedEntry?.let { (cachedName, cachedBytes) ->
            if (cachedName.equals(entryName, ignoreCase = true)) {
                return ByteArrayInputStream(cachedBytes)
            }
        }
        // Release prior cached entry before reading the next entry to bound peak heap usage
        lastDecodedEntry = null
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
                            val bytes = out.toByteArray()
                            lastDecodedEntry = entry.name to bytes
                            return ByteArrayInputStream(bytes)
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                    null
                }
            }
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    override fun findEntryNameIgnoreCase(entryName: String): String? {
        if (entryNamesList.contains(entryName)) return entryName
        return lowercaseMap[entryName.lowercase(Locale.ROOT)]
    }

    override fun close() {
        lastDecodedEntry = null
    }
}

object ZipArchiveReader {

    /**
     * Attempts to open the ZIP archive in the fastest mode available:
     * 1. Direct File handle via [ZipFile] (zero-copy random access)
     * 2. Seekable [ParcelFileDescriptor] via [FileChannelZipArchive] (O(1) random access over SAF!)
     * 3. Legacy `/proc/self/fd/<fd>` [ZipFile] (fallback for ZIP64 on devices allowing procfs)
     * 4. Fallback to [SequentialZipArchive] (stream-based with 1-slot entry cache)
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

        // Strategy 2: Direct seekable FileChannel on ParcelFileDescriptor (works under Android 11+ SAF!)
        val pfd = storageAccessor.openParcelFileDescriptor(path)
        if (pfd != null) {
            var fis: FileInputStream? = null
            try {
                fis = FileInputStream(pfd.fileDescriptor)
                val channelArchive = FileChannelZipArchive.open(fis.channel, listOf(fis, pfd))
                if (channelArchive != null) {
                    return channelArchive
                }
            } catch (_: Exception) {}

            // Strategy 3: /proc/self/fd/<fd> ZipFile (e.g., ZIP64 archives when procfs is accessible)
            try {
                val procFile = File("/proc/self/fd/${pfd.fd}")
                if (procFile.exists()) {
                    val zf = ZipFile(procFile)
                    return RandomAccessZipArchive(zf, listOfNotNull(fis, pfd))
                }
            } catch (_: Exception) {}

            try {
                fis?.close()
            } catch (_: Exception) {}
            try {
                pfd.close()
            } catch (_: Exception) {}
        }

        // Strategy 4: Sequential stream-based reading fallback
        try {
            val testStream = storageAccessor.openInputStream(path)
            if (testStream != null) {
                testStream.close()
                return SequentialZipArchive { storageAccessor.openInputStream(path) }
            }
        } catch (_: Exception) {}

        return null
    }
}
