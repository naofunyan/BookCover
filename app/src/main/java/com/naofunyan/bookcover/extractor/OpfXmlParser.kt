package com.naofunyan.bookcover.extractor

import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.io.StringReader
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory

data class OpfManifestItem(
    val id: String,
    val href: String,
    val mediaType: String,
    val properties: String = ""
)

data class OpfMetaTag(
    val name: String? = null,
    val content: String? = null
)

data class OpfGuideReference(
    val type: String,
    val href: String
)

data class OpfPackageData(
    val manifestItems: List<OpfManifestItem> = emptyList(),
    val metaTags: List<OpfMetaTag> = emptyList(),
    val guideReferences: List<OpfGuideReference> = emptyList(),
    val dcTitle: String? = null,
    val dcCreator: String? = null,
    val spineItemrefs: List<String> = emptyList()
)

interface OpfXmlParser {
    fun parseContainerXml(inputStream: InputStream): String?
    fun parseOpf(inputStream: InputStream): OpfPackageData
}

internal const val MAX_XML_DOCUMENT_BYTES = 2 * 1024 * 1024L // 2 MB ceiling for container.xml / content.opf
internal const val MAX_XML_NESTING_DEPTH = 64
internal const val MAX_XML_EVENTS = 100_000
internal const val MAX_OPF_COLLECTION_ITEMS = 20_000

/**
 * Standard Android streaming implementation using XmlPullParser with strict size,
 * depth, event-count, and DOCDECL restrictions.
 */
class AndroidXmlPullParser : OpfXmlParser {

    private fun createPullParser(inputStream: InputStream): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
            runCatching { setFeature(XmlPullParser.FEATURE_VALIDATION, false) }
        }
        return factory.newPullParser().apply {
            runCatching { setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
            setInput(BoundedInputStream(inputStream, MAX_XML_DOCUMENT_BYTES), null)
        }
    }

    override fun parseContainerXml(inputStream: InputStream): String? {
        return try {
            val parser = createPullParser(inputStream)
            var eventType = parser.eventType
            var events = 0
            while (eventType != XmlPullParser.END_DOCUMENT && events < MAX_XML_EVENTS) {
                events++
                if (parser.depth > MAX_XML_NESTING_DEPTH) return null
                if (eventType == XmlPullParser.DOCDECL) return null
                if (eventType == XmlPullParser.START_TAG && parser.name.equals("rootfile", ignoreCase = true)) {
                    val fullPath = parser.getAttributeValue(null, "full-path")
                        ?: (0 until parser.attributeCount).firstNotNullOfOrNull { i ->
                            if (parser.getAttributeName(i).equals("full-path", ignoreCase = true)) {
                                parser.getAttributeValue(i)
                            } else null
                        }
                    if (!fullPath.isNullOrBlank()) {
                        return fullPath.trim()
                    }
                }
                eventType = parser.next()
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    override fun parseOpf(inputStream: InputStream): OpfPackageData {
        val manifestItems = mutableListOf<OpfManifestItem>()
        val metaTags = mutableListOf<OpfMetaTag>()
        val guideReferences = mutableListOf<OpfGuideReference>()
        val spineItemrefs = mutableListOf<String>()
        var dcTitle: String? = null
        var dcCreator: String? = null

        try {
            val parser = createPullParser(inputStream)
            var eventType = parser.eventType
            var events = 0
            while (eventType != XmlPullParser.END_DOCUMENT && events < MAX_XML_EVENTS) {
                events++
                if (parser.depth > MAX_XML_NESTING_DEPTH) break
                if (eventType == XmlPullParser.DOCDECL) return OpfPackageData()
                if (eventType == XmlPullParser.START_TAG) {
                    val tagName = parser.name.lowercase(Locale.ROOT)
                    when {
                        tagName == "item" && manifestItems.size < MAX_OPF_COLLECTION_ITEMS -> {
                            var id: String? = null
                            var href: String? = null
                            var mediaType: String? = null
                            var properties: String? = null

                            for (i in 0 until parser.attributeCount) {
                                when (parser.getAttributeName(i).lowercase(Locale.ROOT)) {
                                    "id" -> id = parser.getAttributeValue(i)
                                    "href" -> href = parser.getAttributeValue(i)
                                    "media-type" -> mediaType = parser.getAttributeValue(i)
                                    "properties" -> properties = parser.getAttributeValue(i)
                                }
                            }
                            if (!id.isNullOrBlank() && !href.isNullOrBlank()) {
                                manifestItems.add(
                                    OpfManifestItem(
                                        id = id.trim(),
                                        href = href.trim(),
                                        mediaType = (mediaType ?: "").trim(),
                                        properties = (properties ?: "").trim()
                                    )
                                )
                            }
                        }
                        tagName == "meta" && metaTags.size < MAX_OPF_COLLECTION_ITEMS -> {
                            var name: String? = null
                            var content: String? = null

                            for (i in 0 until parser.attributeCount) {
                                when (parser.getAttributeName(i).lowercase(Locale.ROOT)) {
                                    "name" -> name = parser.getAttributeValue(i)
                                    "content" -> content = parser.getAttributeValue(i)
                                }
                            }
                            metaTags.add(
                                OpfMetaTag(
                                    name = name?.trim(),
                                    content = content?.trim()
                                )
                            )
                        }
                        tagName == "reference" && guideReferences.size < MAX_OPF_COLLECTION_ITEMS -> {
                            var type: String? = null
                            var href: String? = null

                            for (i in 0 until parser.attributeCount) {
                                when (parser.getAttributeName(i).lowercase(Locale.ROOT)) {
                                    "type" -> type = parser.getAttributeValue(i)
                                    "href" -> href = parser.getAttributeValue(i)
                                }
                            }
                            if (!type.isNullOrBlank() && !href.isNullOrBlank()) {
                                guideReferences.add(
                                    OpfGuideReference(
                                        type = type.trim(),
                                        href = href.trim()
                                    )
                                )
                            }
                        }
                        tagName == "itemref" && spineItemrefs.size < MAX_OPF_COLLECTION_ITEMS -> {
                            val idref = parser.getAttributeValue(null, "idref")
                                ?: (0 until parser.attributeCount).firstNotNullOfOrNull { i ->
                                    if (parser.getAttributeName(i).equals("idref", ignoreCase = true)) {
                                        parser.getAttributeValue(i)
                                    } else null
                                }
                            if (!idref.isNullOrBlank()) {
                                spineItemrefs.add(idref.trim())
                            }
                        }
                        tagName == "title" || tagName == "dc:title" -> {
                            if (dcTitle == null) {
                                val t = try {
                                    parser.nextText()
                                } catch (_: Exception) {
                                    null
                                }
                                if (!t.isNullOrBlank()) dcTitle = t.trim()
                            }
                        }
                        tagName == "creator" || tagName == "dc:creator" -> {
                            if (dcCreator == null) {
                                val c = try {
                                    parser.nextText()
                                } catch (_: Exception) {
                                    null
                                }
                                if (!c.isNullOrBlank()) dcCreator = c.trim()
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Throwable) {}

        return OpfPackageData(
            manifestItems = manifestItems,
            metaTags = metaTags,
            guideReferences = guideReferences,
            dcTitle = dcTitle,
            dcCreator = dcCreator,
            spineItemrefs = spineItemrefs
        )
    }
}

/**
 * Hardened Java DOM parser fallback that runs in both Android and standard JVM unit tests
 * with DOCTYPE declarations, external entities, XInclude, and unbounded streams disabled.
 */
class DomOpfXmlParser : OpfXmlParser {

    private fun createSafeDocumentBuilder(): DocumentBuilder {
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
        return factory.newDocumentBuilder().apply {
            setEntityResolver { _, _ -> InputSource(StringReader("")) }
        }
    }

    override fun parseContainerXml(inputStream: InputStream): String? {
        return try {
            val builder = createSafeDocumentBuilder()
            val doc = builder.parse(BoundedInputStream(inputStream, MAX_XML_DOCUMENT_BYTES))
            val rootfiles = doc.getElementsByTagNameNS("*", "rootfile")
            val limit = minOf(rootfiles.length, MAX_OPF_COLLECTION_ITEMS)
            for (i in 0 until limit) {
                val node = rootfiles.item(i)
                if (node is Element) {
                    val fullPath = node.getAttribute("full-path")
                    if (fullPath.isNotBlank()) {
                        return fullPath.trim()
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    override fun parseOpf(inputStream: InputStream): OpfPackageData {
        val manifestItems = mutableListOf<OpfManifestItem>()
        val metaTags = mutableListOf<OpfMetaTag>()
        val guideReferences = mutableListOf<OpfGuideReference>()
        val spineItemrefs = mutableListOf<String>()
        var dcTitle: String? = null
        var dcCreator: String? = null

        try {
            val builder = createSafeDocumentBuilder()
            val doc = builder.parse(BoundedInputStream(inputStream, MAX_XML_DOCUMENT_BYTES))

            // Manifest
            val itemNodes = doc.getElementsByTagNameNS("*", "item")
            for (i in 0 until minOf(itemNodes.length, MAX_OPF_COLLECTION_ITEMS)) {
                val el = itemNodes.item(i) as? Element ?: continue
                val id = el.getAttribute("id")
                val href = el.getAttribute("href")
                val mediaType = el.getAttribute("media-type")
                val properties = el.getAttribute("properties")
                if (id.isNotBlank() && href.isNotBlank()) {
                    manifestItems.add(
                        OpfManifestItem(
                            id = id.trim(),
                            href = href.trim(),
                            mediaType = mediaType.trim(),
                            properties = properties.trim()
                        )
                    )
                }
            }

            // Meta tags
            val metaNodes = doc.getElementsByTagNameNS("*", "meta")
            for (i in 0 until minOf(metaNodes.length, MAX_OPF_COLLECTION_ITEMS)) {
                val el = metaNodes.item(i) as? Element ?: continue
                val name = el.getAttribute("name").ifBlank { null }
                val content = el.getAttribute("content").ifBlank { null }
                metaTags.add(OpfMetaTag(name = name, content = content))
            }

            // Guide
            val refNodes = doc.getElementsByTagNameNS("*", "reference")
            for (i in 0 until minOf(refNodes.length, MAX_OPF_COLLECTION_ITEMS)) {
                val el = refNodes.item(i) as? Element ?: continue
                val type = el.getAttribute("type")
                val href = el.getAttribute("href")
                if (type.isNotBlank() && href.isNotBlank()) {
                    guideReferences.add(
                        OpfGuideReference(
                            type = type.trim(),
                            href = href.trim()
                        )
                    )
                }
            }

            // Spine
            val itemrefNodes = doc.getElementsByTagNameNS("*", "itemref")
            for (i in 0 until minOf(itemrefNodes.length, MAX_OPF_COLLECTION_ITEMS)) {
                val el = itemrefNodes.item(i) as? Element ?: continue
                val idref = el.getAttribute("idref")
                if (idref.isNotBlank()) {
                    spineItemrefs.add(idref.trim())
                }
            }

            // Dublin core title and creator
            val titleNodes = doc.getElementsByTagNameNS("*", "title")
            if (titleNodes.length > 0) {
                dcTitle = titleNodes.item(0).textContent?.trim()?.ifBlank { null }
            }
            val creatorNodes = doc.getElementsByTagNameNS("*", "creator")
            if (creatorNodes.length > 0) {
                dcCreator = creatorNodes.item(0).textContent?.trim()?.ifBlank { null }
            }
        } catch (_: Throwable) {}

        return OpfPackageData(
            manifestItems = manifestItems,
            metaTags = metaTags,
            guideReferences = guideReferences,
            dcTitle = dcTitle,
            dcCreator = dcCreator,
            spineItemrefs = spineItemrefs
        )
    }
}

object OpfXmlParserFactory {
    fun create(): OpfXmlParser {
        return try {
            XmlPullParserFactory.newInstance()
            AndroidXmlPullParser()
        } catch (_: Throwable) {
            DomOpfXmlParser()
        }
    }
}
