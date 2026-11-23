package com.booxcover.app.extractor

import com.booxcover.app.storage.StorageAccessor
import java.net.URLDecoder
import java.util.Locale

class EpubCoverExtractor(
    private val xmlParser: OpfXmlParser = OpfXmlParserFactory.create()
) {

    companion object {
        const val CONTAINER_PATH = "META-INF/container.xml"
        private const val MAX_HTML_SNIFF_BYTES = 64 * 1024

        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heif", "heic", "avif")
        private val RASTER_IMAGE_MIME_TYPES = setOf(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp",
            "image/gif",
            "image/bmp",
            "image/x-ms-bmp",
            "image/heif",
            "image/heic",
            "image/avif"
        )
        private val WHITESPACE_REGEX = Regex("""\s+""")
        private val SVG_IMAGE_REGEX = Regex("""<image[^>]*\s(?:xlink:href|href)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val HTML_IMG_REGEX = Regex("""<img[^>]*\ssrc\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

        fun isImageEntry(path: String, mediaType: String? = null): Boolean {
            if (!mediaType.isNullOrBlank()) {
                val normalizedMime = mediaType.substringBefore(';').trim().lowercase(Locale.ROOT)
                if (normalizedMime.contains("svg")) return false
                if (RASTER_IMAGE_MIME_TYPES.contains(normalizedMime)) return true
                if (normalizedMime.startsWith("image/")) return false
            }
            val ext = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
            return IMAGE_EXTENSIONS.contains(ext)
        }

        fun isSvgEntry(path: String, mediaType: String? = null): Boolean {
            if (!mediaType.isNullOrBlank() && mediaType.lowercase(Locale.ROOT).contains("svg")) {
                return true
            }
            return path.substringAfterLast('.', "").lowercase(Locale.ROOT) == "svg"
        }

        /**
         * Pure function resolving relative OPF paths with URL-decoding,
         * parent segment normalization (".."), and fragment stripping.
         */
        fun resolveZipEntryPath(opfFullPath: String, rawHref: String): String {
            // Strip fragments (#...) and queries (?...)
            val cleanHref = rawHref.substringBefore('#').substringBefore('?')
            val decodedHref = try {
                URLDecoder.decode(cleanHref.replace("+", "%2B"), "UTF-8")
            } catch (_: Exception) {
                cleanHref
            }

            val opfDir = if (opfFullPath.contains('/')) {
                opfFullPath.substringBeforeLast('/')
            } else {
                ""
            }

            val normalizedDecoded = decodedHref.replace('\\', '/')
            val combined = if (normalizedDecoded.startsWith("/")) {
                normalizedDecoded.trimStart('/')
            } else if (opfDir.isNotEmpty()) {
                "$opfDir/$normalizedDecoded"
            } else {
                normalizedDecoded
            }

            return normalizePath(combined)
        }

        /**
         * Pure function to normalize path segments resolving '.' and '..'
         */
        fun normalizePath(path: String): String {
            val parts = path.replace('\\', '/').split('/')
            val stack = mutableListOf<String>()

            for (part in parts) {
                when {
                    part.isEmpty() || part == "." -> continue
                    part == ".." -> {
                        if (stack.isNotEmpty()) {
                            stack.removeAt(stack.size - 1)
                        }
                    }
                    else -> stack.add(part)
                }
            }

            return stack.joinToString("/")
        }

        /**
         * Pure resolution of the cover manifest item from OPF package metadata.
         */
        fun resolveCoverManifestItem(opfData: OpfPackageData): Pair<OpfManifestItem?, String> {
            // Strategy 1: EPUB 3 cover-image property (supports raster images and SVG wrappers)
            val epub3Cover = opfData.manifestItems.firstOrNull { item ->
                val props = item.properties.split(WHITESPACE_REGEX)
                props.any { it.equals("cover-image", ignoreCase = true) } &&
                    (isImageEntry(item.href, item.mediaType) || isSvgEntry(item.href, item.mediaType))
            }
            if (epub3Cover != null) {
                return epub3Cover to "EPUB 3 (properties='cover-image')"
            }

            // Strategy 2: EPUB 2 <meta name="cover" content="...">
            val metaCover = opfData.metaTags.firstOrNull {
                it.name.equals("cover", ignoreCase = true)
            }
            if (metaCover != null && !metaCover.content.isNullOrBlank()) {
                val coverId = metaCover.content.trim()
                val itemById = opfData.manifestItems.firstOrNull { it.id.equals(coverId, ignoreCase = true) }
                if (itemById != null) {
                    return itemById to "EPUB 2 (<meta name='cover' content='$coverId'>)"
                }
                // If content directly points to an image file href
                val itemByHref = opfData.manifestItems.firstOrNull {
                    it.href.equals(coverId, ignoreCase = true) || it.href.endsWith("/$coverId", ignoreCase = true)
                }
                if (itemByHref != null) {
                    return itemByHref to "EPUB 2 (<meta name='cover' href match>)"
                }
            }

            // Strategy 3: Heuristic on id == 'cover' or 'cover-image'
            val idCover = opfData.manifestItems.firstOrNull {
                (it.id.equals("cover", ignoreCase = true) || it.id.equals("cover-image", ignoreCase = true)) &&
                        isImageEntry(it.href, it.mediaType)
            }
            if (idCover != null) {
                return idCover to "Manifest ID ('${idCover.id}')"
            }

            // Strategy 4: Guide reference with type='cover' directly pointing to an image
            val guideCover = opfData.guideReferences.firstOrNull {
                it.type.equals("cover", ignoreCase = true) && isImageEntry(it.href)
            }
            if (guideCover != null) {
                val matchedItem = opfData.manifestItems.firstOrNull { it.href.equals(guideCover.href, ignoreCase = true) }
                    ?: OpfManifestItem(id = "guide-cover", href = guideCover.href, mediaType = "image/jpeg")
                return matchedItem to "Guide Reference (type='cover')"
            }

            return null to "No declared cover manifest item"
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
                reason = "Unable to open document as ZIP archive: $path",
                elapsedMs = System.currentTimeMillis() - startTime
            )

        return try {
            archive.use { zip ->
                extractCoverFromArchive(zip, reqWidth, reqHeight, startTime)
            }
        } catch (_: OutOfMemoryError) {
            CoverExtractionResult.NoCoverFound(
                reason = "Out of memory while extracting EPUB cover",
                elapsedMs = System.currentTimeMillis() - startTime
            )
        } catch (e: Exception) {
            CoverExtractionResult.NoCoverFound(
                reason = "EPUB extraction failed: ${e.javaClass.simpleName}: ${e.message}",
                elapsedMs = System.currentTimeMillis() - startTime
            )
        }
    }

    private fun extractCoverFromArchive(
        zip: ZipArchiveAccess,
        reqWidth: Int,
        reqHeight: Int,
        startTime: Long
    ): CoverExtractionResult {
        // Step 1: Read container.xml
            val containerEntry = zip.findEntryNameIgnoreCase(CONTAINER_PATH)
                ?: return CoverExtractionResult.NoCoverFound(
                    reason = "Missing META-INF/container.xml in EPUB",
                    elapsedMs = System.currentTimeMillis() - startTime
                )

            val opfFullPath = zip.openEntryStream(containerEntry)?.use {
                xmlParser.parseContainerXml(it)
            } ?: return CoverExtractionResult.NoCoverFound(
                reason = "Failed to parse container.xml or find OPF full-path",
                elapsedMs = System.currentTimeMillis() - startTime
            )

            // Step 2: Read OPF
            val opfEntry = zip.findEntryNameIgnoreCase(opfFullPath)
                ?: return CoverExtractionResult.NoCoverFound(
                    reason = "OPF file not found in archive: $opfFullPath",
                    elapsedMs = System.currentTimeMillis() - startTime
                )

            val opfData = zip.openEntryStream(opfEntry)?.use {
                xmlParser.parseOpf(it)
            } ?: return CoverExtractionResult.NoCoverFound(
                reason = "Failed to parse OPF package file: $opfFullPath",
                elapsedMs = System.currentTimeMillis() - startTime
            )

            // Step 3: Prioritized declared cover search
            val (declaredItem, strategyDesc) = resolveCoverManifestItem(opfData)
            if (declaredItem != null) {
                val targetPath = resolveZipEntryPath(opfFullPath, declaredItem.href)
                val exactZipEntry = zip.findEntryNameIgnoreCase(targetPath)
                if (exactZipEntry != null) {
                    if (isImageEntry(declaredItem.href, declaredItem.mediaType)) {
                        val decoded = BitmapDecodeUtils.decodeSampledBitmap(
                            openStream = { zip.openEntryStream(exactZipEntry) },
                            reqWidth = reqWidth,
                            reqHeight = reqHeight
                        )
                        if (decoded != null) {
                            return CoverExtractionResult.Extracted(
                                bitmap = decoded.bitmap,
                                sourceFormat = "EPUB",
                                strategyDescription = "$strategyDesc -> $exactZipEntry",
                                originalWidth = decoded.originalWidth,
                                originalHeight = decoded.originalHeight,
                                sampleSize = decoded.sampleSize,
                                extractedAuthor = opfData.dcCreator,
                                elapsedMs = System.currentTimeMillis() - startTime
                            )
                        }
                    } else {
                        // Some EPUB 2 files point <meta name="cover"> to an XHTML wrapper page
                        val imageFromHtml = extractImageHrefFromHtml(zip, exactZipEntry)
                        if (imageFromHtml != null) {
                            val fullImagePath = resolveZipEntryPath(targetPath, imageFromHtml)
                            val imageEntry = zip.findEntryNameIgnoreCase(fullImagePath)
                            if (imageEntry != null) {
                                val decoded = BitmapDecodeUtils.decodeSampledBitmap(
                                    openStream = { zip.openEntryStream(imageEntry) },
                                    reqWidth = reqWidth,
                                    reqHeight = reqHeight
                                )
                                if (decoded != null) {
                                    return CoverExtractionResult.Extracted(
                                        bitmap = decoded.bitmap,
                                        sourceFormat = "EPUB",
                                        strategyDescription = "$strategyDesc (XHTML wrapper) -> $imageEntry",
                                        originalWidth = decoded.originalWidth,
                                        originalHeight = decoded.originalHeight,
                                        sampleSize = decoded.sampleSize,
                                        extractedAuthor = opfData.dcCreator,
                                        elapsedMs = System.currentTimeMillis() - startTime
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Step 4: Check if guide cover pointed to an XHTML page with an image
            val htmlGuide = opfData.guideReferences.firstOrNull {
                it.type.equals("cover", ignoreCase = true) && !isImageEntry(it.href)
            }
            if (htmlGuide != null) {
                val htmlPath = resolveZipEntryPath(opfFullPath, htmlGuide.href)
                val htmlEntry = zip.findEntryNameIgnoreCase(htmlPath)
                if (htmlEntry != null) {
                    val imageFromHtml = extractImageHrefFromHtml(zip, htmlEntry)
                    if (imageFromHtml != null) {
                        val fullImagePath = resolveZipEntryPath(htmlPath, imageFromHtml)
                        val imageEntry = zip.findEntryNameIgnoreCase(fullImagePath)
                        if (imageEntry != null) {
                            val decoded = BitmapDecodeUtils.decodeSampledBitmap(
                                openStream = { zip.openEntryStream(imageEntry) },
                                reqWidth = reqWidth,
                                reqHeight = reqHeight
                            )
                            if (decoded != null) {
                                return CoverExtractionResult.Extracted(
                                    bitmap = decoded.bitmap,
                                    sourceFormat = "EPUB",
                                    strategyDescription = "Guide XHTML cover page -> $imageEntry",
                                    originalWidth = decoded.originalWidth,
                                    originalHeight = decoded.originalHeight,
                                    sampleSize = decoded.sampleSize,
                                    extractedAuthor = opfData.dcCreator,
                                    elapsedMs = System.currentTimeMillis() - startTime
                                )
                            }
                        }
                    }
                }
            }

            // Step 5: Guarded Heuristic (Revision R2)
            // Accept undeclared image ONLY if filename contains 'cover' or it is the first spine image,
            // AND portrait-ish aspect ratio (height/width in 1.2..2.0),
            // AND width >= 300px.
            val candidateEntries = findGuardedCandidateImages(zip, opfFullPath, opfData)
            for ((candidatePath, candidateDesc) in candidateEntries) {
                val dims = BitmapDecodeUtils.decodeBounds { zip.openEntryStream(candidatePath) }
                if (dims != null && dims.width >= 300) {
                    val ratio = dims.height.toFloat() / dims.width.toFloat()
                    if (ratio in 1.2f..2.0f) {
                        val decoded = BitmapDecodeUtils.decodeSampledBitmap(
                            openStream = { zip.openEntryStream(candidatePath) },
                            reqWidth = reqWidth,
                            reqHeight = reqHeight,
                            knownBounds = dims
                        )
                        if (decoded != null) {
                            return CoverExtractionResult.Extracted(
                                bitmap = decoded.bitmap,
                                sourceFormat = "EPUB",
                                strategyDescription = "Guarded Heuristic ($candidateDesc) -> $candidatePath",
                                originalWidth = decoded.originalWidth,
                                originalHeight = decoded.originalHeight,
                                sampleSize = decoded.sampleSize,
                                extractedAuthor = opfData.dcCreator,
                                elapsedMs = System.currentTimeMillis() - startTime
                            )
                        }
                    }
                }
            }

            return CoverExtractionResult.NoCoverFound(
                reason = "No valid declared or heuristic cover artwork found in EPUB",
                extractedAuthor = opfData.dcCreator,
                elapsedMs = System.currentTimeMillis() - startTime
            )
    }

    internal fun findGuardedCandidateImages(
        zip: ZipArchiveAccess,
        opfFullPath: String,
        opfData: OpfPackageData
    ): List<Pair<String, String>> {
        val candidates = mutableListOf<Pair<String, String>>()

        // Heuristic A: Image entry whose filename contains "cover"
        for (item in opfData.manifestItems) {
            if (isImageEntry(item.href, item.mediaType)) {
                val filename = item.href.substringAfterLast('/').lowercase(Locale.US)
                if (filename.contains("cover")) {
                    val resolved = resolveZipEntryPath(opfFullPath, item.href)
                    val exact = zip.findEntryNameIgnoreCase(resolved)
                    if (exact != null) {
                        candidates.add(exact to "Filename contains 'cover'")
                    }
                }
            }
        }

        // Heuristic B: First image referenced from the first spine XHTML page
        val firstSpineId = opfData.spineItemrefs.firstOrNull()
        if (firstSpineId != null) {
            val firstSpineItem = opfData.manifestItems.firstOrNull { it.id == firstSpineId }
            if (firstSpineItem != null) {
                val spinePath = resolveZipEntryPath(opfFullPath, firstSpineItem.href)
                val spineEntry = zip.findEntryNameIgnoreCase(spinePath)
                if (spineEntry != null) {
                    val imageHref = extractImageHrefFromHtml(zip, spineEntry)
                    if (imageHref != null) {
                        val fullImagePath = resolveZipEntryPath(spinePath, imageHref)
                        val imageEntry = zip.findEntryNameIgnoreCase(fullImagePath)
                        if (imageEntry != null) {
                            candidates.add(imageEntry to "First spine document image")
                        }
                    }
                }
            }
        }

        return candidates
    }

    internal fun extractImageHrefFromHtml(zip: ZipArchiveAccess, htmlEntryName: String): String? {
        return try {
            val htmlContent = zip.openEntryStream(htmlEntryName)?.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var remaining = MAX_HTML_SNIFF_BYTES
                while (remaining > 0) {
                    val read = stream.read(buf, 0, minOf(buf.size, remaining))
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    remaining -= read
                }
                out.toString(Charsets.UTF_8.name())
            } ?: return null
            // Check for <image ... xlink:href="..." or href="...">
            val svgMatch = SVG_IMAGE_REGEX.find(htmlContent)
            if (svgMatch != null) {
                return svgMatch.groupValues[1]
            }

            // Check for <img ... src="...">
            val imgMatch = HTML_IMG_REGEX.find(htmlContent)
            imgMatch?.groupValues?.get(1)
        } catch (_: Exception) {
            null
        }
    }
}
