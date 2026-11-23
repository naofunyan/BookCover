package com.booxcover.app.extractor

import com.booxcover.app.storage.StorageAccessor
import java.util.Locale

class CbzCoverExtractor {

    companion object {
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
        private const val MAX_DECODE_ATTEMPTS = 10

        /**
         * Pure function to determine if a ZIP entry is a plausible comic book page image,
         * filtering out macOS AppleDouble files, Thumbs.db, ComicInfo.xml, and hidden files.
         */
        fun isCandidateImageEntry(entryName: String): Boolean {
            if (entryName.endsWith('/')) return false

            val normalized = entryName.replace('\\', '/')
            val segments = normalized.split('/')

            for (segment in segments) {
                if (segment.isEmpty()) continue
                if (segment.equals("__MACOSX", ignoreCase = true)) return false
                if (segment.startsWith("._")) return false
                if (segment.startsWith(".") && segment != ".") return false
            }

            val filename = segments.last()
            val ext = filename.substringAfterLast('.', "").lowercase(Locale.US)
            return IMAGE_EXTENSIONS.contains(ext)
        }

        /**
         * Natural Order Comparator for sorting filenames containing embedded numbers
         * (e.g. "page_1.jpg" < "page_2.jpg" < "page_10.jpg").
         */
        val naturalOrderComparator = Comparator<String> { s1, s2 ->
            compareNatural(s1, s2)
        }

        private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'

        fun compareNatural(s1: String, s2: String): Int {
            var i1 = 0
            var i2 = 0
            val len1 = s1.length
            val len2 = s2.length

            while (i1 < len1 && i2 < len2) {
                val c1 = s1[i1]
                val c2 = s2[i2]

                if (c1.isAsciiDigit() && c2.isAsciiDigit()) {
                    // Extract full numeric run
                    val start1 = i1
                    while (i1 < len1 && s1[i1].isAsciiDigit()) i1++
                    val numStr1 = s1.substring(start1, i1)

                    val start2 = i2
                    while (i2 < len2 && s2[i2].isAsciiDigit()) i2++
                    val numStr2 = s2.substring(start2, i2)

                    // Compare numbers numerically
                    val trimmed1 = numStr1.trimStart('0')
                    val trimmed2 = numStr2.trimStart('0')

                    if (trimmed1.length != trimmed2.length) {
                        return trimmed1.length.compareTo(trimmed2.length)
                    }
                    val cmp = trimmed1.compareTo(trimmed2)
                    if (cmp != 0) return cmp

                    // If numerical values match, compare raw string lengths (handles 01 vs 1)
                    if (numStr1.length != numStr2.length) {
                        return numStr1.length.compareTo(numStr2.length)
                    }
                } else {
                    val cmp = c1.lowercaseChar().compareTo(c2.lowercaseChar())
                    if (cmp != 0) return cmp
                    i1++
                    i2++
                }
            }
            return len1.compareTo(len2)
        }
    }

    fun extractCover(
        storageAccessor: StorageAccessor,
        path: String,
        reqWidth: Int,
        reqHeight: Int
    ): CoverExtractionResult {
        val startTime = System.currentTimeMillis()
        val archive = ZipArchiveReader.open(storageAccessor, path)
            ?: return CoverExtractionResult.NoCoverFound(
                reason = "Cannot open CBZ archive: $path",
                elapsedMs = System.currentTimeMillis() - startTime
            )

        return try {
            archive.use { zip ->
                val allEntries = zip.getEntryNames()
                val candidateEntries = allEntries
                    .filter { isCandidateImageEntry(it) }
                    .sortedWith(naturalOrderComparator)

                if (candidateEntries.isEmpty()) {
                    return CoverExtractionResult.NoCoverFound(
                        reason = "No valid comic page images found in CBZ archive",
                        elapsedMs = System.currentTimeMillis() - startTime
                    )
                }

                // Iterate candidate entries in natural sort order to find the first decodable cover page
                var attempts = 0
                for (entryName in candidateEntries) {
                    if (attempts >= MAX_DECODE_ATTEMPTS) break
                    attempts++
                    val decoded = BitmapDecodeUtils.decodeSampledBitmap(
                        openStream = { zip.openEntryStream(entryName) },
                        reqWidth = reqWidth,
                        reqHeight = reqHeight
                    )
                    if (decoded != null) {
                        return CoverExtractionResult.Extracted(
                            bitmap = decoded.bitmap,
                            sourceFormat = "CBZ",
                            strategyDescription = "First Natural Sort Entry ($entryName)",
                            originalWidth = decoded.originalWidth,
                            originalHeight = decoded.originalHeight,
                            sampleSize = decoded.sampleSize,
                            extractedAuthor = null,
                            elapsedMs = System.currentTimeMillis() - startTime
                        )
                    }
                }

                CoverExtractionResult.NoCoverFound(
                    reason = "Candidate images in CBZ could not be decoded as bitmaps",
                    elapsedMs = System.currentTimeMillis() - startTime
                )
            }
        } catch (_: OutOfMemoryError) {
            CoverExtractionResult.NoCoverFound(
                reason = "Out of memory while extracting CBZ cover",
                elapsedMs = System.currentTimeMillis() - startTime
            )
        } catch (e: Exception) {
            CoverExtractionResult.NoCoverFound(
                reason = "CBZ extraction failed: ${e.javaClass.simpleName}: ${e.message}",
                elapsedMs = System.currentTimeMillis() - startTime
            )
        }
    }
}
