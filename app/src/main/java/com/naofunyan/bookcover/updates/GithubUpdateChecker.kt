package com.naofunyan.bookcover.updates

import android.content.Context
import com.naofunyan.bookcover.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale

data class GithubReleaseInfo(
    val tagName: String,
    val releaseUrl: String,
    val releaseNotes: String = "",
    val apkAssetName: String? = null,
    val apkDownloadUrl: String? = null,
    val apkSizeBytes: Long = 0L,
    val checksumUrl: String? = null
) {
    val supportsInAppUpdate: Boolean
        get() = !apkAssetName.isNullOrBlank() &&
            !apkDownloadUrl.isNullOrBlank() &&
            !checksumUrl.isNullOrBlank()
}

data class UpdateCheckResponse(
    val state: UpdateCheckState,
    val etag: String? = null,
    val notModified: Boolean = false
)

sealed class UpdateCheckState {
    data object Idle : UpdateCheckState()
    data object Checking : UpdateCheckState()
    data class UpToDate(val currentVersion: String) : UpdateCheckState()
    data class UpdateAvailable(val release: GithubReleaseInfo) : UpdateCheckState() {
        val latestTag: String get() = release.tagName
    }
    data class Error(val message: String) : UpdateCheckState()
}

object GithubUpdateChecker {

    private const val RELEASES_API_URL =
        "https://api.github.com/repos/naofunyan/BookCover/releases?per_page=10"
    internal const val RELEASES_PAGE_URL =
        "https://github.com/naofunyan/BookCover/releases"
    internal const val MAX_RESPONSE_BYTES = 512 * 1024 // 512 KB ceiling for GitHub Releases JSON
    internal const val MAX_CHECKSUMS_BYTES = 64 * 1024 // 64 KB ceiling for checksums-sha256.txt
    internal const val MAX_APK_BYTES = 50L * 1024L * 1024L // 50 MB ceiling for release APK
    internal const val CHECKSUMS_ASSET_NAME = "checksums-sha256.txt"
    private const val MAX_TAG_LENGTH = 64
    private const val MAX_NOTES_LENGTH = 4000
    private const val EXPECTED_RELEASE_PATH_PREFIX = "/naofunyan/bookcover/releases"
    private const val EXPECTED_DOWNLOAD_PATH_PREFIX = "/naofunyan/bookcover/releases/download/"

    private val ALLOWED_ASSET_REDIRECT_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com"
    )

    suspend fun checkLatestReleaseWithCache(
        currentVersion: String,
        context: Context? = null,
        ifNoneMatchEtag: String? = null,
        cachedRelease: GithubReleaseInfo? = null
    ): UpdateCheckResponse = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(RELEASES_API_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "BookCover/$currentVersion")
                if (!ifNoneMatchEtag.isNullOrBlank()) {
                    setRequestProperty("If-None-Match", ifNoneMatchEtag.trim())
                }
            }

            val code = connection.responseCode
            val responseEtag = connection.getHeaderField("ETag")?.trim()?.takeIf { it.isNotEmpty() }

            if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                val state = if (cachedRelease != null &&
                    cachedRelease.supportsInAppUpdate &&
                    compareReleaseVersions(currentVersion, cachedRelease.tagName) < 0
                ) {
                    UpdateCheckState.UpdateAvailable(cachedRelease)
                } else {
                    UpdateCheckState.UpToDate(currentVersion)
                }
                return@withContext UpdateCheckResponse(
                    state = state,
                    etag = responseEtag ?: ifNoneMatchEtag,
                    notModified = true
                )
            }

            if (code !in 200..299) {
                val msg = context?.getString(R.string.update_error_http, code)
                    ?: "GitHub API returned HTTP $code"
                return@withContext UpdateCheckResponse(
                    state = UpdateCheckState.Error(msg),
                    etag = ifNoneMatchEtag
                )
            }

            val body = connection.inputStream.use { readBoundedUtf8(it, MAX_RESPONSE_BYTES) }
            val includePreReleases = currentVersion.substringBefore('+').contains('-')
            val latest = parseLatestReleaseFromJson(body, includePreReleases = includePreReleases)
                ?: return@withContext UpdateCheckResponse(
                    state = UpdateCheckState.UpToDate(currentVersion),
                    etag = responseEtag
                )

            val state = if (compareReleaseVersions(currentVersion, latest.tagName) < 0) {
                UpdateCheckState.UpdateAvailable(latest)
            } else {
                UpdateCheckState.UpToDate(currentVersion)
            }
            UpdateCheckResponse(state = state, etag = responseEtag)
        } catch (e: Exception) {
            val fallbackMsg = context?.getString(R.string.update_error_unreachable) ?: "Unable to reach GitHub"
            UpdateCheckResponse(
                state = UpdateCheckState.Error(e.message ?: fallbackMsg),
                etag = ifNoneMatchEtag
            )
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
     * under `/naofunyan/BookCover/releases`, falling back to [RELEASES_PAGE_URL] otherwise.
     */
    internal fun sanitizeReleaseUrl(rawUrl: String?): String {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return RELEASES_PAGE_URL
        val uri = parseStrictHttpsUri(trimmed) ?: return RELEASES_PAGE_URL
        if (!uri.host.equals("github.com", ignoreCase = true)) return RELEASES_PAGE_URL
        val rawPath = uri.rawPath ?: return RELEASES_PAGE_URL
        if (rawPath.contains("..") || rawPath.contains('\\')) return RELEASES_PAGE_URL
        val normalizedPath = rawPath.lowercase(Locale.ROOT)
        val validPrefix = normalizedPath == EXPECTED_RELEASE_PATH_PREFIX ||
            normalizedPath.startsWith("$EXPECTED_RELEASE_PATH_PREFIX/")
        return if (validPrefix) trimmed else RELEASES_PAGE_URL
    }

    /**
     * Validates that a release asset download URL strictly points to HTTPS on `github.com`
     * under `/naofunyan/BookCover/releases/download/`. Returns `null` if unsafe.
     */
    internal fun sanitizeAssetDownloadUrl(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val uri = parseStrictHttpsUri(trimmed) ?: return null
        if (!uri.host.equals("github.com", ignoreCase = true)) return null
        val rawPath = uri.rawPath ?: return null
        if (rawPath.contains("..") || rawPath.contains('\\')) return null
        val normalizedPath = rawPath.lowercase(Locale.ROOT)
        return if (normalizedPath.startsWith(EXPECTED_DOWNLOAD_PATH_PREFIX)) trimmed else null
    }

    /**
     * Validates redirect targets encountered while downloading release assets from GitHub
     * (GitHub serves release binaries via HTTPS 302 redirects to `objects.githubusercontent.com`
     * or `release-assets.githubusercontent.com`).
     */
    internal fun isAllowedAssetRedirectUrl(rawUrl: String?): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val uri = parseStrictHttpsUri(trimmed) ?: return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        if (host !in ALLOWED_ASSET_REDIRECT_HOSTS) return false
        val rawPath = uri.rawPath ?: return false
        if (rawPath.contains("..") || rawPath.contains('\\')) return false
        if (host == "github.com") {
            return rawPath.lowercase(Locale.ROOT).startsWith(EXPECTED_DOWNLOAD_PATH_PREFIX)
        }
        return rawPath.startsWith("/")
    }

    private fun parseStrictHttpsUri(rawUrl: String): URI? {
        val uri = try {
            URI(rawUrl)
        } catch (_: Exception) {
            return null
        }
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (uri.host.isNullOrBlank()) return null
        if (uri.port != -1 || uri.userInfo != null) return null
        return uri
    }

    /**
     * Parses a `sha256sum` formatted manifest (`<64-hex>  <filename>` or `<64-hex> *<filename>`)
     * and returns the lowercase 64-character hex digest for [assetFileName], or `null` if absent.
     */
    internal fun parseChecksumForAsset(checksumsText: String, assetFileName: String): String? {
        val targetName = assetFileName.trim()
        if (targetName.isEmpty()) return null
        for (rawLine in checksumsText.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val firstWs = line.indexOfFirst { it == ' ' || it == '\t' }
            if (firstWs != 64) continue
            val digest = line.substring(0, 64)
            if (!digest.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) continue
            val rawFile = line.substring(firstWs).trimStart().removePrefix("*").removePrefix("./")
            val baseName = rawFile.substringAfterLast('/')
            if (baseName.equals(targetName, ignoreCase = false)) {
                return digest.lowercase(Locale.ROOT)
            }
        }
        return null
    }

    /**
     * Formats GitHub Release Markdown body into clean, E-Ink readable changelog text and
     * removes the automated `### Verification` checksum footer added by `.github/workflows/release.yml`.
     */
    internal fun formatReleaseNotes(rawBody: String?): String {
        if (rawBody.isNullOrBlank()) return ""
        val normalized = rawBody.replace("\r\n", "\n").replace("\r", "\n")
        val cleanedLines = mutableListOf<String>()
        var skippingVerificationSection = false

        for (rawLine in normalized.lineSequence()) {
            val trimmed = rawLine.trim()
            val headingText = trimmed.trimStart('#').trim()
            val isHeading = trimmed.startsWith("#") && headingText.isNotEmpty()

            if (isHeading && headingText.equals("Verification", ignoreCase = true)) {
                skippingVerificationSection = true
                continue
            }
            if (skippingVerificationSection) {
                if (isHeading) {
                    skippingVerificationSection = false
                } else {
                    continue
                }
            }

            val line = when {
                isHeading -> headingText.uppercase(Locale.ROOT)
                trimmed.startsWith("- ") || trimmed.startsWith("* ") ->
                    "• " + cleanInlineMarkdown(trimmed.substring(2).trim())
                else -> cleanInlineMarkdown(trimmed)
            }
            if (line.isEmpty() && (cleanedLines.isEmpty() || cleanedLines.last().isEmpty())) {
                continue
            }
            cleanedLines.add(line)
        }

        while (cleanedLines.isNotEmpty() && cleanedLines.last().isEmpty()) {
            cleanedLines.removeAt(cleanedLines.lastIndex)
        }

        val joined = cleanedLines.joinToString("\n").trim()
        return if (joined.length > MAX_NOTES_LENGTH) {
            joined.take(MAX_NOTES_LENGTH).trimEnd() + "…"
        } else {
            joined
        }
    }

    private fun cleanInlineMarkdown(text: String): String {
        if (text.isEmpty()) return ""
        var s = text
        // Convert markdown links [label](url) -> label
        s = s.replace(Regex("\\[([^]]+)]\\([^)]+\\)"), "$1")
        // Strip bold/italic/code markers
        s = s.replace("**", "").replace("__", "").replace("`", "")
        // Strip control characters except tab
        s = s.filter { !it.isISOControl() || it == '\t' }
        return s.trim()
    }

    internal fun parseLatestReleaseFromJson(
        jsonText: String,
        includePreReleases: Boolean = true,
        requireInstallableAssets: Boolean = true
    ): GithubReleaseInfo? {
        val objects = splitTopLevelJsonObjects(jsonText)
        for (obj in objects) {
            val parsed = parseReleaseObject(obj)
            val fields = parsed.fields
            if (fields["draft"]?.equals("true", ignoreCase = true) == true) continue
            if (!includePreReleases && fields["prerelease"]?.equals("true", ignoreCase = true) == true) continue
            val tag = fields["tag_name"]
                ?.trim()
                ?.filter { !it.isISOControl() }
                ?.take(MAX_TAG_LENGTH)
                .orEmpty()
            if (tag.isNotEmpty()) {
                val safeUrl = sanitizeReleaseUrl(fields["html_url"])
                val notes = formatReleaseNotes(fields["body"])
                val assets = parseAssetsArray(parsed.assetsJson)
                val apkAsset = selectGithubApkAsset(tag, assets)
                val checksumAsset = assets.firstOrNull {
                    it.name.equals(CHECKSUMS_ASSET_NAME, ignoreCase = true) &&
                        sanitizeAssetDownloadUrl(it.downloadUrl) != null
                }
                val safeApkUrl = apkAsset?.let { sanitizeAssetDownloadUrl(it.downloadUrl) }
                val safeChecksumUrl = checksumAsset?.let { sanitizeAssetDownloadUrl(it.downloadUrl) }
                val releaseInfo = GithubReleaseInfo(
                    tagName = tag,
                    releaseUrl = safeUrl,
                    releaseNotes = notes,
                    apkAssetName = if (safeApkUrl != null) apkAsset.name else null,
                    apkDownloadUrl = safeApkUrl,
                    apkSizeBytes = if (safeApkUrl != null) apkAsset.sizeBytes.coerceAtLeast(0L) else 0L,
                    checksumUrl = safeChecksumUrl
                )
                // Wait until GitHub Actions finishes attaching both the signed APK and checksum manifest
                // before advertising a release to users.
                if (requireInstallableAssets && !releaseInfo.supportsInAppUpdate) continue
                return releaseInfo
            }
        }
        return null
    }

    private data class ParsedAsset(
        val name: String,
        val downloadUrl: String,
        val sizeBytes: Long
    )

    private fun parseAssetsArray(assetsJson: String?): List<ParsedAsset> {
        if (assetsJson.isNullOrBlank()) return emptyList()
        val objects = splitTopLevelJsonObjects(assetsJson)
        return objects.mapNotNull { obj ->
            val fields = parseReleaseObject(obj, captureAssets = false).fields
            val name = fields["name"]?.trim()?.filter { !it.isISOControl() }.orEmpty()
            val url = fields["browser_download_url"]?.trim().orEmpty()
            val size = fields["size"]?.toLongOrNull() ?: 0L
            if (name.isNotEmpty() && url.isNotEmpty()) {
                ParsedAsset(name = name, downloadUrl = url, sizeBytes = size)
            } else {
                null
            }
        }
    }

    private fun selectGithubApkAsset(tag: String, assets: List<ParsedAsset>): ParsedAsset? {
        val exactName = "BookCover-$tag-github.apk"
        val validCandidates = assets.filter { asset ->
            val lower = asset.name.lowercase(Locale.ROOT)
            lower.endsWith("-github.apk") &&
                !lower.contains("unsigned") &&
                !lower.contains("-play") &&
                !lower.contains("-fdroid") &&
                asset.sizeBytes in 0L..MAX_APK_BYTES &&
                sanitizeAssetDownloadUrl(asset.downloadUrl) != null
        }
        return validCandidates.firstOrNull { it.name.equals(exactName, ignoreCase = true) }
            ?: validCandidates.firstOrNull()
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

    private data class ParsedReleaseObject(
        val fields: Map<String, String>,
        val assetsJson: String?
    )

    /**
     * Parses only top-level string and primitive fields of a single JSON object `{...}`,
     * skipping nested objects (such as `author`) so nested `html_url` / `draft` tokens or
     * text inside `body` can never shadow top-level fields. Optionally captures the raw
     * top-level `assets` JSON array when [captureAssets] is true.
     */
    private fun parseReleaseObject(
        jsonObj: String,
        captureAssets: Boolean = true
    ): ParsedReleaseObject {
        val result = mutableMapOf<String, String>()
        var assetsJson: String? = null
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

        fun consumeNestedComposite(): String {
            val start = i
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
                            if (depth <= 0) return jsonObj.substring(start, i)
                        }
                    }
                }
            }
            return jsonObj.substring(start, i)
        }

        skipWhitespace()
        if (i >= len || jsonObj[i] != '{') return ParsedReleaseObject(emptyMap(), null)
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
                '{', '[' -> {
                    val composite = consumeNestedComposite()
                    if (captureAssets && key == "assets" && composite.startsWith("[")) {
                        assetsJson = composite
                    }
                }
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
        return ParsedReleaseObject(result, assetsJson)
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
