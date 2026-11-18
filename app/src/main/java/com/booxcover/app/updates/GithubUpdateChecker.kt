package com.booxcover.app.updates

import android.content.Context
import com.booxcover.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

sealed class UpdateCheckState {
    data object Idle : UpdateCheckState()
    data object Checking : UpdateCheckState()
    data class UpToDate(val currentVersion: String) : UpdateCheckState()
    data class UpdateAvailable(val latestTag: String, val releaseUrl: String) : UpdateCheckState()
    data class Error(val message: String) : UpdateCheckState()
}

object GithubUpdateChecker {

    private const val RELEASES_API_URL =
        "https://api.github.com/repos/naofunyan/BooxCover/releases?per_page=5"
    private const val RELEASES_PAGE_URL =
        "https://github.com/naofunyan/BooxCover/releases"

    suspend fun checkLatestRelease(
        currentVersion: String,
        context: Context? = null
    ): UpdateCheckState = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(RELEASES_API_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "BooxCover/$currentVersion")
            }

            val code = connection.responseCode
            if (code !in 200..299) {
                val msg = context?.getString(R.string.update_error_http, code)
                    ?: "GitHub API returned HTTP $code"
                return@withContext UpdateCheckState.Error(msg)
            }

            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val latest = parseLatestReleaseFromJson(body)
                ?: return@withContext UpdateCheckState.UpToDate(currentVersion)

            val (latestTag, releaseUrl) = latest
            if (compareReleaseVersions(currentVersion, latestTag) < 0) {
                UpdateCheckState.UpdateAvailable(
                    latestTag = latestTag,
                    releaseUrl = releaseUrl.ifBlank { RELEASES_PAGE_URL }
                )
            } else {
                UpdateCheckState.UpToDate(currentVersion)
            }
        } catch (e: Exception) {
            val fallbackMsg = context?.getString(R.string.update_error_unreachable) ?: "Unable to reach GitHub"
            UpdateCheckState.Error(e.message ?: fallbackMsg)
        } finally {
            connection?.disconnect()
        }
    }

    internal fun parseLatestReleaseFromJson(jsonText: String): Pair<String, String>? {
        val objects = splitTopLevelJsonObjects(jsonText)
        for (obj in objects) {
            if (isDraftRelease(obj)) continue
            val tag = extractJsonStringField(obj, "tag_name")?.trim().orEmpty()
            if (tag.isNotEmpty()) {
                val url = extractJsonStringField(obj, "html_url")?.trim().orEmpty()
                return tag to url.ifBlank { RELEASES_PAGE_URL }
            }
        }
        return null
    }

    private fun splitTopLevelJsonObjects(jsonText: String): List<String> {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) return emptyList()

        val objects = mutableListOf<String>()
        var inString = false
        var escaped = false
        var depth = 0
        val objDepthTarget = if (trimmed.startsWith("[")) 1 else 0
        var objStart = -1

        for (i in trimmed.indices) {
            val ch = trimmed[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '[', '{' -> {
                    if (ch == '{' && depth == objDepthTarget) {
                        objStart = i
                    }
                    depth++
                }
                ']', '}' -> {
                    depth--
                    if (ch == '}' && depth == objDepthTarget && objStart >= 0) {
                        objects.add(trimmed.substring(objStart, i + 1))
                        objStart = -1
                    }
                }
            }
        }
        return objects
    }

    private fun extractJsonStringField(jsonObj: String, fieldName: String): String? {
        val pattern = Regex(""""${Regex.escape(fieldName)}"\s*:\s*"((?:\\.|[^"\\])*)"""")
        val raw = pattern.find(jsonObj)?.groupValues?.getOrNull(1) ?: return null
        return raw.replace("\\/", "/").replace("\\\"", "\"")
    }

    private fun isDraftRelease(jsonObj: String): Boolean {
        val pattern = Regex(""""draft"\s*:\s*(true|false)""")
        return pattern.find(jsonObj)?.groupValues?.getOrNull(1)?.toBooleanStrictOrNull() == true
    }

    /**
     * Compares [currentVersion] against [latestTag] using SemVer + pre-release precedence.
     * Returns `< 0` when [latestTag] is newer than [currentVersion], `0` when equal, `> 0` when older.
     */
    internal fun compareReleaseVersions(currentVersion: String, latestTag: String): Int {
        val a = parseVersion(currentVersion)
        val b = parseVersion(latestTag)
        val maxLen = maxOf(a.core.size, b.core.size)
        for (i in 0 until maxLen) {
            val av = a.core.getOrElse(i) { 0 }
            val bv = b.core.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        return when {
            a.preRelease.isEmpty() && b.preRelease.isEmpty() -> 0
            a.preRelease.isEmpty() -> 1
            b.preRelease.isEmpty() -> -1
            else -> comparePreRelease(a.preRelease, b.preRelease)
        }
    }

    private data class ParsedVersion(val core: List<Int>, val preRelease: List<String>)

    private fun parseVersion(raw: String): ParsedVersion {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        val noBuildMeta = cleaned.substringBefore('+')
        val corePart = noBuildMeta.substringBefore('-')
        val prePart = if ('-' in noBuildMeta) noBuildMeta.substringAfter('-') else ""
        val coreNums = corePart.split('.').map { it.toIntOrNull() ?: 0 }
        val preParts = if (prePart.isEmpty()) emptyList() else prePart.split('.', '-').filter { it.isNotEmpty() }
        return ParsedVersion(coreNums, preParts)
    }

    private fun comparePreRelease(a: List<String>, b: List<String>): Int {
        val maxLen = maxOf(a.size, b.size)
        for (i in 0 until maxLen) {
            if (i >= a.size) return -1
            if (i >= b.size) return 1
            val asSeg = a[i]
            val bsSeg = b[i]
            val an = asSeg.toIntOrNull()
            val bn = bsSeg.toIntOrNull()
            val cmp = when {
                an != null && bn != null -> an.compareTo(bn)
                an != null -> -1
                bn != null -> 1
                else -> asSeg.lowercase().compareTo(bsSeg.lowercase())
            }
            if (cmp != 0) return cmp
        }
        return 0
    }
}
