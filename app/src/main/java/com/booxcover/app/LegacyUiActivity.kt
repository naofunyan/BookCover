package com.booxcover.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.data.NeoReaderRepository
import com.booxcover.app.hardware.DeviceProfileResolver
import com.booxcover.app.service.BooxOptimizationLauncher
import com.booxcover.app.storage.FileProbeResult
import com.booxcover.app.storage.SafStorageAccessor
import com.booxcover.app.storage.StorageAccessor
import com.booxcover.app.storage.StorageAccessorFactory
import com.booxcover.app.telemetry.BatteryCycleReport
import com.booxcover.app.telemetry.BatterySessionMonitor
import com.booxcover.app.ui.theme.EinkBadge
import com.booxcover.app.ui.theme.EinkBlack
import com.booxcover.app.ui.theme.EinkButton
import com.booxcover.app.ui.theme.EinkCard
import com.booxcover.app.ui.theme.EinkMonospaceBox
import com.booxcover.app.ui.theme.EinkTheme
import com.booxcover.app.ui.theme.EinkWhite
import com.booxcover.app.writer.ScreensaverWriteResult
import com.booxcover.app.writer.ScreensaverWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LegacyUiActivity : ComponentActivity() {

    private lateinit var storageAccessor: StorageAccessor
    private lateinit var neoReaderRepository: NeoReaderRepository

    private val refreshTrigger = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        storageAccessor = StorageAccessorFactory.create(this)
        neoReaderRepository = NeoReaderRepository(this)

        setContent {
            EinkTheme {
                LegacyMainScreen(
                    storageAccessor = storageAccessor,
                    neoReaderRepository = neoReaderRepository,
                    refreshSignal = refreshTrigger.intValue,
                    onRequestGithubPermissions = { requestGithubStoragePermission() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshTrigger.intValue++
    }

    private fun requestGithubStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    "package:$packageName".toUri()
                )
                startActivity(intent)
            } catch (_: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                } catch (e: Exception) {
                    Toast.makeText(this, "Cannot open settings: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

@Composable
fun LegacyMainScreen(
    storageAccessor: StorageAccessor,
    neoReaderRepository: NeoReaderRepository,
    refreshSignal: Int,
    onRequestGithubPermissions: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val screensaverWriter = remember { ScreensaverWriter(context) }

    var profile by remember { mutableStateOf(DeviceProfileResolver.resolve(context)) }
    var hasPermission by remember { mutableStateOf(storageAccessor.hasStoragePermission()) }
    var permissionSummary by remember { mutableStateOf(storageAccessor.getPermissionSummary()) }
    var bookResult by remember { mutableStateOf<BookQueryResult?>(null) }
    var fileProbe by remember { mutableStateOf<FileProbeResult?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }

    // Phase 0 Diagnostics State
    var test1Log by remember { mutableStateOf("Tap 'Run Test 1' to probe Onyx ContentProviders.") }
    var test2Log by remember { mutableStateOf("Status: Ready. Tap Button A to write initial test cover.") }
    var test2Observation by remember { mutableStateOf("Not tested yet") }

    // Card 5: Resource & Battery Cycle Monitor State
    var monitorState by remember { mutableStateOf(BatterySessionMonitor.syncPowerState(context)) }
    var liveSnapshot by remember { mutableStateOf(BatterySessionMonitor.captureLiveResourceSnapshot(context)) }
    var selectedCompletedIndex by remember { mutableIntStateOf(0) }

    val refreshMonitor: () -> Unit = {
        monitorState = BatterySessionMonitor.syncPowerState(context)
        liveSnapshot = BatterySessionMonitor.captureLiveResourceSnapshot(context)
        if (selectedCompletedIndex >= monitorState.completedCycles.size) {
            selectedCompletedIndex = 0
        }
    }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasPermission = storageAccessor.hasStoragePermission()
        permissionSummary = storageAccessor.getPermissionSummary()
    }

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
                (storageAccessor as? SafStorageAccessor)?.saveTreeUri(treeUri)
                hasPermission = storageAccessor.hasStoragePermission()
                permissionSummary = storageAccessor.getPermissionSummary()

                (bookResult as? BookQueryResult.Success)?.book?.let { book ->
                    fileProbe = storageAccessor.probeFileAccess(book.nativeAbsolutePath)
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to persist SAF permission: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val refreshData: () -> Unit = {
        isRefreshing = true
        profile = DeviceProfileResolver.resolve(context)
        hasPermission = storageAccessor.hasStoragePermission()
        permissionSummary = storageAccessor.getPermissionSummary()
        refreshMonitor()

        coroutineScope.launch {
            val result = neoReaderRepository.queryActiveBook()
            bookResult = result
            fileProbe = if (result is BookQueryResult.Success) {
                storageAccessor.probeFileAccess(result.book.nativeAbsolutePath)
            } else {
                null
            }
            isRefreshing = false
        }
    }

    LaunchedEffect(refreshSignal) {
        refreshData()
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EinkWhite)
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // App Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "BooxCover · Legacy & Dev",
                    color = EinkBlack,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Diagnostics & Phase 0 Feasibility Suite",
                    color = EinkBlack,
                    fontSize = 12.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EinkBadge(text = BuildConfig.FLAVOR_DISTRIBUTION.uppercase(Locale.US))
                EinkBadge(text = "v${BuildConfig.VERSION_NAME}")
            }
        }

        // Card 1: Storage Permission Onboarding
        EinkCard(title = "1. Storage Access & Permissions") {
            Text(
                text = permissionSummary,
                color = EinkBlack,
                fontSize = 13.sp,
                modifier = Modifier.padding(bottom = 10.dp)
            )
            if (!hasPermission) {
                val btnText = if (storageAccessor.flavorName == "play") {
                    "Select Book Library Folder (SAF)"
                } else {
                    "Grant All Files Access"
                }
                EinkButton(
                    text = btnText,
                    onClick = {
                        if (storageAccessor.flavorName == "play") {
                            safTreeLauncher.launch(null)
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            onRequestGithubPermissions()
                        } else {
                            legacyPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_EXTERNAL_STORAGE,
                                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                                )
                            )
                        }
                    }
                )
            } else {
                EinkMonospaceBox(
                    text = if (storageAccessor.flavorName == "play") {
                        "SAF folder access is active. Covers inside granted folder trees are accessible."
                    } else {
                        "Direct filesystem access is active. Sideloaded books and MicroSD cards can be read directly."
                    }
                )
            }
        }

        // Card 2: Hardware Profile & Eink Panel
        EinkCard(title = "2. Hardware & Display Profile") {
            val profileText = buildString {
                appendLine("Model       : ${profile.manufacturer} ${profile.model} (${profile.device})")
                appendLine("Android OS  : Android ${profile.androidRelease} (API ${profile.sdkInt})")
                appendLine("Form Factor : ${profile.formFactorLabel}")
                append("E-Ink Panel : ${profile.panelWidth} x ${profile.panelHeight} px (${profile.aspectRatio})")
            }
            EinkMonospaceBox(text = profileText)
        }

        // Card 3: Active NeoReader Book & File Access
        EinkCard(title = "3. Active NeoReader Book") {
            when (val res = bookResult) {
                null -> {
                    Text(text = "Querying NeoReader ContentProvider...", color = EinkBlack, fontSize = 13.sp)
                }
                is BookQueryResult.Success -> {
                    val b = res.book
                    val timeFormatted = if (b.lastAccessMillis > 0) {
                        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(b.lastAccessMillis))
                    } else {
                        "Unknown"
                    }
                    val bookDetails = buildString {
                        appendLine("Title      : ${b.title}")
                        if (b.authors.isNotBlank()) appendLine("Author(s)  : ${b.authors}")
                        appendLine("Format     : ${b.extension.uppercase(Locale.US).ifBlank { "UNKNOWN" }}")
                        appendLine("Progress   : ${b.readingProgress?.let { "${it.currentPage}/${it.totalPages} (${it.percentage}%)" } ?: "Unavailable"}")
                        appendLine("Path       : ${b.nativeAbsolutePath}")
                        appendLine("UUID       : ${b.uuid}")
                        appendLine("Last Read  : $timeFormatted")
                        append("Query Mode : ${b.querySyntaxUsed}")
                    }
                    EinkMonospaceBox(text = bookDetails)

                    Spacer(modifier = Modifier.height(10.dp))

                    val probeText = fileProbe?.let { fp ->
                        buildString {
                            appendLine("Seekable Read : ${if (fp.isReadable && fp.canOpenDescriptor) "PASS" else "FAIL"}")
                            if (fp.fileSizeBytes > 0) appendLine("File Size     : ${fp.fileSizeBytes / 1024} KB")
                            append("Probe Notes   : ${fp.statusMessage}")
                        }
                    } ?: "Probing file access..."

                    Text(
                        text = "Storage File Probe (${storageAccessor.flavorName}):",
                        color = EinkBlack,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    EinkMonospaceBox(text = probeText)
                }
                is BookQueryResult.EmptyLibrary -> {
                    val emptyText = buildString {
                        appendLine("Provider Resolved  : ${res.providerResolved}")
                        appendLine("NeoReader Found    : ${res.neoReaderInstalled}")
                        append("Diagnostic         : ${res.diagnosticNote}")
                    }
                    EinkMonospaceBox(text = emptyText)
                }
                is BookQueryResult.Error -> {
                    EinkMonospaceBox(text = "ERROR [${res.exceptionType}]: ${res.reason}")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            EinkButton(
                text = if (isRefreshing) "Refreshing..." else "Refresh Active Book",
                onClick = { refreshData() },
                enabled = !isRefreshing
            )
        }

        // Card 4: Phase 0 Diagnostics Suite (moved inline into Legacy Dev Screen)
        EinkCard(title = "4. Phase 0 Diagnostics Suite") {
            Text(
                text = "Low-level ContentProvider SQL probe, native Boox standby sleep cache test, and copyable hardware report.",
                color = EinkBlack,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            // Test 1: ContentProvider SQL & Fallback Probe
            Text(
                text = "Test 1 · Onyx ContentProvider SQL Probe",
                color = EinkBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            EinkButton(
                text = "Run Test 1: ContentProvider Probe",
                onClick = {
                    coroutineScope.launch {
                        test1Log = withContext(Dispatchers.IO) {
                            runPhase0ContentProviderProbe(context)
                        }
                    }
                }
            )
            Spacer(modifier = Modifier.height(6.dp))
            EinkMonospaceBox(text = test1Log)

            Spacer(modifier = Modifier.height(12.dp))

            // Test 2: Native Screensaver Sleep Cache Validation
            Text(
                text = "Test 2 · Standby Screensaver Cache Validation",
                color = EinkBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EinkButton(
                    text = "Write Image A (BLACK)",
                    onClick = {
                        coroutineScope.launch {
                            test2Log = writeSolidPhase0TestImage(
                                screensaverWriter = screensaverWriter,
                                width = profile.panelWidth,
                                height = profile.panelHeight,
                                isWhite = false
                            )
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                EinkButton(
                    text = "Write Image B (WHITE)",
                    onClick = {
                        coroutineScope.launch {
                            test2Log = writeSolidPhase0TestImage(
                                screensaverWriter = screensaverWriter,
                                width = profile.panelWidth,
                                height = profile.panelHeight,
                                isWhite = true
                            )
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EinkButton(
                    text = "PASS: Showed B",
                    onClick = {
                        test2Observation = "PASS — Standby screen dynamically showed Image B (White)"
                        test2Log = "Recorded: $test2Observation"
                    },
                    modifier = Modifier.weight(1f)
                )
                EinkButton(
                    text = "FAIL: Stale A",
                    onClick = {
                        test2Observation = "FAIL — Standby screen showed cached/stale Image A (Black)"
                        test2Log = "Recorded: $test2Observation"
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            EinkMonospaceBox(text = test2Log)

            Spacer(modifier = Modifier.height(12.dp))

            // Copy Full Phase 0 Diagnostic Report
            EinkButton(
                text = "Copy Phase 0 Report to Clipboard",
                onClick = {
                    val report = buildString {
                        appendLine("# BooxCover Phase 0 Diagnostic Report")
                        appendLine("Device: ${profile.manufacturer} ${profile.model} (${profile.device})")
                        appendLine("Android: ${profile.androidRelease} (API ${profile.sdkInt})")
                        appendLine("Panel: ${profile.panelWidth} x ${profile.panelHeight} px (${profile.aspectRatio})")
                        appendLine("Flavor: ${BuildConfig.FLAVOR_DISTRIBUTION} v${BuildConfig.VERSION_NAME}")
                        appendLine()
                        appendLine("## Test 1: ContentProvider")
                        appendLine(test1Log)
                        appendLine()
                        appendLine("## Test 2: Standby Cache")
                        appendLine("Observation: $test2Observation")
                        appendLine(test2Log)
                    }
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Phase0Report", report))
                    Toast.makeText(context, "Copied Phase 0 report to clipboard", Toast.LENGTH_SHORT).show()
                }
            )
        }

        // Card 5: Resource & Battery Usage Monitor (Unplugged -> Recharge Cycle)
        EinkCard(title = "5. Resource & Battery Usage Monitor") {
            Text(
                text = "Monitors memory, CPU, storage, and sync activity from unplug until recharge (1 cycle = 1 report).",
                color = EinkBlack,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            // Live Snapshot
            Text(
                text = "Live System & Process Snapshot",
                color = EinkBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            val currentDrawLabel = liveSnapshot.currentDrawMa?.let { "${it} mA" } ?: "N/A"
            val syncProcLabel = if (liveSnapshot.syncServiceAlive) {
                String.format(Locale.US, "RUNNING (%.1f MB PSS)", liveSnapshot.syncProcessPssMb ?: 0.0)
            } else {
                "STOPPED"
            }
            val liveText = buildString {
                appendLine("Power State  : ${if (liveSnapshot.isPlugged) "CHARGING / PLUGGED" else "UNPLUGGED (DISCHARGING)"} (${liveSnapshot.batteryPct}%)")
                appendLine("Current Draw : $currentDrawLabel · PowerSave=${liveSnapshot.isPowerSaveMode} · Exempt=${liveSnapshot.isBatteryWhitelisted}")
                appendLine(
                    String.format(
                        Locale.US,
                        "UI Process   : %.1f MB PSS (Heap %.1f/%.0f MB, Native %.1f MB)",
                        liveSnapshot.uiProcessPssMb,
                        liveSnapshot.jvmHeapUsedMb,
                        liveSnapshot.jvmHeapMaxMb,
                        liveSnapshot.nativeHeapMb
                    )
                )
                appendLine(":sync Process: $syncProcLabel")
                appendLine("UI CPU Clock : ${liveSnapshot.processCpuMs} ms since process start")
                append("App Storage  : Cache ${liveSnapshot.cacheSizeKb} KB · Files ${liveSnapshot.filesSizeKb} KB")
            }
            EinkMonospaceBox(text = liveText)

            Spacer(modifier = Modifier.height(10.dp))

            // Active Unplugged Session
            Text(
                text = "Current Unplugged Session (In Progress)",
                color = EinkBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            val activeCycle = monitorState.activeCycle
            val activeText = if (activeCycle != null) {
                formatCycleReportText(activeCycle, isCompleted = false)
            } else {
                "Device is currently charging/plugged.\nUnplug the charger to automatically start tracking a new cycle report."
            }
            EinkMonospaceBox(text = activeText)

            Spacer(modifier = Modifier.height(10.dp))

            // Completed Unplugged -> Recharge Reports
            val completedList = monitorState.completedCycles
            Text(
                text = "Completed Cycle Reports (${completedList.size} saved)",
                color = EinkBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            if (completedList.isEmpty()) {
                EinkMonospaceBox(
                    text = "No completed Unplugged -> Recharge report yet.\nWhen you plug the charger back in, the active session saves here automatically."
                )
            } else {
                val safeIdx = selectedCompletedIndex.coerceIn(0, completedList.lastIndex)
                val selectedReport = completedList[safeIdx]
                if (completedList.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EinkButton(
                            text = "< Newer",
                            enabled = safeIdx > 0,
                            onClick = { selectedCompletedIndex = (safeIdx - 1).coerceAtLeast(0) },
                            modifier = Modifier.weight(1f)
                        )
                        EinkButton(
                            text = "Report ${safeIdx + 1}/${completedList.size}",
                            enabled = false,
                            onClick = {},
                            modifier = Modifier.weight(1f)
                        )
                        EinkButton(
                            text = "Older >",
                            enabled = safeIdx < completedList.lastIndex,
                            onClick = { selectedCompletedIndex = (safeIdx + 1).coerceAtMost(completedList.lastIndex) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                EinkMonospaceBox(text = formatCycleReportText(selectedReport, isCompleted = true))
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EinkButton(
                    text = "Refresh Monitor",
                    onClick = refreshMonitor,
                    modifier = Modifier.weight(1f)
                )
                EinkButton(
                    text = "App Battery Info",
                    onClick = { BooxOptimizationLauncher.openAppDetails(context) },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EinkButton(
                    text = "Copy Full Report",
                    onClick = {
                        val fullReport = buildString {
                            appendLine("# BooxCover Resource & Battery Report")
                            appendLine("Device: ${profile.manufacturer} ${profile.model}")
                            appendLine()
                            appendLine("## Live Snapshot")
                            appendLine(liveText)
                            appendLine()
                            appendLine("## Current Unplugged Session")
                            appendLine(activeText)
                            if (completedList.isNotEmpty()) {
                                val safeIdx = selectedCompletedIndex.coerceIn(0, completedList.lastIndex)
                                appendLine()
                                appendLine("## Completed Cycle Report #${safeIdx + 1}")
                                appendLine(formatCycleReportText(completedList[safeIdx], isCompleted = true))
                            }
                            appendLine()
                            appendLine("## PC Exact BatteryStats Command")
                            append("adb shell dumpsys batterystats --charged ${context.packageName}")
                        }
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("BatteryCycleReport", fullReport))
                        Toast.makeText(context, "Copied resource & cycle report", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                )
                EinkButton(
                    text = "Reset History",
                    onClick = {
                        BatterySessionMonitor.resetAll(context)
                        selectedCompletedIndex = 0
                        refreshMonitor()
                        Toast.makeText(context, "Monitor history reset", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

private fun formatCycleReportText(report: BatteryCycleReport, isCompleted: Boolean): String {
    val sdf = SimpleDateFormat("MM-dd HH:mm", Locale.US)
    val startStr = sdf.format(Date(report.startTimeMillis))
    val endStr = if (isCompleted && report.endTimeMillis > 0L) {
        sdf.format(Date(report.endTimeMillis))
    } else {
        "Now"
    }
    val duration = BatterySessionMonitor.formatDuration(report.durationMillis())
    val drop = report.batteryDropPct()
    val drainRate = report.avgDrainPctPerHour()
    val avgSyncMs = report.avgSyncElapsedMs()
    val syncsPerHr = report.avgSyncsPerHour()
    val avgPssMb = report.avgPssMb()
    val peakPssMb = report.peakPssMb()

    return buildString {
        appendLine("Period       : $startStr -> $endStr ($duration)")
        appendLine(
            String.format(
                Locale.US,
                "Battery      : %d%% -> %d%% (-%d%% · Avg %.2f%%/hr)",
                report.startBatteryPct,
                report.endBatteryPct,
                drop,
                drainRate
            )
        )
        appendLine(
            String.format(
                Locale.US,
                "Sync Activity: %d run, %d skipped (Avg %.2f/hr)",
                report.syncExecutedCount,
                report.syncSkippedCount,
                syncsPerHr
            )
        )
        appendLine(
            String.format(
                Locale.US,
                "Sync Speed   : Avg %.0f ms · Max %d ms",
                avgSyncMs,
                report.maxSyncElapsedMs
            )
        )
        appendLine(
            String.format(
                Locale.US,
                "Memory (PSS) : Avg %.1f MB · Peak %.1f MB (%d samples)",
                avgPssMb,
                peakPssMb,
                report.pssSampleCount
            )
        )
        append("Tracked CPU  : ${report.cpuTimeMsSum} ms")
    }
}

private fun runPhase0ContentProviderProbe(context: Context): String {
    val log = StringBuilder()
    val pm = context.packageManager
    val neoInstalled = try {
        pm.getPackageInfo(NeoReaderRepository.NEO_READER_PACKAGE, 0)
        true
    } catch (_: Exception) {
        false
    }
    val providerInfo = try {
        pm.resolveContentProvider(NeoReaderRepository.ONYX_AUTHORITY, 0)
    } catch (_: Exception) {
        null
    }
    log.appendLine("NeoReader visible : $neoInstalled")
    log.appendLine("Provider resolved : ${providerInfo != null}")

    val uri = NeoReaderRepository.METADATA_URI_STRING.toUri()
    val selection = "lastAccess IS NOT NULL AND nativeAbsolutePath IS NOT NULL"
    var discoveredColumns = "None"
    var activeBookSummary = "None"

    val syntaxA = try {
        context.contentResolver.query(uri, null, selection, null, "lastAccess DESC")?.use { c ->
            discoveredColumns = c.columnNames.joinToString(", ")
            if (c.moveToFirst()) {
                activeBookSummary = formatProbeCursorRow(c)
                "PASS (${c.count} rows)"
            } else {
                "EMPTY (0 rows)"
            }
        } ?: "FAIL (null cursor)"
    } catch (e: Exception) {
        "FAIL (${e.javaClass.simpleName}: ${e.message})"
    }

    val syntaxB = try {
        context.contentResolver.query(uri, null, selection, null, "lastAccess DESC LIMIT 1")?.use { c ->
            if (c.moveToFirst()) "PASS (${c.count} row)" else "EMPTY (0 rows)"
        } ?: "FAIL (null cursor)"
    } catch (e: Exception) {
        "FAIL (${e.javaClass.simpleName}: ${e.message})"
    }

    val syntaxC = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        try {
            val args = Bundle().apply {
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "lastAccess DESC")
                putInt(ContentResolver.QUERY_ARG_SQL_LIMIT, 1)
            }
            context.contentResolver.query(uri, null, args, null)?.use { c ->
                if (c.moveToFirst()) "PASS (${c.count} row)" else "EMPTY (0 rows)"
            } ?: "FAIL (null cursor)"
        } catch (e: Exception) {
            "FAIL (${e.javaClass.simpleName}: ${e.message})"
        }
    } else {
        "N/A (API < 30)"
    }

    val statsFallback = try {
        context.contentResolver.query(
            NeoReaderRepository.STATS_URI_STRING.toUri(),
            null,
            null,
            null,
            "id DESC LIMIT 1"
        )?.use { c ->
            "PASS (${c.count} rows)"
        } ?: "FAIL (null cursor)"
    } catch (e: Exception) {
        "FAIL (${e.javaClass.simpleName}: ${e.message})"
    }

    log.appendLine("Syntax A (lastAccess DESC)       : $syntaxA")
    log.appendLine("Syntax B (lastAccess DESC LIMIT1): $syntaxB")
    log.appendLine("Syntax C (Bundle SQL_LIMIT)      : $syntaxC")
    log.appendLine("OnyxStatisticsModel              : $statsFallback")
    log.appendLine("Active Row                       : $activeBookSummary")
    log.append("Columns                          : $discoveredColumns")
    return log.toString()
}

private fun formatProbeCursorRow(cursor: Cursor): String {
    fun col(name: String): String? {
        val idx = cursor.getColumnIndex(name)
        return if (idx >= 0 && !cursor.isNull(idx)) cursor.getString(idx) else null
    }
    val title = col("title") ?: col("name") ?: "<untitled>"
    val path = col("nativeAbsolutePath") ?: col("path") ?: "<no path>"
    val progress = col("progress") ?: "<none>"
    return "$title | progress=$progress | $path"
}

private suspend fun writeSolidPhase0TestImage(
    screensaverWriter: ScreensaverWriter,
    width: Int,
    height: Int,
    isWhite: Boolean
): String {
    val bmp: Bitmap = createBitmap(width.coerceAtLeast(100), height.coerceAtLeast(100))
    val canvas = Canvas(bmp)
    canvas.drawColor(if (isWhite) Color.WHITE else Color.BLACK)
    val result = screensaverWriter.write(bmp)
    bmp.recycle()
    return when (result) {
        is ScreensaverWriteResult.Success ->
            "Wrote ${if (isWhite) "Image B (WHITE)" else "Image A (BLACK)"} -> ${result.filePath} (${result.fileSizeBytes / 1024} KB)"
        is ScreensaverWriteResult.Error ->
            "Write FAILED: ${result.reason}"
    }
}
