package com.booxcover.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfRenderer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipFile
import kotlin.math.max
import kotlin.math.min

/**
 * Phase 0 Feasibility Spike & Real-Device Validation Activity.
 *
 * A lightweight, single-screen verification tool designed for Onyx Boox E-Ink hardware
 * (high-contrast monochrome, zero ripple/animation ghosting, zero complex dependencies).
 *
 * Validates the three Go/No-Go gates before Phase 1:
 *  - Test 1: Onyx ContentProvider (`Metadata` & `OnyxStatisticsModel`) access & SQL limit syntax.
 *  - Test 2: Native Boox Screensaver file cache & dynamic standby refresh (`Pictures/Screensaver/cover.png`).
 *  - Test 3: `MANAGE_EXTERNAL_STORAGE` permission & direct seekable file access to sideloaded books.
 */
class Phase0DiagnosticActivity : Activity() {

    companion object {
        private const val ONYX_AUTHORITY = "com.onyx.content.database.ContentProvider"
        private const val METADATA_URI_STRING = "content://$ONYX_AUTHORITY/Metadata"
        private const val STATS_URI_STRING = "content://$ONYX_AUTHORITY/OnyxStatisticsModel"
        private const val NEO_READER_PACKAGE = "com.onyx.kreader"
        private const val REQUEST_LEGACY_STORAGE = 1001
    }

    // UI Status Views
    private lateinit var deviceInfoText: TextView
    private lateinit var test1StatusText: TextView
    private lateinit var test2StatusText: TextView
    private lateinit var test3StatusText: TextView
    private lateinit var reportPreviewText: TextView

    // Recorded Diagnostics for PHASE0_RESULTS.md
    private var portraitWidth: Int = 1072
    private var portraitHeight: Int = 1448
    private var rawWidth: Int = 1072
    private var rawHeight: Int = 1448
    private var aspectRatioString: String = "3:4"

    private var test1Executed: Boolean = false
    private var test1OverallPass: Boolean = false
    private var test1ProviderResolved: Boolean = false
    private var test1NeoReaderInstalled: Boolean = false
    private var test1SyntaxAStandardResult: String = "Not tested"
    private var test1SyntaxBLimit1Result: String = "Not tested"
    private var test1SyntaxCBundleLimitResult: String = "Not tested"
    private var test1StatsFallbackResult: String = "Not tested"
    private var test1ColumnsDiscovered: String = "None"
    private var detectedBookUuid: String? = null
    private var detectedBookTitle: String? = null
    private var detectedBookAuthors: String? = null
    private var detectedBookPath: String? = null
    private var detectedBookLastAccess: String? = null

    private var test2ImageAWritten: Boolean = false
    private var test2ImageBWritten: Boolean = false
    private var test2WriteMethod: String = "Not tested"
    private var test2MediaScannerResult: String = "Not tested"
    private var test2StandbyObservation: String = "Pending user standby power-button check"

    private var test3Executed: Boolean = false
    private var test3PermissionGranted: Boolean = false
    private var test3FileReadPass: Boolean = false
    private var test3FileReadDetails: String = "Not tested"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        resolveHardwareProfile()
        setContentView(buildEinkDiagnosticUi())
        refreshDeviceAndPermissionSummary()
        refreshReportPreview()
    }

    override fun onResume() {
        super.onResume()
        refreshDeviceAndPermissionSummary()
        refreshReportPreview()
    }

    /**
     * Resolves physical E-Ink panel dimensions bypassing software navigation bars and orientation flips.
     */
    @Suppress("DEPRECATION")
    private fun resolveHardwareProfile() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            rawWidth = bounds.width()
            rawHeight = bounds.height()
        } else {
            val metrics = DisplayMetrics()
            windowManager.defaultDisplay.getRealMetrics(metrics)
            rawWidth = metrics.widthPixels
            rawHeight = metrics.heightPixels
        }
        portraitWidth = min(rawWidth, rawHeight)
        portraitHeight = max(rawWidth, rawHeight)
        val divisor = gcd(portraitWidth, portraitHeight).coerceAtLeast(1)
        val rw = portraitWidth / divisor
        val rh = portraitHeight / divisor
        aspectRatioString = "$rw:$rh"
    }

    private fun gcd(a: Int, b: Int): Int {
        var x = a
        var y = b
        while (y != 0) {
            val t = y
            y = x % y
            x = t
        }
        return x
    }

    /**
     * Builds a pure-white, high-contrast, zero-animation E-Ink layout programmatically.
     */
    private fun buildEinkDiagnosticUi(): View {
        val scrollView = ScrollView(this).apply {
            setBackgroundColor(Color.WHITE)
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            val pad = dp(16)
            setPadding(pad, pad, pad, pad)
        }

        // Header
        root.addView(createHeaderTitle("BooxCover — Phase 0 Diagnostic Spike"))
        root.addView(
            createBodyText(
                "Validates Onyx ContentProvider access, native Screensaver dynamic refresh, " +
                    "and storage permissions on physical Boox hardware."
            )
        )

        // Card 0: Device & Hardware Profile
        val deviceCard = createEinkCard("0. Device & Display Profile")
        deviceInfoText = createMonospaceStatusView()
        deviceCard.addView(deviceInfoText)
        root.addView(deviceCard)

        // Card 3 (Placed early so user can grant storage permissions before file tests):
        // Test 3: Storage Permissions & Direct Book File Access
        val test3Card = createEinkCard("Test 3: Storage Permission & Direct Book Access")
        test3Card.addView(
            createBodyText(
                "Verifies MANAGE_EXTERNAL_STORAGE (Android 11+) or legacy storage access (Android 9-10) " +
                    "and tests direct seekable reading of sideloaded book files."
            )
        )
        test3Card.addView(
            createEinkButton("1. Grant All Files Access Permission") {
                requestAllFilesAccess()
            }
        )
        test3Card.addView(
            createEinkButton("2. Run Test 3: Verify Direct Book File Read") {
                runTest3StorageAccess()
            }
        )
        test3StatusText = createMonospaceStatusView("Status: Ready. Tap 'Grant All Files Access' if not yet granted.")
        test3Card.addView(test3StatusText)
        root.addView(test3Card)

        // Card 1: Test 1 - Onyx ContentProvider Access & Query Syntax
        val test1Card = createEinkCard("Test 1: Onyx ContentProvider & SQL Syntax")
        test1Card.addView(
            createBodyText(
                "Queries content://com.onyx.content.database.ContentProvider/Metadata (and fallback " +
                    "OnyxStatisticsModel) to verify package visibility (<queries>) and SQL LIMIT syntax."
            )
        )
        test1Card.addView(
            createEinkButton("Run Test 1: Query Onyx NeoReader Database") {
                runTest1ContentProviderQuery()
            }
        )
        test1StatusText = createMonospaceStatusView(
            "Status: Not run yet. Open a book in NeoReader first, then tap the button above."
        )
        test1Card.addView(test1StatusText)
        root.addView(test1Card)

        // Card 2: Test 2 - Native Screensaver Cache & Dynamic Refresh Test
        val test2Card = createEinkCard("Test 2: Native Screensaver Dynamic Refresh")
        test2Card.addView(
            createBodyText(
                "Step A: Tap Button A to write a pure BLACK test image to Pictures/Screensaver/cover.png.\n" +
                    "Step B: Open the native Boox 'Screensaver' app, choose Pictures/Screensaver/cover.png, " +
                    "and press the physical power button once to verify Image A appears on sleep.\n" +
                    "Step C: Wake the device, tap Button B to overwrite cover.png with a pure WHITE test image, " +
                    "then press the power button again to verify whether standby dynamically shows Image B."
            )
        )
        test2Card.addView(
            createEinkButton("Button A: Write Test Image A (BLACK Canvas)") {
                writeScreensaverTestImage(isImageB = false)
            }
        )
        test2Card.addView(
            createEinkButton("Optional: Open Boox Screensaver / Settings App") {
                openBooxScreensaverSettings()
            }
        )
        test2Card.addView(
            createEinkButton("Button B: Overwrite with Test Image B (WHITE Canvas)") {
                writeScreensaverTestImage(isImageB = true)
            }
        )
        test2Card.addView(
            createBodyText("Record what appeared on the standby screen after Button B + Power Button:")
        )

        val observationRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
                bottomMargin = dp(6)
            }
        }
        val passBtn = createEinkButton("PASS: Showed Image B") {
            test2StandbyObservation = "PASS — Standby screen dynamically displayed overwritten Test Image B (White)"
            updateTest2StatusDisplay("Recorded: $test2StandbyObservation")
            refreshReportPreview()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
        }
        val failBtn = createEinkButton("FAIL: Stale Image A") {
            test2StandbyObservation = "FAIL — Standby screen showed cached/stale Test Image A (Black)"
            updateTest2StatusDisplay("Recorded: $test2StandbyObservation")
            refreshReportPreview()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        observationRow.addView(passBtn)
        observationRow.addView(failBtn)
        test2Card.addView(observationRow)

        test2StatusText = createMonospaceStatusView("Status: Ready. Tap Button A to write initial test cover.")
        test2Card.addView(test2StatusText)
        root.addView(test2Card)

        // Card 4: Export PHASE0_RESULTS.md
        val exportCard = createEinkCard("Phase 0 Report (PHASE0_RESULTS.md)")
        exportCard.addView(
            createBodyText(
                "Generates the structured PHASE0_RESULTS.md report from the live hardware results above."
            )
        )
        exportCard.addView(
            createEinkButton("Copy PHASE0_RESULTS.md to Clipboard") {
                val report = generatePhase0MarkdownReport()
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("PHASE0_RESULTS.md", report))
                Toast.makeText(this, "Copied PHASE0_RESULTS.md to clipboard", Toast.LENGTH_SHORT).show()
            }
        )
        exportCard.addView(
            createEinkButton("Save PHASE0_RESULTS.md to /sdcard/Download/") {
                saveReportToDownloads()
            }
        )
        reportPreviewText = createMonospaceStatusView()
        exportCard.addView(reportPreviewText)
        root.addView(exportCard)

        scrollView.addView(root)
        return scrollView
    }

    private fun refreshDeviceAndPermissionSummary() {
        resolveHardwareProfile()
        test3PermissionGranted = hasAllFilesAccessPermission()
        val summary = buildString {
            appendLine("Manufacturer / Brand : ${Build.MANUFACTURER} / ${Build.BRAND}")
            appendLine("Model / Device       : ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Firmware (DISPLAY)   : ${Build.DISPLAY}")
            appendLine("Incremental Build    : ${Build.VERSION.INCREMENTAL}")
            appendLine("Android Version      : Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Build Flavor         : ${BuildConfig.FLAVOR_DISTRIBUTION}")
            appendLine("Raw Display Bounds   : ${rawWidth} x ${rawHeight} px")
            appendLine("Normalized Portrait  : ${portraitWidth} x ${portraitHeight} px ($aspectRatioString)")
            append("All Files Permission : ${if (test3PermissionGranted) "GRANTED" else "NOT GRANTED"}")
        }
        deviceInfoText.text = summary
    }

    /**
     * Checks whether the app currently holds storage permission for direct path access.
     */
    private fun hasAllFilesAccessPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
                checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Launches the Android 11+ `ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION` screen
     * or requests legacy runtime storage permissions on Android 8–10.
     */
    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    "package:$packageName".toUri()
                )
                startActivity(intent)
            } catch (_: Exception) {
                try {
                    val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    startActivity(fallback)
                } catch (ex: Exception) {
                    Toast.makeText(
                        this,
                        "Unable to open permission settings: ${ex.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        } else {
            requestPermissions(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ),
                REQUEST_LEGACY_STORAGE
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_LEGACY_STORAGE) {
            refreshDeviceAndPermissionSummary()
            runTest3StorageAccess()
        }
    }

    /**
     * Test 1: Executes queries against `content://com.onyx.content.database.ContentProvider/Metadata`
     * and tests SQL limit syntax compatibility + fallback `OnyxStatisticsModel`.
     */
    private fun runTest1ContentProviderQuery() {
        test1Executed = true
        val log = StringBuilder()

        // 1. Check Package & Provider Visibility (<queries> validation on API 30+)
        test1NeoReaderInstalled = try {
            packageManager.getPackageInfo(NEO_READER_PACKAGE, 0)
            true
        } catch (_: Exception) {
            false
        }

        val providerInfo = try {
            packageManager.resolveContentProvider(ONYX_AUTHORITY, 0)
        } catch (_: Exception) {
            null
        }
        test1ProviderResolved = providerInfo != null

        log.appendLine("NeoReader ($NEO_READER_PACKAGE) visible : $test1NeoReaderInstalled")
        log.appendLine("Provider ($ONYX_AUTHORITY) resolved : $test1ProviderResolved")
        if (providerInfo != null) {
            log.appendLine("Provider package / exported : ${providerInfo.packageName} / exported=${providerInfo.exported}")
        }
        log.appendLine("---")

        val metadataUri = METADATA_URI_STRING.toUri()
        val selection = "lastAccess IS NOT NULL AND nativeAbsolutePath IS NOT NULL"

        // 2. Test Syntax A: Standard sortOrder = "lastAccess DESC" (no SQL LIMIT clause)
        var winningCursorData: ExtractedBookRow? = null
        test1SyntaxAStandardResult = try {
            contentResolver.query(metadataUri, null, selection, null, "lastAccess DESC")?.use { cursor ->
                val count = cursor.count
                test1ColumnsDiscovered = cursor.columnNames.joinToString(", ")
                if (cursor.moveToFirst()) {
                    winningCursorData = extractBookRow(cursor)
                    "PASS ($count rows matching filter; read row 0)"
                } else {
                    "EMPTY CURSOR (0 rows matching '$selection')"
                }
            } ?: "FAIL (ContentResolver returned null cursor)"
        } catch (se: SecurityException) {
            "FAIL (SecurityException: ${se.message})"
        } catch (e: Exception) {
            "FAIL (${e.javaClass.simpleName}: ${e.message})"
        }
        log.appendLine("Syntax A ('lastAccess DESC')         : $test1SyntaxAStandardResult")

        // If filtered query was empty, probe unfiltered SELECT * to see if table has rows with null lastAccess
        if (winningCursorData == null && !test1SyntaxAStandardResult.startsWith("FAIL")) {
            try {
                contentResolver.query(metadataUri, null, null, null, "lastAccess DESC")?.use { cursor ->
                    val totalRows = cursor.count
                    if (test1ColumnsDiscovered == "None" && cursor.columnNames.isNotEmpty()) {
                        test1ColumnsDiscovered = cursor.columnNames.joinToString(", ")
                    }
                    log.appendLine("Unfiltered Metadata probe            : $totalRows total rows in table")
                    if (cursor.moveToFirst()) {
                        winningCursorData = extractBookRow(cursor)
                    }
                }
            } catch (e: Exception) {
                log.appendLine("Unfiltered Metadata probe            : ${e.javaClass.simpleName}: ${e.message}")
            }
        }

        // 3. Test Syntax B: Inline SQL LIMIT ("lastAccess DESC LIMIT 1")
        test1SyntaxBLimit1Result = try {
            contentResolver.query(metadataUri, null, selection, null, "lastAccess DESC LIMIT 1")?.use { cursor ->
                val count = cursor.count
                if (cursor.moveToFirst()) {
                    if (winningCursorData == null) winningCursorData = extractBookRow(cursor)
                    "PASS (returned $count row)"
                } else {
                    "EMPTY CURSOR (0 rows)"
                }
            } ?: "FAIL (null cursor)"
        } catch (e: Exception) {
            "FAIL (${e.javaClass.simpleName}: ${e.message})"
        }
        log.appendLine("Syntax B ('lastAccess DESC LIMIT 1') : $test1SyntaxBLimit1Result")

        // 4. Test Syntax C: Android Bundle with QUERY_ARG_SQL_LIMIT
        test1SyntaxCBundleLimitResult = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val queryArgs = Bundle().apply {
                    putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                    putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "lastAccess DESC")
                    putInt(ContentResolver.QUERY_ARG_SQL_LIMIT, 1)
                }
                contentResolver.query(metadataUri, null, queryArgs, null)?.use { cursor ->
                    val count = cursor.count
                    if (cursor.moveToFirst()) {
                        if (winningCursorData == null) winningCursorData = extractBookRow(cursor)
                        "PASS (returned $count row)"
                    } else {
                        "EMPTY CURSOR (0 rows)"
                    }
                } ?: "FAIL (null cursor)"
            } catch (e: Exception) {
                "FAIL (${e.javaClass.simpleName}: ${e.message})"
            }
        } else {
            "N/A (API ${Build.VERSION.SDK_INT} < 30)"
        }
        log.appendLine("Syntax C (Bundle QUERY_ARG_SQL_LIMIT): $test1SyntaxCBundleLimitResult")

        // 5. Test Fallback: OnyxStatisticsModel
        val statsUri = STATS_URI_STRING.toUri()
        test1StatsFallbackResult = try {
            contentResolver.query(statsUri, null, null, null, null)?.use { cursor ->
                "PASS (${cursor.count} rows, cols: ${cursor.columnNames.take(8).joinToString(",")})"
            } ?: "FAIL (null cursor)"
        } catch (e: Exception) {
            "FAIL (${e.javaClass.simpleName}: ${e.message})"
        }
        log.appendLine("Fallback (OnyxStatisticsModel)       : $test1StatsFallbackResult")
        log.appendLine("---")

        // 6. Populate Active Book Results
        val row = winningCursorData
        if (row != null) {
            test1OverallPass = !row.nativeAbsolutePath.isNullOrBlank()
            detectedBookUuid = row.uuid
            detectedBookTitle = row.title
            detectedBookAuthors = row.authors
            detectedBookPath = row.nativeAbsolutePath
            detectedBookLastAccess = row.lastAccessFormatted

            log.appendLine("Overall Test 1 Gate : ${if (test1OverallPass) "PASS" else "PARTIAL (No path)"}")
            log.appendLine("Active Book UUID    : ${row.uuid ?: "<null>"}")
            log.appendLine("Active Book Title   : ${row.title ?: "<null>"}")
            log.appendLine("Active Book Authors : ${row.authors ?: "<null>"}")
            log.appendLine("nativeAbsolutePath  : ${row.nativeAbsolutePath ?: "<null>"}")
            log.appendLine("lastAccess          : ${row.lastAccessFormatted}")
            log.append("Discovered Columns  : $test1ColumnsDiscovered")
        } else {
            test1OverallPass = false
            log.appendLine("Overall Test 1 Gate : FAIL / NO ACTIVE BOOK FOUND")
            log.append("Columns Discovered  : $test1ColumnsDiscovered")
        }

        test1StatusText.text = log.toString()
        refreshReportPreview()

        // Automatically run Test 3 if we now have an active book path!
        if (!detectedBookPath.isNullOrBlank()) {
            runTest3StorageAccess()
        }
    }

    private data class ExtractedBookRow(
        val uuid: String?,
        val title: String?,
        val authors: String?,
        val nativeAbsolutePath: String?,
        val lastAccessRaw: Long?,
        val lastAccessFormatted: String
    )

    private fun extractBookRow(cursor: Cursor): ExtractedBookRow {
        fun getStringSafe(colName: String): String? {
            val idx = cursor.getColumnIndex(colName)
            return if (idx >= 0 && !cursor.isNull(idx)) cursor.getString(idx) else null
        }

        fun getLongSafe(colName: String): Long? {
            val idx = cursor.getColumnIndex(colName)
            return if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
        }

        val uuid = getStringSafe("uuid")
        val title = getStringSafe("title") ?: getStringSafe("name")
        val authors = getStringSafe("authors") ?: getStringSafe("author")
        val path = getStringSafe("nativeAbsolutePath") ?: getStringSafe("path")
        val lastAccess = getLongSafe("lastAccess") ?: getLongSafe("lastUpdated")
        val formattedDate = if (lastAccess != null && lastAccess > 0L) {
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            "${sdf.format(Date(lastAccess))} ($lastAccess)"
        } else {
            "${lastAccess ?: "<null>"}"
        }

        return ExtractedBookRow(
            uuid = uuid,
            title = title,
            authors = authors,
            nativeAbsolutePath = path,
            lastAccessRaw = lastAccess,
            lastAccessFormatted = formattedDate
        )
    }

    /**
     * Test 2: Writes Test Image A (pure black canvas) or Test Image B (pure white canvas)
     * to `Pictures/Screensaver/cover.png` and triggers `MediaScannerConnection.scanFile()`.
     */
    private fun writeScreensaverTestImage(isImageB: Boolean) {
        resolveHardwareProfile()
        val label = if (isImageB) "IMAGE B (WHITE)" else "IMAGE A (BLACK)"
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())

        val bitmap = renderTestScreensaverBitmap(
            width = portraitWidth,
            height = portraitHeight,
            invertWhiteBackground = isImageB,
            timestamp = timestamp
        )

        val log = StringBuilder()
        var writtenFilePath: String? = null
        var writeSucceeded = false

        try {
            if (hasAllFilesAccessPermission()) {
                // Primary path: Atomic write via cover.png.tmp -> Files.move(..., REPLACE_EXISTING)
                val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                val screensaverDir = File(picturesDir, "Screensaver")
                if (!screensaverDir.exists()) {
                    screensaverDir.mkdirs()
                }
                val tmpFile = File(screensaverDir, "cover.png.tmp")
                val targetFile = File(screensaverDir, "cover.png")

                FileOutputStream(tmpFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                    fos.fd.sync()
                }
                Files.move(
                    tmpFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
                writtenFilePath = targetFile.absolutePath
                test2WriteMethod = "Atomic Files.move (cover.png.tmp -> cover.png)"
                writeSucceeded = true
                log.appendLine("Wrote $label via atomic Files.move")
                log.appendLine("Target File : ${targetFile.absolutePath}")
                log.appendLine("File Size   : ${targetFile.length()} bytes")
                log.appendLine("Timestamp   : $timestamp")
            } else {
                // Fallback path: MediaStore in-place "wt" overwrite
                val uri = getOrCreateMediaStoreScreensaverUri()
                if (uri != null) {
                    contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                        out.flush()
                    }
                    val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                    writtenFilePath = File(File(picturesDir, "Screensaver"), "cover.png").absolutePath
                    test2WriteMethod = "MediaStore openOutputStream(uri, \"wt\") ($uri)"
                    writeSucceeded = true
                    log.appendLine("Wrote $label via MediaStore 'wt' stream")
                    log.appendLine("MediaStore URI : $uri")
                    log.appendLine("Timestamp      : $timestamp")
                } else {
                    log.appendLine("FAIL: Could not create MediaStore entry for Pictures/Screensaver/cover.png")
                }
            }
        } catch (e: Exception) {
            log.appendLine("FAIL writing $label: ${e.javaClass.simpleName}: ${e.message}")
        } finally {
            bitmap.recycle()
        }

        if (writeSucceeded) {
            if (isImageB) {
                test2ImageBWritten = true
            } else {
                test2ImageAWritten = true
            }

            val scanTarget = writtenFilePath
                ?: File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "Screensaver/cover.png"
                ).absolutePath

            MediaScannerConnection.scanFile(
                this,
                arrayOf(scanTarget),
                arrayOf("image/png")
            ) { scannedPath, scannedUri ->
                runOnUiThread {
                    test2MediaScannerResult = "Scanned: path=$scannedPath -> uri=$scannedUri"
                    log.appendLine("MediaScanner : $test2MediaScannerResult")
                    if (!isImageB) {
                        log.append(
                            "\nNEXT STEP: Open the native Boox 'Screensaver' app, select " +
                                "Pictures/Screensaver/cover.png, press the Power button once to confirm " +
                                "BLACK Image A appears, then wake & tap Button B."
                        )
                    } else {
                        log.append(
                            "\nNEXT STEP: Press the physical Boox Power button NOW to enter standby. " +
                                "Verify if the sleep screen shows WHITE Image B, then tap PASS or FAIL above."
                        )
                    }
                    test2StatusText.text = log.toString()
                    refreshReportPreview()
                }
            }
        }

        test2StatusText.text = log.toString()
        refreshReportPreview()
    }

    private fun getOrCreateMediaStoreScreensaverUri(): Uri? {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val relativePath = "${Environment.DIRECTORY_PICTURES}/Screensaver/"
        val displayName = "cover.png"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projection = arrayOf(MediaStore.Images.Media._ID)
            val selection = "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ? AND ${MediaStore.Images.Media.DISPLAY_NAME} = ?"
            val selectionArgs = arrayOf("%Pictures/Screensaver%", displayName)
            contentResolver.query(collection, projection, selection, selectionArgs, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(0)
                    return ContentUris.withAppendedId(collection, id)
                }
            }

            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
            }
            return contentResolver.insert(collection, values)
        }
        return null
    }

    /**
     * Renders a full-resolution portrait diagnostic test bitmap:
     * - Image A (`invertWhiteBackground = false`): Pure black background (`#000000`) with white text/border.
     * - Image B (`invertWhiteBackground = true`): Pure white background (`#FFFFFF`) with black text/border.
     */
    private fun renderTestScreensaverBitmap(
        width: Int,
        height: Int,
        invertWhiteBackground: Boolean,
        timestamp: String
    ): Bitmap {
        val bgColor = if (invertWhiteBackground) Color.WHITE else Color.BLACK
        val fgColor = if (invertWhiteBackground) Color.BLACK else Color.WHITE

        val bmp = createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(bgColor)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgColor
            style = Paint.Style.STROKE
            strokeWidth = (width * 0.025f).coerceAtLeast(8f)
        }
        val inset = borderPaint.strokeWidth * 1.5f
        canvas.drawRect(inset, inset, width - inset, height - inset, borderPaint)

        // Draw inner diagonal cross-bars for unmistakable visual differentiation on E-Ink standby
        if (invertWhiteBackground) {
            val innerInset = inset * 2.2f
            canvas.drawRect(
                innerInset,
                innerInset,
                width - innerInset,
                height - innerInset,
                borderPaint
            )
        }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgColor
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        val centerX = width / 2f
        var currentY = height * 0.28f

        textPaint.textSize = width * 0.055f
        canvas.drawText("BOOXCOVER PHASE 0", centerX, currentY, textPaint)

        currentY += height * 0.12f
        textPaint.textSize = width * 0.085f
        val mainTitle = if (invertWhiteBackground) "TEST IMAGE B" else "TEST IMAGE A"
        canvas.drawText(mainTitle, centerX, currentY, textPaint)

        currentY += height * 0.09f
        textPaint.textSize = width * 0.055f
        val subTitle = if (invertWhiteBackground) "(PURE WHITE CANVAS)" else "(PURE BLACK CANVAS)"
        canvas.drawText(subTitle, centerX, currentY, textPaint)

        currentY += height * 0.12f
        textPaint.textSize = width * 0.042f
        val statusLine = if (invertWhiteBackground) {
            "DYNAMIC STANDBY REFRESH: PASS"
        } else {
            "INITIAL BASELINE SCREENSAVER"
        }
        canvas.drawText(statusLine, centerX, currentY, textPaint)

        currentY += height * 0.10f
        textPaint.textSize = width * 0.035f
        canvas.drawText("Timestamp: $timestamp", centerX, currentY, textPaint)

        currentY += height * 0.06f
        canvas.drawText("Panel: ${width}x${height} ($aspectRatioString)", centerX, currentY, textPaint)

        return bmp
    }

    @SuppressLint("SetTextI18n")
    private fun updateTest2StatusDisplay(extraLine: String) {
        val existing = test2StatusText.text?.toString().orEmpty()
        test2StatusText.text = "$existing\n$extraLine"
    }

    /**
     * Attempts to launch the native Onyx Boox Screensaver settings activity, or falls back
     * to the Android Settings screen with clear instructions.
     */
    private fun openBooxScreensaverSettings() {
        val candidateIntents = listOf(
            Intent().setClassName("com.onyx", "com.onyx.android.sdk.ui.activity.ScreensaverActivity"),
            Intent().setClassName("com.onyx.EasyLauncher", "com.onyx.EasyLauncher.activity.ScreensaverActivity"),
            Intent("android.settings.DREAM_SETTINGS"),
            Intent(Settings.ACTION_DISPLAY_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidateIntents) {
            try {
                if (intent.resolveActivity(packageManager) != null) {
                    startActivity(intent)
                    return
                }
            } catch (_: Exception) {
            }
        }
        Toast.makeText(
            this,
            "Open the 'Screensaver' app from the Boox Apps screen and select Pictures/Screensaver/cover.png",
            Toast.LENGTH_LONG
        ).show()
    }

    /**
     * Test 3: Verifies storage permissions and tests direct seekable file access
     * (`File`, `ParcelFileDescriptor`, `ZipFile` / `PdfRenderer`) on a real sideloaded book.
     */
    private fun runTest3StorageAccess() {
        test3Executed = true
        test3PermissionGranted = hasAllFilesAccessPermission()
        val log = StringBuilder()

        log.appendLine(
            "MANAGE_EXTERNAL_STORAGE / Storage Perm : ${if (test3PermissionGranted) "GRANTED" else "NOT GRANTED"}"
        )

        // Find target book file: prefer active book from Test 1, otherwise scan /sdcard/Books & /sdcard/Download
        val candidateFile: File? = if (!detectedBookPath.isNullOrBlank()) {
            File(detectedBookPath!!)
        } else {
            findSampleBookOnStorage()
        }

        if (candidateFile == null) {
            test3FileReadPass = false
            test3FileReadDetails = "No book path available yet (run Test 1 after opening a book in NeoReader, or place an .epub/.pdf/.cbz in /sdcard/Books)"
            log.append(test3FileReadDetails)
            test3StatusText.text = log.toString()
            refreshReportPreview()
            return
        }

        log.appendLine("Target File Path : ${candidateFile.absolutePath}")
        val exists = candidateFile.exists()
        val canRead = candidateFile.canRead()
        val length = if (exists) candidateFile.length() else -1L
        log.appendLine("File.exists()    : $exists")
        log.appendLine("File.canRead()   : $canRead")
        log.appendLine("File.length()    : $length bytes")

        if (!exists || !canRead) {
            test3FileReadPass = false
            test3FileReadDetails = "FAIL — File exists=$exists, canRead=$canRead for ${candidateFile.absolutePath}"
            log.append(test3FileReadDetails)
            test3StatusText.text = log.toString()
            refreshReportPreview()
            return
        }

        // Verify seekable ParcelFileDescriptor and archive/PDF inspection
        try {
            ParcelFileDescriptor.open(candidateFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                val ext = candidateFile.extension.lowercase(Locale.US)
                val formatProbe = when (ext) {
                    "epub", "cbz" -> {
                        ZipFile(candidateFile).use { zip ->
                            val entryCount = zip.size()
                            val hasContainer = zip.getEntry("META-INF/container.xml") != null
                            "ZipFile OK ($entryCount entries, container.xml=$hasContainer)"
                        }
                    }
                    "pdf" -> {
                        PdfRenderer(pfd).use { renderer ->
                            "PdfRenderer OK (${renderer.pageCount} pages)"
                        }
                    }
                    else -> {
                        "ParcelFileDescriptor OK (fd=${pfd.fd}, ext=.$ext)"
                    }
                }
                test3FileReadPass = true
                test3FileReadDetails = "PASS — Read ${candidateFile.name} ($length bytes): $formatProbe"
                log.append("Format Probe     : $formatProbe")
            }
        } catch (e: Exception) {
            test3FileReadPass = false
            test3FileReadDetails = "FAIL — ${e.javaClass.simpleName}: ${e.message}"
            log.append("Format Probe     : $test3FileReadDetails")
        }

        test3StatusText.text = log.toString()
        refreshReportPreview()
    }

    private fun findSampleBookOnStorage(): File? {
        val root = Environment.getExternalStorageDirectory()
        val searchDirs = listOf(
            File(root, "Books"),
            File(root, "Download"),
            File(root, "Documents"),
            root
        )
        val supportedExts = setOf("epub", "pdf", "cbz")
        for (dir in searchDirs) {
            val files = dir.listFiles() ?: continue
            for (f in files) {
                if (f.isFile && f.extension.lowercase(Locale.US) in supportedExts) {
                    return f
                }
            }
        }
        return null
    }

    /**
     * Generates the complete markdown report for `PHASE0_RESULTS.md`.
     */
    private fun generatePhase0MarkdownReport(): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())
        val gate1 = if (test1OverallPass) "PASS" else if (test1Executed) "FAIL / NEEDS REVIEW" else "PENDING"
        val gate2 = when {
            test2StandbyObservation.startsWith("PASS") -> "PASS"
            test2StandbyObservation.startsWith("FAIL") -> "FAIL"
            test2ImageAWritten || test2ImageBWritten -> "IN PROGRESS (Pending visual standby check)"
            else -> "PENDING"
        }
        val gate3 = if (test3PermissionGranted && test3FileReadPass) {
            "PASS"
        } else if (test3Executed) {
            "FAIL / NEEDS REVIEW"
        } else {
            "PENDING"
        }

        return buildString {
            appendLine("# Phase 0 Feasibility Spike & Real-Device Validation Results")
            appendLine()
            appendLine("* **Recorded Timestamp:** `$timestamp`")
            appendLine("* **Build Flavor / Version:** `${BuildConfig.FLAVOR_DISTRIBUTION}` (`${BuildConfig.VERSION_NAME}`)")
            appendLine()
            appendLine("## 1. Target Hardware & Firmware Environment")
            appendLine()
            appendLine("| Property | Value |")
            appendLine("|---|---|")
            appendLine("| **Manufacturer / Brand** | `${Build.MANUFACTURER}` / `${Build.BRAND}` |")
            appendLine("| **Device Model (`Build.MODEL`)** | `${Build.MODEL}` (`${Build.DEVICE}`) |")
            appendLine("| **Boox Firmware (`Build.DISPLAY`)** | `${Build.DISPLAY}` |")
            appendLine("| **Incremental Version** | `${Build.VERSION.INCREMENTAL}` |")
            appendLine("| **Android OS / API Level** | Android `${Build.VERSION.RELEASE}` (API `${Build.VERSION.SDK_INT}`) |")
            appendLine("| **Raw Display Bounds** | `${rawWidth} x ${rawHeight}` px |")
            appendLine("| **Normalized Portrait Resolution** | `${portraitWidth} x ${portraitHeight}` px (`$aspectRatioString`) |")
            appendLine()
            appendLine("## 2. Go / No-Go Gate Summary")
            appendLine()
            appendLine("| Gate | Test Area | Status | Notes |")
            appendLine("|---|---|---|---|")
            appendLine("| **Test 1** | Onyx `Metadata` ContentProvider Access | **$gate1** | Syntax A: `$test1SyntaxAStandardResult` |")
            appendLine("| **Test 2** | Native Boox Screensaver Dynamic Refresh | **$gate2** | `$test2StandbyObservation` |")
            appendLine("| **Test 3** | Storage Permission & Direct Book Read | **$gate3** | `$test3FileReadDetails` |")
            appendLine()
            appendLine("## 3. Detailed Test Breakdown")
            appendLine()
            appendLine("### Test 1: Onyx ContentProvider & SQL Limit Syntax")
            appendLine("* **NeoReader Package (`$NEO_READER_PACKAGE`) Visible:** `$test1NeoReaderInstalled`")
            appendLine("* **ContentProvider (`$ONYX_AUTHORITY`) Resolved:** `$test1ProviderResolved`")
            appendLine("* **Syntax A (`sortOrder = \"lastAccess DESC\"`):** `$test1SyntaxAStandardResult`")
            appendLine("* **Syntax B (`sortOrder = \"lastAccess DESC LIMIT 1\"`):** `$test1SyntaxBLimit1Result`")
            appendLine("* **Syntax C (`Bundle` with `QUERY_ARG_SQL_LIMIT`):** `$test1SyntaxCBundleLimitResult`")
            appendLine("* **Fallback (`OnyxStatisticsModel`):** `$test1StatsFallbackResult`")
            appendLine("* **Discovered `Metadata` Columns:** `$test1ColumnsDiscovered`")
            appendLine("* **Sample Active Book Record:**")
            appendLine("  * `uuid`: `${detectedBookUuid ?: "<none>"}`")
            appendLine("  * `title`: `${detectedBookTitle ?: "<none>"}`")
            appendLine("  * `authors`: `${detectedBookAuthors ?: "<none>"}`")
            appendLine("  * `nativeAbsolutePath`: `${detectedBookPath ?: "<none>"}`")
            appendLine("  * `lastAccess`: `${detectedBookLastAccess ?: "<none>"}`")
            appendLine()
            appendLine("### Test 2: Native Screensaver Cache & Dynamic Refresh")
            appendLine("* **Target File:** `/sdcard/Pictures/Screensaver/cover.png`")
            appendLine("* **Write Mechanism:** `$test2WriteMethod`")
            appendLine("* **Test Image A (Black Canvas) Written:** `$test2ImageAWritten`")
            appendLine("* **Test Image B (White Canvas) Written:** `$test2ImageBWritten`")
            appendLine("* **`MediaScannerConnection.scanFile()` Callback:** `$test2MediaScannerResult`")
            appendLine("* **Standby Power-Button Observation:** `$test2StandbyObservation`")
            appendLine()
            appendLine("### Test 3: File Access & Storage Permissions")
            appendLine("* **`MANAGE_EXTERNAL_STORAGE` / Storage Permission Granted:** `$test3PermissionGranted`")
            appendLine("* **Direct Book File Verification:** `$test3FileReadDetails`")
        }
    }

    private fun refreshReportPreview() {
        reportPreviewText.text = generatePhase0MarkdownReport()
    }

    private fun saveReportToDownloads() {
        val report = generatePhase0MarkdownReport()
        try {
            val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadDir.exists()) {
                downloadDir.mkdirs()
            }
            val outFile = File(downloadDir, "PHASE0_RESULTS.md")
            outFile.writeText(report, Charsets.UTF_8)
            Toast.makeText(
                this,
                "Saved to ${outFile.absolutePath}",
                Toast.LENGTH_LONG
            ).show()
        } catch (_: Exception) {
            // Fallback to app-specific external files directory if Download is restricted
            try {
                val fallbackFile = File(getExternalFilesDir(null), "PHASE0_RESULTS.md")
                fallbackFile.writeText(report, Charsets.UTF_8)
                Toast.makeText(
                    this,
                    "Saved to ${fallbackFile.absolutePath}",
                    Toast.LENGTH_LONG
                ).show()
            } catch (ex: Exception) {
                Toast.makeText(
                    this,
                    "Failed to save report: ${ex.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // --- E-Ink UI Helper Factories (High-Contrast Monochrome, Zero Animation) ---

    @Suppress("SameParameterValue")
    private fun createHeaderTitle(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(0, 0, 0, dp(6))
        }
    }

    private fun createBodyText(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setLineSpacing(0f, 1.15f)
            setPadding(0, 0, 0, dp(8))
        }
    }

    private fun createEinkCard(title: String): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(12)
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                setStroke(dp(2), Color.BLACK)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(8)
            }
        }

        val cardTitle = TextView(this).apply {
            text = title
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(0, 0, 0, dp(6))
        }
        card.addView(cardTitle)
        return card
    }

    private fun createEinkButton(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            stateListAnimator = null // Suppress elevation shadows on E-Ink
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                setStroke(dp(2), Color.BLACK)
                cornerRadius = dp(4).toFloat()
            }
            val vPad = dp(10)
            val hPad = dp(12)
            setPadding(hPad, vPad, hPad, vPad)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
                bottomMargin = dp(6)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun createMonospaceStatusView(initialText: String = ""): TextView {
        return TextView(this).apply {
            text = initialText
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            val pad = dp(8)
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                setStroke(dp(1), Color.BLACK)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(4)
            }
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
