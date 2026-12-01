package com.naofunyan.bookcover.localization

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StringResourceParityTest {

    private data class StringEntry(
        val name: String,
        val value: String,
        val formatted: Boolean
    )

    private val formatSpecifierRegex = Regex(
        """%(?:(\d+)\$)?[-#+ 0,(]*(?:\d+)?(?:\.\d+)?([bBhHsScCdoxXeEfgGaAtT%])"""
    )

    private fun resolveAppResDir(): File {
        val candidates = listOf(
            File("src/main/res"),
            File("app/src/main/res")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate app/src/main/res from working dir ${File(".").absolutePath}")
    }

    private fun resolveDebugResDir(): File {
        val candidates = listOf(
            File("src/debug/res"),
            File("app/src/debug/res")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate app/src/debug/res from working dir ${File(".").absolutePath}")
    }

    private fun parseStringsXml(file: File): Map<String, StringEntry> {
        assertTrue("Missing strings resource file: ${file.absolutePath}", file.isFile)
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val result = linkedMapOf<String, StringEntry>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            val name = el.getAttribute("name")
            if (name.isBlank()) continue
            val formattedAttr = el.getAttribute("formatted")
            val formatted = !formattedAttr.equals("false", ignoreCase = true)
            result[name] = StringEntry(
                name = name,
                value = el.textContent.orEmpty(),
                formatted = formatted
            )
        }
        return result
    }

    private fun extractPlaceholders(raw: String): List<String> {
        val placeholders = mutableListOf<String>()
        var implicitIndex = 1
        for (match in formatSpecifierRegex.findAll(raw)) {
            val conversion = match.groupValues[2]
            if (conversion == "%") continue // escaped literal %%
            val explicitIdx = match.groupValues[1]
            val idx = if (explicitIdx.isNotEmpty()) explicitIdx else (implicitIndex++).toString()
            placeholders.add("$idx:${conversion.lowercase()}")
        }
        return placeholders.sorted()
    }

    @Test
    fun `EN and VI string resources have identical keys`() {
        val resDir = resolveAppResDir()
        val enStrings = parseStringsXml(File(resDir, "values/strings.xml"))
        val viStrings = parseStringsXml(File(resDir, "values-vi/strings.xml"))

        assertTrue("Expected non-empty EN strings.xml", enStrings.isNotEmpty())

        val missingInVi = enStrings.keys - viStrings.keys
        val extraInVi = viStrings.keys - enStrings.keys

        assertTrue(
            "Keys present in EN strings.xml but missing in values-vi/strings.xml: $missingInVi",
            missingInVi.isEmpty()
        )
        assertTrue(
            "Extra keys in values-vi/strings.xml not present in EN strings.xml: $extraInVi",
            extraInVi.isEmpty()
        )
    }

    @Test
    fun `EN and VI strings have matching format specifiers and non-empty translations`() {
        val resDir = resolveAppResDir()
        val enStrings = parseStringsXml(File(resDir, "values/strings.xml"))
        val viStrings = parseStringsXml(File(resDir, "values-vi/strings.xml"))

        val emptyTranslations = mutableListOf<String>()
        val mismatchedPlaceholders = mutableListOf<String>()

        for ((key, enEntry) in enStrings) {
            val viEntry = viStrings[key] ?: continue

            if (enEntry.value.isNotBlank() && viEntry.value.isBlank()) {
                emptyTranslations.add(key)
            }

            if (enEntry.formatted && viEntry.formatted) {
                val enSpecifiers = extractPlaceholders(enEntry.value)
                val viSpecifiers = extractPlaceholders(viEntry.value)
                if (enSpecifiers != viSpecifiers) {
                    mismatchedPlaceholders.add("$key (EN=$enSpecifiers vs VI=$viSpecifiers)")
                }
            }
        }

        assertEquals("Vietnamese strings must not be blank when English is non-blank", emptyList<String>(), emptyTranslations)
        assertEquals("Format placeholders must match between EN and VI", emptyList<String>(), mismatchedPlaceholders)
    }

    @Test
    fun `debug legacy string resources maintain EN and VI parity`() {
        val debugResDir = resolveDebugResDir()
        val enStrings = parseStringsXml(File(debugResDir, "values/legacy_strings.xml"))
        val viStrings = parseStringsXml(File(debugResDir, "values-vi/legacy_strings.xml"))

        assertEquals(enStrings.keys, viStrings.keys)
        for ((key, enEntry) in enStrings) {
            val viEntry = viStrings[key]!!
            assertTrue("Debug VI string $key must not be blank", viEntry.value.isNotBlank())
            if (enEntry.formatted && viEntry.formatted) {
                assertEquals(
                    "Debug format placeholders mismatch for $key",
                    extractPlaceholders(enEntry.value),
                    extractPlaceholders(viEntry.value)
                )
            }
        }
    }
}
