package com.naofunyan.bookcover.extractor

import com.naofunyan.bookcover.storage.StorageAccessor
import java.io.ByteArrayInputStream
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.charset.Charset

internal data class PalmDbRecordSpan(
    val offset: Long,
    val length: Long
)

internal data class MobiHeaderInfo(
    val encryptionType: Int,
    val mobiVersion: Long,
    val firstImageIndex: Long?,
    val coverOffset: Long?,
    val thumbOffset: Long?,
    val kf8Boundary: Long?,
    val author: String?
)

internal data class MobiCoverCandidate(
    val recordIndex: Int,
    val strategyDescription: String,
    val isHeuristic: Boolean
)

/**
 * Pure-Kotlin cover extractor for Mobipocket / Kindle binary e-book formats (`.mobi`, `.azw3`, `.azw`).
 *
 * Uses O(1) seekable [FileChannel] reads over both Direct Storage (`github`/`fdroid`) and
 * Storage Access Framework `ParcelFileDescriptor` (`play`) to inspect PalmDB headers, Record 0,
 * optional dual-format KF8 boundary headers (EXTH 121), and the single target cover record without
 * loading the entire e-book into memory.
 */
class MobiCoverExtractor {

    companion object {
        private const val PALMDB_HEADER_BYTES = 78
        private const val PALMDB_RECORD_ENTRY_BYTES = 8
        private const val PALMDOC_HEADER_BYTES = 16
        private const val UINT32_NONE = 0xFFFFFFFFL

        private const val EXTH_TYPE_AUTHOR = 100L
        private const val EXTH_TYPE_KF8_BOUNDARY = 121L
        private const val EXTH_TYPE_COVER_OFFSET = 201L
        private const val EXTH_TYPE_THUMB_OFFSET = 202L

        private const val ENCODING_CP1252 = 1252
        private const val ENCODING_UTF8 = 65001

        internal const val MAX_HEADER_RECORD_BYTES = 1 * 1024 * 1024 // 1 MB safety cap for Record 0 / KF8 header
        internal const val MAX_IMAGE_RECORD_BYTES = MAX_ZIP_ENTRY_BYTES
        internal const val MAX_FALLBACK_IMAGE_SCAN = 6
        internal const val MAX_PALMDB_RECORDS = 50_000
        internal const val MAX_EXTH_RECORDS = 2_048
        internal const val MAX_EXTRACTION_BUDGET_MS = 8_000L

        private val NON_IMAGE_RECORD_MARKERS = setOf(
            "FLIS",
            "FCIS",
            "FDST",
            "FONT",
            "RESC",
            "BOUN", // BOUNDARY
            "INDX",
            "TAGX",
            "IDXT",
            "SRCS",
            "CMET",
            "AUDI",
            "VIDE",
            "CRES"
        )

        internal fun parsePalmDbRecordSpans(channel: FileChannel): List<PalmDbRecordSpan>? {
            val fileSize = try {
                channel.size()
            } catch (_: Exception) {
                return null
            }
            if (fileSize < PALMDB_HEADER_BYTES) return null

            val headerBytes = readFileChannelFullyAt(channel, 0L, PALMDB_HEADER_BYTES) ?: return null
            // Bytes 60..67 must be ASCII "BOOKMOBI" (type = "BOOK", creator = "MOBI")
            val typeCreator = String(headerBytes, 60, 8, Charsets.US_ASCII)
            if (typeCreator != "BOOKMOBI") return null

            val numRecords = readUInt16BE(headerBytes, 76)
            if (numRecords <= 0 || numRecords > MAX_PALMDB_RECORDS) return null

            val tableBytesLen = numRecords * PALMDB_RECORD_ENTRY_BYTES
            if (PALMDB_HEADER_BYTES.toLong() + tableBytesLen.toLong() > fileSize) return null

            val tableBytes = readFileChannelFullyAt(channel, PALMDB_HEADER_BYTES.toLong(), tableBytesLen) ?: return null
            val offsets = LongArray(numRecords) { idx ->
                readUInt32BE(tableBytes, idx * PALMDB_RECORD_ENTRY_BYTES)
            }

            // Build sorted unique offsets to safely bound lengths even if a corrupt table is unsorted
            val sortedOffsets = offsets.filter { it in 0L until fileSize }.distinct().sorted()

            return List(numRecords) { idx ->
                val start = offsets[idx]
                if (start < 0L || start >= fileSize) {
                    PalmDbRecordSpan(offset = start, length = 0L)
                } else {
                    val sequentialNext = if (idx + 1 < numRecords && offsets[idx + 1] > start && offsets[idx + 1] <= fileSize) {
                        offsets[idx + 1]
                    } else {
                        findNextGreaterOffset(sortedOffsets, start, fileSize)
                    }
                    val len = (sequentialNext - start).coerceAtLeast(0L)
                    PalmDbRecordSpan(offset = start, length = len)
                }
            }
        }

        private fun findNextGreaterOffset(sortedOffsets: List<Long>, target: Long, fileSize: Long): Long {
            val pos = sortedOffsets.binarySearch(target)
            val nextIdx = if (pos >= 0) pos + 1 else -pos - 1
            return if (nextIdx < sortedOffsets.size) sortedOffsets[nextIdx] else fileSize
        }

        internal fun parseMobiHeaderRecord(recordBytes: ByteArray): MobiHeaderInfo? {
            if (recordBytes.size < PALMDOC_HEADER_BYTES + 24) return null

            val encryptionType = readUInt16BE(recordBytes, 12)

            // MOBI header begins at byte 16
            if (String(recordBytes, PALMDOC_HEADER_BYTES, 4, Charsets.US_ASCII) != "MOBI") {
                return null
            }

            val headerLength = readUInt32BE(recordBytes, 20)
            if (headerLength < 24L || headerLength > MAX_HEADER_RECORD_BYTES) return null

            // recordBytes.size >= PALMDOC_HEADER_BYTES + 24 (40 bytes) is already enforced above
            val textEncoding = readUInt32BE(recordBytes, 28).toInt()
            val mobiVersion = readUInt32BE(recordBytes, 36)

            val firstImageIndex = if (headerLength >= 96L && recordBytes.size >= 112) {
                readUInt32BE(recordBytes, 108).takeIf { it != UINT32_NONE }
            } else {
                null
            }

            val exthFlags = if (headerLength >= 116L && recordBytes.size >= 132) {
                readUInt32BE(recordBytes, 128)
            } else {
                0L
            }

            var coverOffset: Long? = null
            var thumbOffset: Long? = null
            var kf8Boundary: Long? = null
            val authors = mutableListOf<String>()

            val hasExth = (exthFlags and 0x40L) != 0L
            val exthStartLong = PALMDOC_HEADER_BYTES.toLong() + headerLength
            if (hasExth && exthStartLong in 0L..(recordBytes.size - 12).toLong()) {
                val exthStart = exthStartLong.toInt()
                if (String(recordBytes, exthStart, 4, Charsets.US_ASCII) == "EXTH") {
                    val exthRecordCount = minOf(readUInt32BE(recordBytes, exthStart + 8), MAX_EXTH_RECORDS.toLong())
                    val authorCharset = resolveTextCharset(textEncoding)

                    var pos = exthStart + 12
                    var parsedCount = 0L
                    while (parsedCount < exthRecordCount && pos + 8 <= recordBytes.size) {
                        val recType = readUInt32BE(recordBytes, pos)
                        val recLenLong = readUInt32BE(recordBytes, pos + 4)
                        if (recLenLong < 8L || recLenLong > (recordBytes.size - pos).toLong()) {
                            break
                        }
                        val recLen = recLenLong.toInt()
                        val payloadStart = pos + 8
                        val payloadLen = recLen - 8

                        when (recType) {
                            EXTH_TYPE_COVER_OFFSET -> {
                                if (payloadLen >= 4 && coverOffset == null) {
                                    coverOffset = readUInt32BE(recordBytes, payloadStart)
                                        .takeIf { it != UINT32_NONE }
                                }
                            }
                            EXTH_TYPE_THUMB_OFFSET -> {
                                if (payloadLen >= 4 && thumbOffset == null) {
                                    thumbOffset = readUInt32BE(recordBytes, payloadStart)
                                        .takeIf { it != UINT32_NONE }
                                }
                            }
                            EXTH_TYPE_KF8_BOUNDARY -> {
                                if (payloadLen >= 4 && kf8Boundary == null) {
                                    kf8Boundary = readUInt32BE(recordBytes, payloadStart)
                                        .takeIf { it != UINT32_NONE }
                                }
                            }
                            EXTH_TYPE_AUTHOR -> {
                                if (payloadLen > 0) {
                                    val decoded = String(recordBytes, payloadStart, payloadLen, authorCharset)
                                        .replace("\u0000", "")
                                        .trim()
                                    if (decoded.isNotEmpty()) {
                                        authors.add(decoded)
                                    }
                                }
                            }
                        }

                        pos += recLen
                        parsedCount++
                    }
                }
            }

            return MobiHeaderInfo(
                encryptionType = encryptionType,
                mobiVersion = mobiVersion,
                firstImageIndex = firstImageIndex,
                coverOffset = coverOffset,
                thumbOffset = thumbOffset,
                kf8Boundary = kf8Boundary,
                author = authors.distinct().joinToString(", ").ifBlank { null }
            )
        }

        internal fun resolveCandidateRecords(
            record0: MobiHeaderInfo,
            kf8Header: MobiHeaderInfo?,
            recordCount: Int
        ): List<MobiCoverCandidate> {
            val candidates = mutableListOf<MobiCoverCandidate>()
            val seen = LinkedHashSet<Int>()

            fun addCandidate(baseIndex: Long?, offset: Long?, desc: String, isHeuristic: Boolean) {
                if (baseIndex == null || offset == null) return
                val targetLong = baseIndex + offset
                if (targetLong !in 1L until recordCount.toLong()) return
                val idx = targetLong.toInt()
                if (seen.add(idx)) {
                    candidates.add(MobiCoverCandidate(idx, desc, isHeuristic))
                }
            }

            // 1. Prefer dual-format KF8 explicit CoverOffset (201)
            if (kf8Header != null) {
                val kf8Base = kf8Header.firstImageIndex ?: record0.firstImageIndex
                addCandidate(kf8Base, kf8Header.coverOffset, "KF8 EXTH CoverOffset (201)", isHeuristic = false)
            }

            // 2. Record 0 explicit CoverOffset (201)
            addCandidate(record0.firstImageIndex, record0.coverOffset, "EXTH CoverOffset (201)", isHeuristic = false)

            // 3. Explicit ThumbOffset (202) fallbacks (KF8 then Record 0)
            if (kf8Header != null) {
                val kf8Base = kf8Header.firstImageIndex ?: record0.firstImageIndex
                addCandidate(kf8Base, kf8Header.thumbOffset, "KF8 EXTH ThumbOffset (202)", isHeuristic = false)
            }
            addCandidate(record0.firstImageIndex, record0.thumbOffset, "EXTH ThumbOffset (202)", isHeuristic = false)

            // 4. Guarded heuristic scan starting from firstImageIndex (used only if explicit EXTH covers are absent/unusable)
            val scanBases = listOfNotNull(kf8Header?.firstImageIndex, record0.firstImageIndex).distinct()
            for (base in scanBases) {
                if (base !in 1L until recordCount.toLong()) continue
                val startIdx = base.toInt()
                val maxIdx = minOf(recordCount - 1, startIdx + MAX_FALLBACK_IMAGE_SCAN - 1)
                for (idx in startIdx..maxIdx) {
                    if (seen.add(idx)) {
                        candidates.add(
                            MobiCoverCandidate(
                                recordIndex = idx,
                                strategyDescription = "Guarded Heuristic (Image Record #$idx)",
                                isHeuristic = true
                            )
                        )
                    }
                }
            }

            return candidates
        }

        internal fun isLikelyRasterImage(bytes: ByteArray): Boolean {
            if (bytes.size < 12) return false
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            val b3 = bytes[3].toInt() and 0xFF

            // JPEG: FF D8 FF
            if (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF) return true

            // PNG: 89 50 4E 47 0D 0A 1A 0A
            if (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47 &&
                (bytes[4].toInt() and 0xFF) == 0x0D &&
                (bytes[5].toInt() and 0xFF) == 0x0A &&
                (bytes[6].toInt() and 0xFF) == 0x1A &&
                (bytes[7].toInt() and 0xFF) == 0x0A
            ) return true

            // GIF: GIF87a / GIF89a
            if (b0 == 0x47 && b1 == 0x49 && b2 == 0x46 && b3 == 0x38) return true

            // WEBP: RIFF....WEBP
            if (b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46 &&
                (bytes[8].toInt() and 0xFF) == 0x57 &&
                (bytes[9].toInt() and 0xFF) == 0x45 &&
                (bytes[10].toInt() and 0xFF) == 0x42 &&
                (bytes[11].toInt() and 0xFF) == 0x50
            ) return true

            // BMP: BM
            if (b0 == 0x42 && b1 == 0x4D) return true

            return false
        }

        internal fun isNonImageMarkerRecord(bytes: ByteArray): Boolean {
            if (bytes.size < 4) return true
            val prefix = String(bytes, 0, 4, Charsets.US_ASCII)
            if (NON_IMAGE_RECORD_MARKERS.contains(prefix)) return true
            // PalmDB EOF marker: E9 8E 0D 0A
            if ((bytes[0].toInt() and 0xFF) == 0xE9 &&
                (bytes[1].toInt() and 0xFF) == 0x8E &&
                (bytes[2].toInt() and 0xFF) == 0x0D &&
                (bytes[3].toInt() and 0xFF) == 0x0A
            ) return true
            return false
        }

        internal fun isBoundaryMarkerRecord(bytes: ByteArray): Boolean {
            return bytes.size >= 8 && String(bytes, 0, 8, Charsets.US_ASCII) == "BOUNDARY"
        }

        internal fun meetsGuardedCoverHeuristic(width: Int, height: Int): Boolean =
            BitmapDecodeUtils.meetsGuardedCoverHeuristic(width, height)

        private fun resolveTextCharset(encoding: Int): Charset {
            return when (encoding) {
                ENCODING_UTF8 -> Charsets.UTF_8
                ENCODING_CP1252 -> try {
                    Charset.forName("windows-1252")
                } catch (_: Exception) {
                    Charsets.ISO_8859_1
                }
                else -> Charsets.UTF_8
            }
        }

        private fun readUInt16BE(buf: ByteArray, offset: Int): Int {
            return ((buf[offset].toInt() and 0xFF) shl 8) or
                (buf[offset + 1].toInt() and 0xFF)
        }

        private fun readUInt32BE(buf: ByteArray, offset: Int): Long {
            return ByteBuffer.wrap(buf, offset, 4)
                .order(ByteOrder.BIG_ENDIAN)
                .int
                .toLong() and 0xFFFFFFFFL
        }

        internal fun readBoundedRecord(
            channel: FileChannel,
            span: PalmDbRecordSpan,
            maxBytes: Int
        ): ByteArray? {
            if (span.length <= 0L || span.length > maxBytes.toLong()) return null
            return readFileChannelFullyAt(channel, span.offset, span.length.toInt())
        }
    }

    private fun openChannel(storageAccessor: StorageAccessor, path: String): Pair<FileChannel, List<AutoCloseable>>? {
        // Strategy 1: Direct File handle (github / fdroid)
        val directFile = storageAccessor.resolveDirectFile(path)
        if (directFile != null && directFile.isFile && directFile.canRead()) {
            var fis: FileInputStream? = null
            try {
                fis = FileInputStream(directFile)
                val channel = fis.channel
                if (channel.size() >= PALMDB_HEADER_BYTES) {
                    return channel to listOf(fis)
                }
            } catch (_: Exception) {}
            try {
                fis?.close()
            } catch (_: Exception) {}
        }

        // Strategy 2: Seekable ParcelFileDescriptor (play SAF)
        val pfd = storageAccessor.openParcelFileDescriptor(path)
        if (pfd != null) {
            var fis: FileInputStream? = null
            try {
                fis = FileInputStream(pfd.fileDescriptor)
                val channel = fis.channel
                if (channel.size() >= PALMDB_HEADER_BYTES) {
                    return channel to listOf(fis, pfd)
                }
            } catch (_: Exception) {}
            try {
                fis?.close()
            } catch (_: Exception) {}
            try {
                pfd.close()
            } catch (_: Exception) {}
        }

        return null
    }

    fun extractCover(
        storageAccessor: StorageAccessor,
        path: String,
        reqWidth: Int,
        reqHeight: Int,
        sourceExtension: String = "mobi"
    ): CoverExtractionResult {
        val opened = openChannel(storageAccessor, path)
            ?: return CoverExtractionResult.NoCoverFound(
                reason = "Cannot open MOBI/AZW3 seekable file channel: $path"
            )

        val (channel, closeables) = opened
        return try {
            extractFromChannel(channel, reqWidth, reqHeight, sourceExtension)
        } catch (_: OutOfMemoryError) {
            CoverExtractionResult.NoCoverFound(
                reason = "Out of memory while extracting MOBI/AZW3 cover"
            )
        } catch (t: Throwable) {
            CoverExtractionResult.NoCoverFound(
                reason = "MOBI/AZW3 extraction failed: ${t.javaClass.simpleName}: ${t.message}"
            )
        } finally {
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

    private fun extractFromChannel(
        channel: FileChannel,
        reqWidth: Int,
        reqHeight: Int,
        sourceExtension: String
    ): CoverExtractionResult {
        val spans = parsePalmDbRecordSpans(channel)
            ?: return CoverExtractionResult.NoCoverFound(
                reason = "Not a valid BOOKMOBI PalmDB container"
            )

        val record0Bytes = readBoundedRecord(channel, spans[0], MAX_HEADER_RECORD_BYTES)
            ?: return CoverExtractionResult.NoCoverFound(
                reason = "Unable to read MOBI Record 0 header"
            )

        val record0 = parseMobiHeaderRecord(record0Bytes)
            ?: return CoverExtractionResult.NoCoverFound(
                reason = "Invalid or missing MOBI header in Record 0"
            )

        val kf8Header = resolveKf8Header(channel, spans, record0)
        val extractedAuthor = kf8Header?.author ?: record0.author
        val formatLabel = if (sourceExtension.equals("azw3", ignoreCase = true) || record0.mobiVersion >= 8L) {
            "AZW3"
        } else {
            "MOBI"
        }

        val deadlineNanos = System.nanoTime() + MAX_EXTRACTION_BUDGET_MS * 1_000_000L
        val candidates = resolveCandidateRecords(record0, kf8Header, spans.size)
        for (candidate in candidates) {
            if (System.nanoTime() > deadlineNanos) break
            val span = spans.getOrNull(candidate.recordIndex) ?: continue
            val imageBytes = readBoundedRecord(channel, span, MAX_IMAGE_RECORD_BYTES) ?: continue
            if (isNonImageMarkerRecord(imageBytes) || !isLikelyRasterImage(imageBytes)) continue

            val knownBounds = if (candidate.isHeuristic) {
                val dims = BitmapDecodeUtils.decodeBounds { ByteArrayInputStream(imageBytes) } ?: continue
                if (!meetsGuardedCoverHeuristic(dims.width, dims.height)) continue
                dims
            } else {
                null
            }
            val decoded = BitmapDecodeUtils.decodeSampledBitmap(
                openStream = { ByteArrayInputStream(imageBytes) },
                reqWidth = reqWidth,
                reqHeight = reqHeight,
                knownBounds = knownBounds
            ) ?: continue
            return CoverExtractionResult.Extracted(
                bitmap = decoded.bitmap,
                sourceFormat = formatLabel,
                strategyDescription = candidate.strategyDescription,
                originalWidth = decoded.originalWidth,
                originalHeight = decoded.originalHeight,
                extractedAuthor = extractedAuthor
            )
        }

        val reason = if (record0.encryptionType != 0) {
            "No unencrypted decodable cover found in DRM-protected $formatLabel"
        } else {
            "No valid cover image found in $formatLabel"
        }
        return CoverExtractionResult.NoCoverFound(
            reason = reason,
            extractedAuthor = extractedAuthor
        )
    }

    private fun resolveKf8Header(
        channel: FileChannel,
        spans: List<PalmDbRecordSpan>,
        record0: MobiHeaderInfo
    ): MobiHeaderInfo? {
        val boundaryLong = record0.kf8Boundary ?: return null
        if (boundaryLong !in 1L until spans.size.toLong()) return null
        val boundaryIdx = boundaryLong.toInt()

        val boundaryBytes = readBoundedRecord(channel, spans[boundaryIdx], MAX_HEADER_RECORD_BYTES)
            ?: return null

        // Some tools point EXTH 121 directly to the KF8 header record; others point to the "BOUNDARY" marker right before it
        val kf8RecordBytes = if (isBoundaryMarkerRecord(boundaryBytes)) {
            val nextIdx = boundaryIdx + 1
            if (nextIdx >= spans.size) return null
            readBoundedRecord(channel, spans[nextIdx], MAX_HEADER_RECORD_BYTES) ?: return null
        } else {
            boundaryBytes
        }

        return parseMobiHeaderRecord(kf8RecordBytes)
    }
}
