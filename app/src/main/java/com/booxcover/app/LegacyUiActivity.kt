package com.booxcover.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.Bitmap
import androidx.core.net.toUri
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.data.NeoReaderRepository
import com.booxcover.app.extractor.BitmapDecodeUtils
import com.booxcover.app.hardware.DeviceProfileResolver
import com.booxcover.app.pipeline.RenderedScreensaverResult
import com.booxcover.app.pipeline.ScreensaverPipeline
import com.booxcover.app.pipeline.ScreensaverSyncOutcome
import com.booxcover.app.preferences.FallbackMode
import com.booxcover.app.preferences.MarginColor
import com.booxcover.app.preferences.ScaleMode
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.service.AutoSyncControllerFactory
import com.booxcover.app.service.BooxOptimizationLauncher
import com.booxcover.app.storage.FileProbeResult
import com.booxcover.app.storage.SafStorageAccessor
import com.booxcover.app.storage.StorageAccessor
import com.booxcover.app.storage.StorageAccessorFactory
import com.booxcover.app.ui.theme.EinkBadge
import com.booxcover.app.ui.theme.EinkBlack
import com.booxcover.app.ui.theme.EinkButton
import com.booxcover.app.ui.theme.EinkCard
import com.booxcover.app.ui.theme.EinkMonospaceBox
import com.booxcover.app.ui.theme.EinkTheme
import com.booxcover.app.ui.theme.EinkToggleOptionButton
import com.booxcover.app.ui.theme.EinkWhite
import com.booxcover.app.writer.BooxScreensaverLauncher
import com.booxcover.app.writer.ScreensaverWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

class LegacyUiActivity : ComponentActivity() {

    private lateinit var storageAccessor: StorageAccessor
    private lateinit var neoReaderRepository: NeoReaderRepository

    private val refreshTrigger = mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        storageAccessor = StorageAccessorFactory.create(this)
        neoReaderRepository = NeoReaderRepository(this)

        setContent {
            EinkTheme {
                LegacyMainScreen(
                    storageAccessor = storageAccessor,
                    neoReaderRepository = neoReaderRepository,
                    refreshSignal = refreshTrigger.value,
                    onRequestGithubPermissions = { requestGithubStoragePermission() },
                    onOpenPhase0 = {
                        startActivity(Intent(this, Phase0DiagnosticActivity::class.java))
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshTrigger.value++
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
    onRequestGithubPermissions: () -> Unit,
    onOpenPhase0: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val syncPrefs = remember { SyncPreferences(context) }
    val screensaverWriter = remember { ScreensaverWriter(context) }
    val screensaverPipeline = remember {
        ScreensaverPipeline(
            context = context,
            syncPreferences = syncPrefs,
            screensaverWriter = screensaverWriter
        )
    }

    var profile by remember { mutableStateOf(DeviceProfileResolver.resolve(context)) }
    var hasPermission by remember { mutableStateOf(storageAccessor.hasStoragePermission()) }
    var permissionSummary by remember { mutableStateOf(storageAccessor.getPermissionSummary()) }
    var bookResult by remember { mutableStateOf<BookQueryResult?>(null) }
    var fileProbe by remember { mutableStateOf<FileProbeResult?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }

    // Phase 2 Rendering & Preview State
    var renderConfig by remember { mutableStateOf(syncPrefs.loadConfig()) }
    var forceFallbackPreview by remember { mutableStateOf(false) }
    var renderedResult by remember { mutableStateOf<RenderedScreensaverResult?>(null) }
    var isRenderingPreview by remember { mutableStateOf(false) }

    val currentUuid = (bookResult as? BookQueryResult.Success)?.book?.uuid
    val isCustomWallpaperPreview = forceFallbackPreview && renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER

    var cropOffsetX by remember { mutableFloatStateOf(0.5f) }
    var cropOffsetY by remember { mutableFloatStateOf(0.5f) }

    // Phase 3 Screensaver Output & Sync State
    var syncHistory by remember { mutableStateOf(syncPrefs.loadSyncHistory()) }
    var fileStatus by remember { mutableStateOf(screensaverWriter.inspectExistingScreensaverFile()) }
    var isSyncing by remember { mutableStateOf(false) }
    var lastSyncOutcome by remember { mutableStateOf<ScreensaverSyncOutcome?>(null) }

    // Phase 4 Sync Triggers & Auto-Sync State
    val autoSyncController = remember { AutoSyncControllerFactory.create(context) }
    var isAutoSyncEnabled by remember { mutableStateOf(syncPrefs.isAutoSyncEnabled) }
    var isAutoSyncRunning by remember { mutableStateOf(autoSyncController.isRunning) }
    var isBatteryOptimizedWhitelisted by remember {
        mutableStateOf(BooxOptimizationLauncher.isIgnoringBatteryOptimizations(context))
    }

    val onSyncNow: () -> Unit = {
        val book = (bookResult as? BookQueryResult.Success)?.book
        if (book != null && hasPermission && !isSyncing) {
            isSyncing = true
            coroutineScope.launch {
                val outcome = screensaverPipeline.syncActiveBook(
                    storageAccessor = storageAccessor,
                    book = book,
                    config = renderConfig,
                    profile = profile,
                    skipIfAlreadyInSync = false,
                    cropOffsetX = cropOffsetX,
                    cropOffsetY = cropOffsetY,
                    triggerSource = "Manual In-App"
                )
                lastSyncOutcome = outcome
                syncHistory = syncPrefs.loadSyncHistory()
                fileStatus = screensaverWriter.inspectExistingScreensaverFile()
                autoSyncController.updateLastProcessedUuid(book.uuid)
                isSyncing = false
                when (outcome) {
                    is ScreensaverSyncOutcome.Success -> {
                        val alignName = if (renderConfig.scaleMode == ScaleMode.CENTER_CROP) {
                            if (cropOffsetY <= 0.05f) "Top Align" else if (cropOffsetY >= 0.95f) "Bottom Align" else "Center"
                        } else {
                            "Fit Center"
                        }
                        Toast.makeText(context, "Screensaver saved ($alignName)", Toast.LENGTH_SHORT).show()
                    }
                    is ScreensaverSyncOutcome.Error -> {
                        Toast.makeText(context, "Save failed: ${outcome.reason}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    LaunchedEffect(currentUuid, isCustomWallpaperPreview, renderConfig.scaleMode) {
        val (initialX, initialY) = if (isCustomWallpaperPreview) {
            syncPrefs.getWallpaperCropOffset()
        } else if (currentUuid != null) {
            syncPrefs.getCropOffset(currentUuid)
        } else {
            0.5f to 0.5f
        }
        cropOffsetX = initialX
        cropOffsetY = initialY
    }

    var customWallpaperThumbnail by remember { mutableStateOf<Bitmap?>(null) }
    var customWallpaperDimensions by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(renderConfig.hasCustomWallpaper) {
        if (renderConfig.hasCustomWallpaper) {
            withContext(Dispatchers.IO) {
                val file = syncPrefs.getWallpaperFile()
                if (file.exists() && file.length() > 0) {
                    val decoded = BitmapDecodeUtils.decodeSampledBitmap(
                        openStream = { FileInputStream(file) },
                        reqWidth = 400,
                        reqHeight = 400
                    )
                    customWallpaperThumbnail = decoded?.bitmap
                    if (decoded != null) {
                        customWallpaperDimensions = "${decoded.originalWidth} x ${decoded.originalHeight} px"
                    }
                } else {
                    customWallpaperThumbnail = null
                    customWallpaperDimensions = null
                }
            }
        } else {
            customWallpaperThumbnail = null
            customWallpaperDimensions = null
        }
    }

    // Launcher for legacy permissions (Android 9-10 github flavor)
    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasPermission = storageAccessor.hasStoragePermission()
        permissionSummary = storageAccessor.getPermissionSummary()
    }

    // Launcher for Play flavor SAF tree picker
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

                // Re-probe active book if available
                (bookResult as? BookQueryResult.Success)?.book?.let { book ->
                    fileProbe = storageAccessor.probeFileAccess(book.nativeAbsolutePath)
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to persist SAF permission: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Launcher for Custom Wallpaper image picker
    val wallpaperPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { imageUri ->
        if (imageUri != null) {
            try {
                val saved = context.contentResolver.openInputStream(imageUri)?.use { stream ->
                    syncPrefs.saveCustomWallpaper(stream)
                } ?: false
                if (saved) {
                    renderConfig = syncPrefs.loadConfig()
                    Toast.makeText(context, "Custom wallpaper saved", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Failed to save wallpaper image", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Error saving wallpaper: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Launcher for Notification Permission (Android 13+ FGS requirement)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            autoSyncController.start()
            isAutoSyncEnabled = true
            isAutoSyncRunning = autoSyncController.isRunning
            Toast.makeText(context, "Background auto-sync enabled", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Notification permission is required for background auto-sync", Toast.LENGTH_LONG).show()
        }
    }

    val onToggleAutoSync: (Boolean) -> Unit = { enable ->
        if (enable) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                autoSyncController.start()
                isAutoSyncEnabled = true
                isAutoSyncRunning = autoSyncController.isRunning
                Toast.makeText(context, "Background auto-sync enabled", Toast.LENGTH_SHORT).show()
            }
        } else {
            autoSyncController.stop()
            isAutoSyncEnabled = false
            isAutoSyncRunning = autoSyncController.isRunning
            Toast.makeText(context, "Background auto-sync disabled", Toast.LENGTH_SHORT).show()
        }
    }

    val refreshData: () -> Unit = {
        isRefreshing = true
        profile = DeviceProfileResolver.resolve(context)
        hasPermission = storageAccessor.hasStoragePermission()
        permissionSummary = storageAccessor.getPermissionSummary()
        renderConfig = syncPrefs.loadConfig()
        syncHistory = syncPrefs.loadSyncHistory()
        fileStatus = screensaverWriter.inspectExistingScreensaverFile()
        isAutoSyncEnabled = syncPrefs.isAutoSyncEnabled
        if (isAutoSyncEnabled && !autoSyncController.isRunning) {
            autoSyncController.start()
        }
        isAutoSyncRunning = autoSyncController.isRunning
        isBatteryOptimizedWhitelisted = BooxOptimizationLauncher.isIgnoringBatteryOptimizations(context)

        coroutineScope.launch {
            val result = neoReaderRepository.queryActiveBook()
            bookResult = result
            if (result is BookQueryResult.Success) {
                fileProbe = storageAccessor.probeFileAccess(result.book.nativeAbsolutePath)
            } else {
                fileProbe = null
            }
            isRefreshing = false
        }
    }

    LaunchedEffect(refreshSignal) {
        refreshData()
    }

    // Debounced screensaver rendering on book or configuration changes
    LaunchedEffect(bookResult, renderConfig, forceFallbackPreview, hasPermission, cropOffsetX, cropOffsetY) {
        val book = (bookResult as? BookQueryResult.Success)?.book
        if (book == null || !hasPermission) {
            renderedResult = null
            return@LaunchedEffect
        }
        isRenderingPreview = true
        delay(250.milliseconds) // Debounce rapid settings toggling or drag gestures
        try {
            val result = screensaverPipeline.render(
                storageAccessor = storageAccessor,
                book = book,
                config = renderConfig,
                profile = profile,
                forceFallback = forceFallbackPreview,
                cropOffsetX = cropOffsetX,
                cropOffsetY = cropOffsetY
            )
            renderedResult = result
        } catch (_: Exception) {
            renderedResult = null
        } finally {
            isRenderingPreview = false
        }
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
                    text = "BooxCover",
                    color = EinkBlack,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Universal Standby Screensaver",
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
                modifier = Modifier.padding(bottom = 8.dp)
            )

            if (storageAccessor.flavorName == "play") {
                EinkButton(
                    text = if (hasPermission) "Re-select Root Books Directory (SAF)" else "Select Root Books Directory (SAF)",
                    onClick = { safTreeLauncher.launch(null) }
                )
            } else {
                if (!hasPermission) {
                    EinkButton(
                        text = "Grant All Files Access Permission",
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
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
                    Text(
                        text = "Direct filesystem access is active. Sideloaded books and MicroSD cards can be read directly.",
                        color = EinkBlack,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Card 2: Hardware Profile & Eink Panel
        EinkCard(title = "2. Hardware & Display Profile") {
            val specs = buildString {
                appendLine("Model        : ${profile.model} (${profile.device})")
                appendLine("Brand / Mfr  : ${profile.brand} / ${profile.manufacturer}")
                appendLine("Firmware     : ${profile.firmwareDisplay}")
                appendLine("Android OS   : Android ${profile.androidRelease} (API ${profile.sdkInt})")
                appendLine("Raw Bounds   : ${profile.rawWidth} x ${profile.rawHeight} px")
                appendLine("Panel Canvas : ${profile.panelWidth} x ${profile.panelHeight} px (${profile.aspectRatio})")
                append("Form Factor  : ${profile.formFactorLabel}")
            }
            EinkMonospaceBox(text = specs)
        }

        // Card 3: Active NeoReader Book & File Access
        EinkCard(title = "3. Active NeoReader Book") {
            when (val res = bookResult) {
                is BookQueryResult.Success -> {
                    val book = res.book
                    val formattedDate = if (book.lastAccessMillis > 0L) {
                        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(book.lastAccessMillis))
                    } else {
                        "Unknown"
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = book.title,
                            color = EinkBlack,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        if (book.extension.isNotEmpty()) {
                            EinkBadge(text = ".${book.extension.uppercase(Locale.US)}")
                        }
                    }

                    if (book.authors.isNotEmpty()) {
                        Text(
                            text = "Author: ${book.authors}",
                            color = EinkBlack,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }

                    val details = buildString {
                        appendLine("UUID        : ${book.uuid}")
                        appendLine("Last Access : $formattedDate")
                        appendLine("Query Syntax: ${book.querySyntaxUsed}")
                        append("File Path   : ${book.nativeAbsolutePath}")
                    }
                    EinkMonospaceBox(text = details, modifier = Modifier.padding(bottom = 8.dp))

                    // Storage Probe Verification
                    fileProbe?.let { probe ->
                        Text(
                            text = "Storage Read Verification:",
                            color = EinkBlack,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        EinkMonospaceBox(
                            text = buildString {
                                appendLine("Readable     : ${probe.isReadable}")
                                appendLine("Size         : ${if (probe.fileSizeBytes >= 0) "${probe.fileSizeBytes} bytes" else "Unknown"}")
                                appendLine("Seekable PFD : ${probe.canOpenDescriptor}")
                                append("Status       : ${probe.statusMessage}")
                            }
                        )
                    }
                }
                is BookQueryResult.EmptyLibrary -> {
                    Text(
                        text = "No Active Book Found",
                        color = EinkBlack,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    Text(
                        text = res.diagnosticNote,
                        color = EinkBlack,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    EinkMonospaceBox(
                        text = "NeoReader Visible: ${res.neoReaderInstalled}\nContentProvider Resolved: ${res.providerResolved}"
                    )
                }
                is BookQueryResult.Error -> {
                    Text(
                        text = "Database Query Error",
                        color = EinkBlack,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    EinkMonospaceBox(text = "Error: ${res.reason}\nType: ${res.exceptionType ?: "None"}")
                }
                null -> {
                    Text(
                        text = "Querying NeoReader database...",
                        color = EinkBlack,
                        fontSize = 13.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            EinkButton(
                text = if (isRefreshing) "Refreshing..." else "Refresh Active Book",
                onClick = { refreshData() },
                enabled = !isRefreshing
            )
        }

        // Card 4: Interactive Screensaver Canvas Preview
        EinkCard {
            val isInSync = renderedResult != null &&
                renderedResult!!.cacheKey == syncHistory.lastSyncedCacheKey &&
                fileStatus.exists

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "4. Standby Screensaver Canvas Preview",
                    color = EinkBlack,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (renderedResult != null) {
                    if (isInSync) {
                        EinkBadge(text = "SAVED")
                    } else {
                        EinkBadge(text = "UNSAVED")
                    }
                }
            }
            if (isRenderingPreview) {
                Text(
                    text = "Rendering screensaver canvas...",
                    color = EinkBlack,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else if (renderedResult != null) {
                val result = renderedResult!!
                val panelAspect = profile.panelWidth.toFloat() / profile.panelHeight.toFloat()
                val srcAspect = result.originalHeight.toFloat() / result.originalWidth.toFloat().coerceAtLeast(1f)
                val targetAspect = profile.panelHeight.toFloat() / profile.panelWidth.toFloat()
                val isHeightOverflow = srcAspect >= targetAspect
                val isCropAdjustable = renderConfig.scaleMode == ScaleMode.CENTER_CROP && (!result.isFallback || renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = if (isCropAdjustable) 4.dp else 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = result.previewBitmap.asImageBitmap(),
                        contentDescription = "Standby Screensaver Preview",
                        modifier = Modifier
                            .fillMaxWidth(0.72f)
                            .aspectRatio(panelAspect)
                            .border(1.dp, EinkBlack)
                            .pointerInput(renderConfig.scaleMode, isCustomWallpaperPreview, currentUuid) {
                                if (!isCropAdjustable) return@pointerInput
                                detectDragGestures(
                                    onDragEnd = {
                                        if (isCustomWallpaperPreview) {
                                            syncPrefs.setWallpaperCropOffset(cropOffsetX, cropOffsetY)
                                        } else if (currentUuid != null) {
                                            syncPrefs.setCropOffset(currentUuid, cropOffsetX, cropOffsetY)
                                        }
                                    }
                                ) { change, dragAmount ->
                                    change.consume()
                                    val dragFactor = 0.0035f
                                    if (isHeightOverflow) {
                                        cropOffsetY = (cropOffsetY - dragAmount.y * dragFactor).coerceIn(0f, 1f)
                                    } else {
                                        cropOffsetX = (cropOffsetX - dragAmount.x * dragFactor).coerceIn(0f, 1f)
                                    }
                                }
                            }
                    )
                }

                if (isCropAdjustable) {
                    val activeVal = if (isHeightOverflow) cropOffsetY else cropOffsetX
                    val pct = (activeVal * 100).toInt()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isHeightOverflow) "Crop Alignment (Drag up/down)" else "Crop Alignment (Drag left/right)",
                            color = EinkBlack,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        EinkBadge(text = "$pct%")
                    }

                    // 1-Tap Alignment Presets
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val firstLabel = if (isHeightOverflow) "Top Align" else "Left Align"
                        val lastLabel = if (isHeightOverflow) "Bottom Align" else "Right Align"

                        EinkToggleOptionButton(
                            text = firstLabel,
                            isSelected = activeVal <= 0.05f,
                            onClick = {
                                if (isHeightOverflow) cropOffsetY = 0f else cropOffsetX = 0f
                                if (isCustomWallpaperPreview) {
                                    syncPrefs.setWallpaperCropOffset(cropOffsetX, cropOffsetY)
                                } else if (currentUuid != null) {
                                    syncPrefs.setCropOffset(currentUuid, cropOffsetX, cropOffsetY)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        EinkToggleOptionButton(
                            text = "Center",
                            isSelected = activeVal in 0.45f..0.55f,
                            onClick = {
                                cropOffsetX = 0.5f
                                cropOffsetY = 0.5f
                                if (isCustomWallpaperPreview) {
                                    syncPrefs.setWallpaperCropOffset(0.5f, 0.5f)
                                } else if (currentUuid != null) {
                                    syncPrefs.setCropOffset(currentUuid, 0.5f, 0.5f)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        EinkToggleOptionButton(
                            text = lastLabel,
                            isSelected = activeVal >= 0.95f,
                            onClick = {
                                if (isHeightOverflow) cropOffsetY = 1f else cropOffsetX = 1f
                                if (isCustomWallpaperPreview) {
                                    syncPrefs.setWallpaperCropOffset(cropOffsetX, cropOffsetY)
                                } else if (currentUuid != null) {
                                    syncPrefs.setCropOffset(currentUuid, cropOffsetX, cropOffsetY)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Direct 1-tap Save & Apply button for the chosen crop
                    EinkButton(
                        text = if (isSyncing) "Saving Screensaver..." else "Save & Apply to Screensaver",
                        onClick = onSyncNow,
                        enabled = !isSyncing && bookResult is BookQueryResult.Success && hasPermission,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }

                val telemetry = buildString {
                    appendLine("Extraction  : ${result.sourceFormat} (${result.strategyDescription})")
                    appendLine("Source Dims : ${result.originalWidth} x ${result.originalHeight} px (sampleSize=${result.sampleSize})")
                    appendLine("Target Panel: ${profile.panelWidth} x ${profile.panelHeight} px (${profile.aspectRatio})")
                    appendLine("Scale & Marg: ${renderConfig.scaleMode.name} / ${renderConfig.marginColor.name}")
                    appendLine("Fallback    : ${if (result.isFallback) "ACTIVE (${renderConfig.fallbackMode.name})" else "No (Cover Extracted)"}")
                    append("Render Time : ${result.elapsedMs} ms")
                }
                EinkMonospaceBox(text = telemetry, modifier = Modifier.padding(bottom = 10.dp))

                EinkButton(
                    text = if (isSyncing) "Saving Screensaver..." else "Save & Apply to Screensaver",
                    onClick = onSyncNow,
                    enabled = !isSyncing && bookResult is BookQueryResult.Success && hasPermission,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                EinkButton(
                    text = if (forceFallbackPreview) {
                        "Show Real Active Book Cover"
                    } else {
                        if (renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER) {
                            "Preview Custom Wallpaper Screensaver"
                        } else {
                            "Preview Typographic Fallback"
                        }
                    },
                    onClick = { forceFallbackPreview = !forceFallbackPreview }
                )
            } else {
                Text(
                    text = if (!hasPermission) "Grant storage access above to preview screensaver canvas." else "Open a document in NeoReader to generate screensaver preview.",
                    color = EinkBlack,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        }

        // Card 5: E-Ink Rendering & Fallback Settings
        EinkCard(title = "5. Rendering & Fallback Settings") {
            Text(
                text = "Cover Scaling Mode",
                color = EinkBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EinkToggleOptionButton(
                    text = "Fit Center (Default)",
                    isSelected = renderConfig.scaleMode == ScaleMode.FIT_CENTER,
                    onClick = {
                        syncPrefs.setScaleMode(ScaleMode.FIT_CENTER)
                        renderConfig = syncPrefs.loadConfig()
                    },
                    modifier = Modifier.weight(1f)
                )
                EinkToggleOptionButton(
                    text = "Center Crop",
                    isSelected = renderConfig.scaleMode == ScaleMode.CENTER_CROP,
                    onClick = {
                        syncPrefs.setScaleMode(ScaleMode.CENTER_CROP)
                        renderConfig = syncPrefs.loadConfig()
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = "Margin Fill Color",
                color = EinkBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EinkToggleOptionButton(
                    text = "White Margins (#FFF)",
                    isSelected = renderConfig.marginColor == MarginColor.WHITE,
                    onClick = {
                        syncPrefs.setMarginColor(MarginColor.WHITE)
                        renderConfig = syncPrefs.loadConfig()
                    },
                    modifier = Modifier.weight(1f)
                )
                EinkToggleOptionButton(
                    text = "Black Margins (#000)",
                    isSelected = renderConfig.marginColor == MarginColor.BLACK,
                    onClick = {
                        syncPrefs.setMarginColor(MarginColor.BLACK)
                        renderConfig = syncPrefs.loadConfig()
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = "Missing Cover Fallback Mode",
                color = EinkBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EinkToggleOptionButton(
                    text = "Typographic Cover",
                    isSelected = renderConfig.fallbackMode == FallbackMode.TYPOGRAPHIC_COVER,
                    onClick = {
                        syncPrefs.setFallbackMode(FallbackMode.TYPOGRAPHIC_COVER)
                        renderConfig = syncPrefs.loadConfig()
                    },
                    modifier = Modifier.weight(1f)
                )
                EinkToggleOptionButton(
                    text = "Custom Wallpaper",
                    isSelected = renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER,
                    onClick = {
                        syncPrefs.setFallbackMode(FallbackMode.CUSTOM_WALLPAPER)
                        renderConfig = syncPrefs.loadConfig()
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            if (renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER) {
                if (renderConfig.hasCustomWallpaper) {
                    val file = syncPrefs.getWallpaperFile()
                    val sizeKb = (file.length() + 1023) / 1024
                    val info = "Selected Wallpaper: ${customWallpaperDimensions ?: "Loading..."} ($sizeKb KB)"
                    Text(
                        text = info,
                        color = EinkBlack,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )

                    customWallpaperThumbnail?.let { thumb ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = thumb.asImageBitmap(),
                                contentDescription = "Custom Wallpaper Thumbnail Preview",
                                modifier = Modifier
                                    .fillMaxWidth(0.62f)
                                    .aspectRatio(thumb.width.toFloat() / thumb.height.toFloat())
                                    .border(1.dp, EinkBlack)
                            )
                        }
                    }
                } else {
                    Text(
                        text = "No custom wallpaper configured (falls back to Typographic Cover)",
                        color = EinkBlack,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = if (renderConfig.hasCustomWallpaper) 8.dp else 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EinkButton(
                        text = if (renderConfig.hasCustomWallpaper) "Replace Wallpaper" else "Pick Wallpaper Image",
                        onClick = { wallpaperPickerLauncher.launch(arrayOf("image/*")) },
                        modifier = Modifier.weight(1f)
                    )
                    if (renderConfig.hasCustomWallpaper) {
                        EinkButton(
                            text = "Remove",
                            onClick = {
                                syncPrefs.removeCustomWallpaper()
                                renderConfig = syncPrefs.loadConfig()
                            },
                            modifier = Modifier.weight(0.6f)
                        )
                    }
                }

                if (renderConfig.hasCustomWallpaper) {
                    if (renderConfig.scaleMode == ScaleMode.CENTER_CROP) {
                        val (wpX, wpY) = syncPrefs.getWallpaperCropOffset()
                        Text(
                            text = "Wallpaper Alignment Preset",
                            color = EinkBlack,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EinkToggleOptionButton(
                                text = "Top Align",
                                isSelected = wpY <= 0.05f,
                                onClick = {
                                    syncPrefs.setWallpaperCropOffset(wpX, 0f)
                                    if (isCustomWallpaperPreview) cropOffsetY = 0f
                                },
                                modifier = Modifier.weight(1f)
                            )
                            EinkToggleOptionButton(
                                text = "Center",
                                isSelected = wpY in 0.45f..0.55f,
                                onClick = {
                                    syncPrefs.setWallpaperCropOffset(0.5f, 0.5f)
                                    if (isCustomWallpaperPreview) {
                                        cropOffsetX = 0.5f
                                        cropOffsetY = 0.5f
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            EinkToggleOptionButton(
                                text = "Bottom Align",
                                isSelected = wpY >= 0.95f,
                                onClick = {
                                    syncPrefs.setWallpaperCropOffset(wpX, 1f)
                                    if (isCustomWallpaperPreview) cropOffsetY = 1f
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    EinkButton(
                        text = "Preview Formatted Standby Screensaver",
                        onClick = {
                            forceFallbackPreview = true
                        }
                    )
                }
            }
        }

        // Card 6: Standby Screensaver Output & Boox OS Setup
        EinkCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "6. Standby Screensaver Output & Boox OS Setup",
                    color = EinkBlack,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (fileStatus.exists) {
                    EinkBadge(text = "FILE READY")
                } else {
                    EinkBadge(text = "NOT CREATED")
                }
            }

            val formattedMtime = if (fileStatus.lastModifiedMillis > 0L) {
                SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(fileStatus.lastModifiedMillis))
            } else {
                "None"
            }
            val formattedSyncTime = if (syncHistory.lastSyncedTimestampMillis > 0L) {
                SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(syncHistory.lastSyncedTimestampMillis))
            } else {
                "Never"
            }

            val fileStatusText = buildString {
                appendLine("Target Path : ${fileStatus.absolutePath}")
                appendLine("On-Disk File: ${if (fileStatus.exists) "Present (${fileStatus.fileSizeBytes} bytes, modified $formattedMtime)" else "Not created yet (Tap 'Sync Now')"}")
                appendLine("Last Synced : ${syncHistory.lastSyncedBookTitle ?: "None"}")
                appendLine("Book UUID   : ${syncHistory.lastSyncedBookUuid ?: "None"}")
                appendLine("Write Method: ${syncHistory.lastSyncedWriteMethod ?: "None"}")
                appendLine("Media URI   : ${syncHistory.lastSyncedMediaUri ?: "None"}")
                append("Last Sync At: $formattedSyncTime")
            }
            EinkMonospaceBox(text = fileStatusText, modifier = Modifier.padding(bottom = 10.dp))

            // Action Required card for Play flavor NOT_OWNER error
            val currentError = lastSyncOutcome as? ScreensaverSyncOutcome.Error
            if (currentError != null && currentError.isNotOwnerError) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(2.dp, EinkBlack)
                        .background(EinkWhite)
                        .padding(10.dp)
                ) {
                    Column {
                        Text(
                            text = "Action Required: Overwrite Blocked",
                            color = EinkBlack,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        Text(
                            text = "An existing 'cover.png' in Pictures/Screensaver was created by another application or previous install and cannot be overwritten by this build flavor.\n\nPlease open a file manager, delete '/sdcard/Pictures/Screensaver/cover.png', and tap 'Sync Now' again.",
                            color = EinkBlack,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        EinkButton(
                            text = "Retry Sync Now",
                            onClick = onSyncNow,
                            enabled = !isSyncing
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Save & Apply button
            EinkButton(
                text = if (isSyncing) "Saving Screensaver..." else "Save & Apply to Screensaver",
                onClick = onSyncNow,
                enabled = !isSyncing && bookResult is BookQueryResult.Success && hasPermission,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            // Open Boox Screensaver App / Settings button
            EinkButton(
                text = "Open Boox Screensaver App / Settings",
                onClick = { BooxScreensaverLauncher.openScreensaverSettings(context) },
                modifier = Modifier.padding(bottom = 12.dp)
            )

            // Boox Native Screensaver One-Time Setup Guide
            Text(
                text = "Boox Native Screensaver Setup Guide:",
                color = EinkBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            val setupGuide = buildString {
                appendLine("1. Tap 'Save & Apply to Screensaver' above to generate cover.png.")
                appendLine("2. Open the native Boox 'Screensaver' app (via button above or Boox Apps).")
                appendLine("3. Choose 'Image Screensaver' and select 'cover.png' (located in Screensaver/).")
                append("4. Press the Boox physical Power button to lock and confirm your cover appears!")
            }
            EinkMonospaceBox(text = setupGuide)
        }

        // Card 7: Sync Triggers, Quick Tile & Auto-Sync
        EinkCard(title = "7. Sync Triggers, Quick Tile & Auto-Sync") {
            Text(
                text = "Choose how BooxCover updates the standby screensaver when reading in NeoReader.",
                color = EinkBlack,
                fontSize = 13.sp,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            // Sub-Section A: Quick Settings Tile (Recommended Default)
            Text(
                text = "Primary Trigger: Quick Settings Tile (Recommended)",
                color = EinkBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            Text(
                text = "Swipe down the Boox Control Center and tap 'Sync Cover' for instantaneous 1-tap updates. Zero background battery consumption, completely immune to Boox App Freeze.",
                color = EinkBlack,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            EinkButton(
                text = "Add 'Sync Cover' Tile to Control Center",
                onClick = {
                    BooxOptimizationLauncher.requestAddQuickSettingsTile(context) { _, msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                },
                modifier = Modifier.padding(bottom = 6.dp)
            )

            val tileGuide = buildString {
                appendLine("Manual Tile Setup:")
                appendLine("1. Swipe down the Boox Control Center from top-right.")
                appendLine("2. Tap the Pencil / Edit icon to customize quick tiles.")
                append("3. Drag 'Sync Cover' into your active tiles.")
            }
            EinkMonospaceBox(text = tileGuide, modifier = Modifier.padding(bottom = 14.dp))

            // Sub-Section B: Background Auto-Sync
            Text(
                text = "Secondary Trigger: Background Auto-Sync",
                color = EinkBlack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            if (autoSyncController.isSupported) {
                Text(
                    text = "Monitors the Onyx database via ContentObserver with a 500ms debounce filter, updating the screensaver automatically whenever you switch books.",
                    color = EinkBlack,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EinkToggleOptionButton(
                        text = "Tile Only (Default)",
                        isSelected = !isAutoSyncEnabled,
                        onClick = { onToggleAutoSync(false) },
                        modifier = Modifier.weight(1f)
                    )
                    EinkToggleOptionButton(
                        text = "Auto-Sync (Background)",
                        isSelected = isAutoSyncEnabled,
                        onClick = { onToggleAutoSync(true) },
                        modifier = Modifier.weight(1f)
                    )
                }

                val telemetry = buildString {
                    appendLine("Auto-Sync Setting : ${if (isAutoSyncEnabled) "ENABLED (Reboot Persistent)" else "DISABLED (Manual Tile Only)"}")
                    appendLine("Foreground Service: ${if (isAutoSyncRunning) "RUNNING (Active)" else "STOPPED"}")
                    appendLine("Battery Whitelist : ${if (isBatteryOptimizedWhitelisted) "UNRESTRICTED (Exempt from sleep kills)" else "OPTIMIZED (May be frozen by Boox)"}")
                    appendLine("Last Sync Source  : ${syncHistory.lastSyncedTriggerSource ?: "None"}")
                    append("Last Observer UUID: ${autoSyncController.lastProcessedUuid ?: "None"}")
                }
                EinkMonospaceBox(text = telemetry, modifier = Modifier.padding(bottom = 10.dp))

                Text(
                    text = "Boox App Freeze & Battery Optimization Guide:",
                    color = EinkBlack,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                val freezeGuide = buildString {
                    appendLine("To prevent Boox OS from terminating BooxCover during sleep:")
                    appendLine("1. Tap 'Battery Whitelist' below and verify BooxCover is exempt.")
                    appendLine("2. To verify App Freeze: Go to Boox Home -> 'Apps' tab.")
                    appendLine("3. Tap the Snowflake icon at top-right (or long-press BooxCover -> Manage).")
                    append("4. Verify that Auto Freeze is turned OFF (default is OFF).")
                }
                EinkMonospaceBox(text = freezeGuide, modifier = Modifier.padding(bottom = 8.dp))

                EinkButton(
                    text = "Battery Whitelist",
                    onClick = { BooxOptimizationLauncher.openBatteryOptimizationSettings(context) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                )
            } else {
                val playNote = buildString {
                    appendLine("Google Play Compliance Note:")
                    appendLine("Persistent background foreground services and all-files boot receivers are excluded from the Google Play build flavor.")
                    append("Use the zero-battery Quick Settings Tile above for fast 1-tap screensaver updates.")
                }
                EinkMonospaceBox(text = playNote)
            }
        }

        // Card 8: Diagnostics & Hardware Testing
        EinkCard(title = "8. Diagnostics Suite") {
            Text(
                text = "Run low-level ContentProvider, native screensaver sleep cache, and storage tests from Phase 0.",
                color = EinkBlack,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            EinkButton(
                text = "Open Phase 0 Diagnostic Suite",
                onClick = onOpenPhase0
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}
