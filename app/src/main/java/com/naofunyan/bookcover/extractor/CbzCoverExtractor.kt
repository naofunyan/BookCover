package com.naofunyan.bookcover.extractor

import com.naofunyan.bookcover.storage.StorageAccessor
import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.io.StringReader
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

class CbzCoverExtractor {

    companion object {
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
        private const val MAX_DECODE_ATTEMPTS = 10
        internal const val MAX_EXTRACTION_BUDGET_MS = 8_000L
        private const val COMIC_INFO_FILE = "ComicInfo.xml"
        private const val MAX_COMIC_INFO_BYTES = 256L * 1024L
        private const val MAX_COMIC_INFO_EVENTS = 10_000
        private val SMART_COVER_STEMS = setOf("cover", "frontcover")
        private val WHITESPACE_REGEX = Regex("\\s+")

        /**
         * Pure function to determine if a ZIP entry is a plausible comic book page image,
         * filtering out traversal entries, macOS AppleDouble files, Thumbs.db, ComicInfo.xml, and hidden files.
         */
        fun isCandidateImageEntry(entryName: String): Boolean {
            if (!isSafeZipEntryName(entryName)) return false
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

        private fun isFrontCoverType(typeAttr: String?): Boolean {
            if (typeAttr.isNullOrBlank()) return false
            return typeAttr.trim()
                .split(WHITESPACE_REGEX)
                .any { it.equals("FrontCover", ignoreCase = true) }
        }

        /**
         * Parses a ComicInfo.xml stream and returns the 0-based `<Page Image="N" Type="..."/>`
         * index tagged with the `FrontCover` token (supporting ComicInfo v2.0 `xs:list` values
         * such as `"FrontCover DoublePage"`), or `null` if absent, malformed, oversized, or unsafe.
         *
         * Uses [XmlPullParser] on Android with a hardened DOM fallback for plain JVM unit tests.
         */
        internal fun parseComicInfoFrontCoverIndex(inputStream: InputStream): Int? {
            val pullFactory = try {
                XmlPullParserFactory.newInstance()
            } catch (_: Throwable) {
                null
            }
            return if (pullFactory != null) {
                parseComicInfoFrontCoverIndexPull(pullFactory, inputStream)
            } else {
                parseComicInfoFrontCoverIndexDom(inputStream)
            }
        }

        internal fun parseComicInfoFrontCoverIndexPull(
            factory: XmlPullParserFactory,
            inputStream: InputStream
        ): Int? {
            return try {
                factory.isNamespaceAware = true
                runCatching { factory.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
                runCatching { factory.setFeature(XmlPullParser.FEATURE_VALIDATION, false) }
                val parser = factory.newPullParser().apply {
                    runCatching { setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
                    setInput(BoundedInputStream(inputStream, MAX_COMIC_INFO_BYTES), null)
                }
                var eventType = parser.eventType
                var events = 0
                while (eventType != XmlPullParser.END_DOCUMENT && events < MAX_COMIC_INFO_EVENTS) {
                    events++
                    if (parser.depth > MAX_XML_NESTING_DEPTH) return null
                    if (eventType == XmlPullParser.DOCDECL) return null
                    if (eventType == XmlPullParser.START_TAG && parser.name.equals("Page", ignoreCase = true)) {
                        var typeAttr: String? = null
                        var imageAttr: String? = null
                        for (i in 0 until parser.attributeCount) {
                            when (parser.getAttributeName(i).lowercase(Locale.ROOT)) {
                                "type" -> typeAttr = parser.getAttributeValue(i)
                                "image" -> imageAttr = parser.getAttributeValue(i)
                            }
                        }
                        if (isFrontCoverType(typeAttr)) {
                            val idx = imageAttr?.trim()?.toIntOrNull()
                            if (idx != null && idx >= 0) return idx
                        }
                    }
                    eventType = parser.nextToken()
                }
                null
            } catch (_: Throwable) {
                null
            }
        }

        internal fun parseComicInfoFrontCoverIndexDom(inputStream: InputStream): Int? {
            return try {
                val factory = DocumentBuilderFactory.newInstance().apply {
                    isNamespaceAware = true
                    isValidating = false
                    isCoalescing = false
                    isExpandEntityReferences = false
                    runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
                    runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                    runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                    runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                    runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
                    runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "") }
                    runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "") }
                    runCatching { isXIncludeAware = false }
                }
                val builder = factory.newDocumentBuilder().apply {
                    setEntityResolver { _, _ -> InputSource(StringReader("")) }
                }
                val doc = builder.parse(BoundedInputStream(inputStream, MAX_COMIC_INFO_BYTES))
                val nodes = doc.getElementsByTagName("*")
                val limit = minOf(nodes.length, MAX_COMIC_INFO_EVENTS)
                for (i in 0 until limit) {
                    val el = nodes.item(i) as? Element ?: continue
                    val localOrTag = el.localName ?: el.tagName
                    if (!localOrTag.equals("Page", ignoreCase = true)) continue
                    var typeAttr: String? = null
                    var imageAttr: String? = null
                    val attrs = el.attributes
                    for (a in 0 until attrs.length) {
                        val attr = attrs.item(a)
                        val attrName = (attr.localName ?: attr.nodeName).lowercase(Locale.ROOT)
                        when (attrName) {
                            "type" -> typeAttr = attr.nodeValue
                            "image" -> imageAttr = attr.nodeValue
                        }
                    }
                    if (isFrontCoverType(typeAttr)) {
                        val idx = imageAttr?.trim()?.toIntOrNull()
                        if (idx != null && idx >= 0) return idx
                    }
                }
                null
            } catch (_: Throwable) {
                null
            }
        }

        /**
         * If every candidate image entry shares the same single top-level directory
         * (e.g. `"Vol01/001.jpg"`, `"Vol01/002.jpg"`), returns `"Vol01/"`; otherwise returns `null`.
         */
        internal fun resolveSingleRootFolderPrefix(candidateEntries: List<String>): String? {
            if (candidateEntries.isEmpty()) return null
            var sharedFolder: String? = null
            for (entry in candidateEntries) {
                val normalized = entry.replace('\\', '/').trimStart('/')
                val slashIdx = normalized.indexOf('/')
                if (slashIdx <= 0) return null
                val topFolder = normalized.substring(0, slashIdx)
                if (sharedFolder == null) {
                    sharedFolder = topFolder
                } else if (!sharedFolder.equals(topFolder, ignoreCase = true)) {
                    return null
                }
            }
            return sharedFolder?.let { "$it/" }
        }

        /**
         * Finds the index of a root-level (or single-folder-wrapped) image whose filename stem
         * is `cover` or `frontcover` (explicitly ignoring `backcover`), or `null` if absent.
         */
        internal fun findNamedCoverIndex(candidateEntries: List<String>): Int? {
            if (candidateEntries.isEmpty()) return null
            val singleRootPrefix = resolveSingleRootFolderPrefix(candidateEntries)
            for ((index, entry) in candidateEntries.withIndex()) {
                val normalized = entry.replace('\\', '/').trimStart('/')
                val relativePath = if (singleRootPrefix != null &&
                    normalized.startsWith(singleRootPrefix, ignoreCase = true)
                ) {
                    normalized.substring(singleRootPrefix.length)
                } else {
                    normalized
                }
                if ('/' in relativePath) continue
                val stem = relativePath.substringBeforeLast('.', "").lowercase(Locale.ROOT)
                if (stem in SMART_COVER_STEMS) {
                    return index
                }
            }
            return null
        }

        /**
         * Deterministic metadata-only smart default for CBZ cover selection:
         * 1. Root or single-folder-wrapped `ComicInfo.xml` `<Page Image="N" Type="...FrontCover..."/>`
         * 2. Root or single-folder-wrapped `cover.*` / `frontcover.*`
         * 3. Natural-sort index `0`
         */
        internal fun resolveSmartDefaultIndex(
            zip: ZipArchiveAccess,
            candidateEntries: List<String>
        ): Pair<Int, Boolean> {
            if (candidateEntries.isEmpty()) return 0 to false

            val singleRootPrefix = resolveSingleRootFolderPrefix(candidateEntries)
            val comicInfoEntry = zip.findEntryNameIgnoreCase(COMIC_INFO_FILE)
                ?: singleRootPrefix?.let { zip.findEntryNameIgnoreCase("$it$COMIC_INFO_FILE") }

            if (comicInfoEntry != null) {
                val frontCoverIdx = try {
                    zip.openEntryStream(comicInfoEntry)?.use { stream ->
                        parseComicInfoFrontCoverIndex(stream)
                    }
                } catch (_: Throwable) {
                    null
                }
                if (frontCoverIdx != null && frontCoverIdx in candidateEntries.indices) {
                    return frontCoverIdx to true
                }
            }

            val namedIdx = findNamedCoverIndex(candidateEntries)
            if (namedIdx != null && namedIdx in candidateEntries.indices) {
                return namedIdx to true
            }

            return 0 to false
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
        reqHeight: Int,
        pageIndex: Int? = null
    ): CoverExtractionResult {
        val archive = ZipArchiveReader.open(storageAccessor, path)
            ?: return CoverExtractionResult.NoCoverFound(
                reason = "Cannot open CBZ archive: $path"
            )

        return try {
            archive.use { zip ->
                val allEntries = zip.getEntryNames()
                val candidateEntries = allEntries
                    .filter { isCandidateImageEntry(it) }
                    .sortedWith(naturalOrderComparator)

                if (candidateEntries.isEmpty()) {
                    return CoverExtractionResult.NoCoverFound(
                        reason = "No valid comic page images found in CBZ archive"
                    )
                }

                val (autoDefaultIndex, isSmartDefault) = resolveSmartDefaultIndex(zip, candidateEntries)
                val startIndex = (pageIndex ?: autoDefaultIndex).coerceIn(0, candidateEntries.lastIndex)

                // Try decoding starting at startIndex, walking cyclically forward if corrupt
                val total = candidateEntries.size
                val maxAttempts = minOf(MAX_DECODE_ATTEMPTS, total)
                val deadlineNanos = System.nanoTime() + MAX_EXTRACTION_BUDGET_MS * 1_000_000L
                for (offset in 0 until maxAttempts) {
                    if (System.nanoTime() > deadlineNanos) break
                    val idx = (startIndex + offset) % total
                    val entryName = candidateEntries[idx]
                    val decoded = BitmapDecodeUtils.decodeSampledBitmap(
                        openStream = { zip.openEntryStream(entryName) },
                        reqWidth = reqWidth,
                        reqHeight = reqHeight
                    )
                    if (decoded != null) {
                        val strategy = when {
                            pageIndex != null -> "CBZ Page ${idx + 1} ($entryName)"
                            isSmartDefault && idx == autoDefaultIndex -> "Smart Front Cover ($entryName)"
                            else -> "First Natural Sort Entry ($entryName)"
                        }
                        return CoverExtractionResult.Extracted(
                            bitmap = decoded.bitmap,
                            sourceFormat = "CBZ",
                            strategyDescription = strategy,
                            originalWidth = decoded.originalWidth,
                            originalHeight = decoded.originalHeight,
                            extractedAuthor = null,
                            coverPageIndex = idx,
                            totalCoverPages = total,
                            autoDefaultCoverPageIndex = autoDefaultIndex,
                            isSmartFrontCoverDefault = isSmartDefault
                        )
                    }
                }

                CoverExtractionResult.NoCoverFound(
                    reason = "Candidate images in CBZ could not be decoded as bitmaps"
                )
            }
        } catch (_: OutOfMemoryError) {
            CoverExtractionResult.NoCoverFound(
                reason = "Out of memory while extracting CBZ cover"
            )
        } catch (t: Throwable) {
            CoverExtractionResult.NoCoverFound(
                reason = "CBZ extraction failed: ${t.javaClass.simpleName}: ${t.message}"
            )
        }
    }
}
