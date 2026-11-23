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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
import com.booxcover.app.localization.AppLocalization
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.service.BooxOptimizationLauncher
import com.booxcover.app.storage.FileProbeResult
import com.booxcover.app.storage.SafStorageAccessor
import com.booxcover.app.storage.StorageAccessor
import com.booxcover.app.storage.StorageAccessorFactory
import com.booxcover.app.telemetry.BatteryCycleReport
import com.booxcover.app.telemetry.BatteryMonitorState
import com.booxcover.app.telemetry.BatterySessionMonitor
import com.booxcover.app.telemetry.LiveResourceSnapshot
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
                    onRequestGithubPermissions = { BooxOptimizationLauncher.openAllFilesAccessSettings(this) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshTrigger.intValue++
    }
}

@Composable
fun LegacyMainScreen(
    storageAccessor: StorageAccessor,
    neoReaderRepository: NeoReaderRepository,
    refreshSignal: Int,
    onRequestGithubPermissions: () -> Unit
) {
    val baseContext = LocalContext.current
    val context = remember(baseContext) { AppLocalization.localizedContext(baseContext) }
    val coroutineScope = rememberCoroutineScope()
    val screensaverWriter = remember { ScreensaverWriter(baseContext) }

    var profile by remember { mutableStateOf(DeviceProfileResolver.resolve(baseContext)) }
    var hasPermission by remember { mutableStateOf(storageAccessor.hasStoragePermission()) }
    var permissionSummary by remember { mutableStateOf(storageAccessor.getPermissionSummary()) }
    var bookResult by remember { mutableStateOf<BookQueryResult?>(null) }
    var fileProbe by remember { mutableStateOf<FileProbeResult?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }

    // Phase 0 Diagnostics State
    val initialTest1 = context.getString(R.string.legacy_test1_initial)
    val initialTest2 = context.getString(R.string.legacy_test2_initial)
    val initialObservation = context.getString(R.string.legacy_test2_not_tested)
    var test1Log by remember { mutableStateOf(initialTest1) }
    var test2Log by remember { mutableStateOf(initialTest2) }
    var test2Observation by remember { mutableStateOf(initialObservation) }

    // Card 5: Resource & Battery Cycle Monitor State (opt-in, OFF by default for zero release overhead)
    val syncPrefs = remember(baseContext) { SyncPreferences(baseContext) }
    var batteryMonitorEnabled by remember { mutableStateOf(syncPrefs.isBatteryMonitorEnabled) }
    var monitorState by remember { mutableStateOf(BatteryMonitorState()) }
    var liveSnapshot by remember { mutableStateOf<LiveResourceSnapshot?>(null) }
    var selectedCompletedIndex by remember { mutableIntStateOf(0) }

    val refreshMonitor: () -> Unit = {
        if (!batteryMonitorEnabled) {
            monitorState = BatteryMonitorState()
            liveSnapshot = null
            selectedCompletedIndex = 0
        } else {
            coroutineScope.launch {
                val (newMonitor, newSnapshot) = withContext(Dispatchers.IO) {
                    BatterySessionMonitor.syncPowerState(context) to
                        BatterySessionMonitor.captureLiveResourceSnapshot(context)
                }
                monitorState = newMonitor
                liveSnapshot = newSnapshot
                if (selectedCompletedIndex >= newMonitor.completedCycles.size) {
                    selectedCompletedIndex = 0
                }
            }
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
                (storageAccessor as? SafStorageAccessor)?.addTreeUri(treeUri)
                hasPermission = storageAccessor.hasStoragePermission()
                permissionSummary = storageAccessor.getPermissionSummary()

                (bookResult as? BookQueryResult.Success)?.book?.let { book ->
                    coroutineScope.launch {
                        fileProbe = withContext(Dispatchers.IO) {
                            storageAccessor.probeFileAccess(book.nativeAbsolutePath)
                        }
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    context.getString(R.string.legacy_toast_saf_failed, e.message.orEmpty()),
                    Toast.LENGTH_SHORT
                ).show()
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
                withContext(Dispatchers.IO) {
                    storageAccessor.probeFileAccess(result.book.nativeAbsolutePath)
                }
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
            .statusBarsPadding()
            .navigationBarsPadding()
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
                    text = context.getString(R.string.legacy_header_title),
                    color = EinkBlack,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = context.getString(R.string.legacy_header_subtitle),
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
        EinkCard(title = context.getString(R.string.legacy_card1_title)) {
            Text(
                text = permissionSummary,
                color = EinkBlack,
                fontSize = 13.sp,
                modifier = Modifier.padding(bottom = 10.dp)
            )
            if (!hasPermission) {
                val btnText = if (storageAccessor.flavorName == "play") {
                    context.getString(R.string.legacy_btn_select_saf)
                } else {
                    context.getString(R.string.legacy_btn_grant_all_files)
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
                        context.getString(R.string.legacy_saf_active_note)
                    } else {
                        context.getString(R.string.legacy_direct_active_note)
                    }
                )
            }
        }

        // Card 2: Hardware Profile & Eink Panel
        EinkCard(title = context.getString(R.string.legacy_card2_title)) {
            val profileText = buildString {
                appendLine("Model       : ${profile.manufacturer} ${profile.model} (${profile.device})")
                appendLine("Android OS  : Android ${profile.androidRelease} (API ${profile.sdkInt})")
                appendLine("Form Factor : ${profile.formFactorLabel}")
                append("E-Ink Panel : ${profile.panelWidth} x ${profile.panelHeight} px (${profile.aspectRatio})")
            }
            EinkMonospaceBox(text = profileText)
        }

        // Card 3: Active NeoReader Book & File Access
        EinkCard(title = context.getString(R.string.legacy_card3_title)) {
            when (val res = bookResult) {
                null -> {
                    Text(
                        text = context.getString(R.string.legacy_querying_neoreader),
                        color = EinkBlack,
                        fontSize = 13.sp
                    )
                }
                is BookQueryResult.Success -> {
                    val b = res.book
                    val timeFormatted = if (b.lastAccessMillis > 0) {
                        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(b.lastAccessMillis))
                    } else {
                        context.getString(R.string.legacy_unknown)
                    }
                    val bookDetails = buildString {
                        appendLine("Title      : ${b.title}")
                        if (b.authors.isNotBlank()) appendLine("Author(s)  : ${b.authors}")
                        appendLine("Format     : ${b.extension.uppercase(Locale.US).ifBlank { "UNKNOWN" }}")
                        appendLine("Progress   : ${b.readingProgress?.let { "${it.currentPage}/${it.totalPages} (${it.percentage}%)" } ?: context.getString(R.string.legacy_unavailable)}")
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
                    } ?: context.getString(R.string.legacy_probing_file)

                    Text(
                        text = context.getString(R.string.legacy_probe_title, storageAccessor.flavorName),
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
                text = context.getString(
                    if (isRefreshing) R.string.legacy_btn_refreshing else R.string.legacy_btn_refresh_book
                ),
                onClick = { refreshData() },
                enabled = !isRefreshing
            )
        }

        // Card 4: Phase 0 Diagnostics Suite (moved inline into Legacy Dev Screen)
        EinkCard(title = context.getString(R.string.legacy_card4_title)) {
            Text(
                text = context.getString(R.string.legacy_card4_desc),
                color = EinkBlack,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            // Test 1: ContentProvider SQL & Fallback Probe
            Text(
                text = context.getString(R.string.legacy_test1_title),
                color = EinkBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            EinkButton(
                text = context.getString(R.string.legacy_test1_btn),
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
                text = context.getString(R.string.legacy_test2_title),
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
                    text = context.getString(R.string.legacy_test2_btn_a),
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
                    text = context.getString(R.string.legacy_test2_btn_b),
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
                    text = context.getString(R.string.legacy_test2_btn_pass),
                    onClick = {
                        test2Observation = context.getString(R.string.legacy_test2_obs_pass)
                        test2Log = context.getString(R.string.legacy_test2_recorded, test2Observation)
                    },
                    modifier = Modifier.weight(1f)
                )
                EinkButton(
                    text = context.getString(R.string.legacy_test2_btn_fail),
                    onClick = {
                        test2Observation = context.getString(R.string.legacy_test2_obs_fail)
                        test2Log = context.getString(R.string.legacy_test2_recorded, test2Observation)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            EinkMonospaceBox(text = test2Log)

            Spacer(modifier = Modifier.height(12.dp))

            // Copy Full Phase 0 Diagnostic Report
            EinkButton(
                text = context.getString(R.string.legacy_btn_copy_phase0),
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
                    Toast.makeText(
                        context,
                        context.getString(R.string.legacy_toast_copied_phase0),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
        }

        // Card 5: Resource & Battery Usage Monitor (Unplugged -> Recharge Cycle)
        EinkCard(title = context.getString(R.string.legacy_card5_title)) {
            Text(
                text = context.getString(R.string.legacy_card5_desc),
                color = EinkBlack,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EinkButton(
                    text = if (batteryMonitorEnabled) {
                        "MONITORING: ON (TAP TO TURN OFF)"
                    } else {
                        "MONITORING: OFF (TAP TO TURN ON)"
                    },
                    onClick = {
                        val next = !batteryMonitorEnabled
                        syncPrefs.isBatteryMonitorEnabled = next
                        batteryMonitorEnabled = next
                        if (next) {
                            coroutineScope.launch {
                                val (newMonitor, newSnapshot) = withContext(Dispatchers.IO) {
                                    BatterySessionMonitor.syncPowerState(context) to
                                        BatterySessionMonitor.captureLiveResourceSnapshot(context)
                                }
                                monitorState = newMonitor
                                liveSnapshot = newSnapshot
                                if (selectedCompletedIndex >= newMonitor.completedCycles.size) {
                                    selectedCompletedIndex = 0
                                }
                            }
                        } else {
                            monitorState = BatteryMonitorState()
                            liveSnapshot = null
                            selectedCompletedIndex = 0
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Live Snapshot
            Text(
                text = context.getString(R.string.legacy_live_snapshot_title),
                color = EinkBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            val snap = liveSnapshot
            val liveText = if (!batteryMonitorEnabled) {
                "Battery & Resource Monitor is OFF (zero background PSS/CPU/disk overhead). Tap MONITORING above to enable."
            } else if (snap == null) {
                "Loading live telemetry..."
            } else {
                val currentDrawLabel = snap.currentDrawMa?.let { "${it} mA" } ?: "N/A"
                val syncProcLabel = if (snap.syncServiceAlive) {
                    String.format(Locale.US, "RUNNING (%.1f MB PSS)", snap.syncProcessPssMb ?: 0.0)
                } else {
                    "STOPPED"
                }
                buildString {
                    appendLine("Power State  : ${if (snap.isPlugged) "CHARGING / PLUGGED" else "UNPLUGGED (DISCHARGING)"} (${snap.batteryPct}%)")
                    appendLine("Current Draw : $currentDrawLabel · PowerSave=${snap.isPowerSaveMode} · Exempt=${snap.isBatteryWhitelisted}")
                    appendLine("Thermal State: ${snap.thermalStatusLabel}")
                    appendLine(
                        String.format(
                            Locale.US,
                            "UI Process   : %.1f MB PSS (Heap %.1f/%.0f MB, Native %.1f MB)",
                            snap.uiProcessPssMb,
                            snap.jvmHeapUsedMb,
                            snap.jvmHeapMaxMb,
                            snap.nativeHeapMb
                        )
                    )
                    appendLine(":sync Process: $syncProcLabel")
                    appendLine("UI CPU Clock : ${snap.processCpuMs} ms since process start")
                    append("App Storage  : Cache ${snap.cacheSizeKb} KB · Files ${snap.filesSizeKb} KB")
                }
            }
            EinkMonospaceBox(text = liveText)

            Spacer(modifier = Modifier.height(10.dp))

            // Active Unplugged Session
            Text(
                text = context.getString(R.string.legacy_current_session_title),
                color = EinkBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            val activeCycle = monitorState.activeCycle
            val activeText = if (activeCycle != null) {
                formatCycleReportText(activeCycle, isCompleted = false)
            } else {
                context.getString(R.string.legacy_current_session_plugged)
            }
            EinkMonospaceBox(text = activeText)

            Spacer(modifier = Modifier.height(10.dp))

            // Completed Unplugged -> Recharge Reports
            val completedList = monitorState.completedCycles
            Text(
                text = context.getString(R.string.legacy_completed_reports_title, completedList.size),
                color = EinkBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            if (completedList.isEmpty()) {
                EinkMonospaceBox(
                    text = context.getString(R.string.legacy_completed_reports_empty)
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
                            text = context.getString(R.string.legacy_btn_newer),
                            enabled = safeIdx > 0,
                            onClick = { selectedCompletedIndex = (safeIdx - 1).coerceAtLeast(0) },
                            modifier = Modifier.weight(1f)
                        )
                        EinkButton(
                            text = context.getString(R.string.legacy_btn_report_index, safeIdx + 1, completedList.size),
                            enabled = false,
                            onClick = {},
                            modifier = Modifier.weight(1f)
                        )
                        EinkButton(
                            text = context.getString(R.string.legacy_btn_older),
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
                    text = context.getString(R.string.legacy_btn_refresh_monitor),
                    enabled = batteryMonitorEnabled,
                    onClick = refreshMonitor,
                    modifier = Modifier.weight(1f)
                )
                EinkButton(
                    text = context.getString(R.string.legacy_btn_app_battery_info),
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
                    text = context.getString(R.string.legacy_btn_copy_full_report),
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
                        Toast.makeText(
                            context,
                            context.getString(R.string.legacy_toast_copied_battery_report),
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    modifier = Modifier.weight(1f)
                )
                EinkButton(
                    text = context.getString(R.string.legacy_btn_reset_history),
                    onClick = {
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) {
                                BatterySessionMonitor.resetAll(context)
                            }
                            selectedCompletedIndex = 0
                            refreshMonitor()
                            Toast.makeText(
                                context,
                                context.getString(R.string.legacy_toast_history_reset),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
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
): String = withContext(Dispatchers.IO) {
    val bmp: Bitmap = createBitmap(width.coerceAtLeast(100), height.coerceAtLeast(100))
    val result = try {
        val canvas = Canvas(bmp)
        canvas.drawColor(if (isWhite) Color.WHITE else Color.BLACK)
        screensaverWriter.write(bmp)
    } finally {
        if (!bmp.isRecycled) {
            bmp.recycle()
        }
    }
    when (result) {
        is ScreensaverWriteResult.Success ->
            "Wrote ${if (isWhite) "Image B (WHITE)" else "Image A (BLACK)"} -> ${result.filePath} (${result.fileSizeBytes / 1024} KB)"
        is ScreensaverWriteResult.Error ->
            "Write FAILED: ${result.reason}"
    }
}
