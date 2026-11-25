package com.booxcover.app.updates

import android.content.Context
import com.booxcover.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale

sealed class UpdateCheckState {
    data object Idle : UpdateCheckState()
    data object Checking : UpdateCheckState()
    data class UpToDate(val currentVersion: String) : UpdateCheckState()
    data class UpdateAvailable(val latestTag: String, val releaseUrl: String) : UpdateCheckState()
    data class Error(val message: String) : UpdateCheckState()
}

object GithubUpdateChecker {

    private const val RELEASES_API_URL =
        "https://api.github.com/repos/naofunyan/BooxCover/releases?per_page=10"
    internal const val RELEASES_PAGE_URL =
        "https://github.com/naofunyan/BooxCover/releases"
    internal const val MAX_RESPONSE_BYTES = 512 * 1024 // 512 KB ceiling for GitHub Releases JSON
    private const val MAX_TAG_LENGTH = 64
    private const val EXPECTED_RELEASE_PATH_PREFIX = "/naofunyan/booxcover/releases"

    suspend fun checkLatestRelease(
        currentVersion: String,
        context: Context? = null
    ): UpdateCheckState = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(RELEASES_API_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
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

            val body = connection.inputStream.use { readBoundedUtf8(it, MAX_RESPONSE_BYTES) }
            val includePreReleases = currentVersion.substringBefore('+').contains('-')
            val latest = parseLatestReleaseFromJson(body, includePreReleases = includePreReleases)
                ?: return@withContext UpdateCheckState.UpToDate(currentVersion)

            val (latestTag, releaseUrl) = latest
            if (compareReleaseVersions(currentVersion, latestTag) < 0) {
                UpdateCheckState.UpdateAvailable(
                    latestTag = latestTag,
                    releaseUrl = releaseUrl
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

    internal fun readBoundedUtf8(input: InputStream, maxBytes: Int = MAX_RESPONSE_BYTES): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) {
                throw IOException("GitHub API response exceeded safety limit ($maxBytes bytes)")
            }
            out.write(buf, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    /**
     * Validates that a release URL returned by the API strictly points to HTTPS on `github.com`
     * under `/naofunyan/BooxCover/releases`, falling back to [RELEASES_PAGE_URL] otherwise.
     */
    internal fun sanitizeReleaseUrl(rawUrl: String?): String {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return RELEASES_PAGE_URL
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return RELEASES_PAGE_URL
        }
        if (!uri.scheme.equals("https", ignoreCase = true)) return RELEASES_PAGE_URL
        if (!uri.host.equals("github.com", ignoreCase = true)) return RELEASES_PAGE_URL
        if (uri.port != -1 || uri.userInfo != null) return RELEASES_PAGE_URL
        val rawPath = uri.rawPath ?: return RELEASES_PAGE_URL
        if (rawPath.contains("..") || rawPath.contains('\\')) return RELEASES_PAGE_URL
        val normalizedPath = rawPath.lowercase(Locale.ROOT)
        val validPrefix = normalizedPath == EXPECTED_RELEASE_PATH_PREFIX ||
            normalizedPath.startsWith("$EXPECTED_RELEASE_PATH_PREFIX/")
        return if (validPrefix) trimmed else RELEASES_PAGE_URL
    }

    internal fun parseLatestReleaseFromJson(
        jsonText: String,
        includePreReleases: Boolean = true
    ): Pair<String, String>? {
        val objects = splitTopLevelJsonObjects(jsonText)
        for (obj in objects) {
            val fields = parseTopLevelFields(obj)
            if (fields["draft"]?.equals("true", ignoreCase = true) == true) continue
            if (!includePreReleases && fields["prerelease"]?.equals("true", ignoreCase = true) == true) continue
            val tag = fields["tag_name"]
                ?.trim()
                ?.filter { !it.isISOControl() }
                ?.take(MAX_TAG_LENGTH)
                .orEmpty()
            if (tag.isNotEmpty()) {
                val safeUrl = sanitizeReleaseUrl(fields["html_url"])
                return tag to safeUrl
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

    /**
     * Parses only top-level string and primitive fields of a single JSON object `{...}`,
     * skipping nested objects (such as `author`) and arrays (such as `assets`) so nested
     * `html_url` / `draft` tokens or text inside `body` can never shadow top-level fields.
     */
    private fun parseTopLevelFields(jsonObj: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        val len = jsonObj.length
        var i = 0

        fun skipWhitespace() {
            while (i < len && jsonObj[i].isWhitespace()) i++
        }

        fun readJsonString(): String? {
            if (i >= len || jsonObj[i] != '"') return null
            i++ // skip opening quote
            val sb = StringBuilder()
            while (i < len) {
                val ch = jsonObj[i++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= len) return sb.toString()
                        when (val esc = jsonObj[i++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 <= len) {
                                    val hex = jsonObj.substring(i, i + 4)
                                    val codePoint = hex.toIntOrNull(16)
                                    if (codePoint != null) {
                                        sb.append(codePoint.toChar())
                                        i += 4
                                    }
                                }
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return null
        }

        fun skipNestedComposite() {
            var depth = 0
            var inStr = false
            var esc = false
            while (i < len) {
                val ch = jsonObj[i++]
                if (inStr) {
                    if (esc) {
                        esc = false
                    } else if (ch == '\\') {
                        esc = true
                    } else if (ch == '"') {
                        inStr = false
                    }
                } else {
                    when (ch) {
                        '"' -> inStr = true
                        '{', '[' -> depth++
                        '}', ']' -> {
                            depth--
                            if (depth <= 0) return
                        }
                    }
                }
            }
        }

        skipWhitespace()
        if (i >= len || jsonObj[i] != '{') return emptyMap()
        i++ // skip '{'

        while (i < len) {
            skipWhitespace()
            if (i >= len || jsonObj[i] == '}') break
            if (jsonObj[i] == ',') {
                i++
                continue
            }
            val key = readJsonString() ?: break
            skipWhitespace()
            if (i >= len || jsonObj[i] != ':') break
            i++ // skip ':'
            skipWhitespace()
            if (i >= len) break

            when (jsonObj[i]) {
                '"' -> {
                    val strVal = readJsonString() ?: break
                    result[key] = strVal
                }
                '{', '[' -> skipNestedComposite()
                else -> {
                    val start = i
                    while (i < len && jsonObj[i] != ',' && jsonObj[i] != '}' && !jsonObj[i].isWhitespace()) {
                        i++
                    }
                    val token = jsonObj.substring(start, i)
                    if (token != "null") {
                        result[key] = token
                    }
                }
            }
        }
        return result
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
                else -> asSeg.lowercase(Locale.ROOT).compareTo(bsSeg.lowercase(Locale.ROOT))
            }
            if (cmp != 0) return cmp
        }
        return 0
    }
}
