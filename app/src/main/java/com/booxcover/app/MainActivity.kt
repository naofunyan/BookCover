package com.booxcover.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.data.NeoReaderRepository
import com.booxcover.app.hardware.DeviceProfileResolver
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
import com.booxcover.app.ui.theme.EinkWhite
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private lateinit var storageAccessor: StorageAccessor
    private lateinit var neoReaderRepository: NeoReaderRepository

    private val refreshTrigger = mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        storageAccessor = StorageAccessorFactory.create(this)
        neoReaderRepository = NeoReaderRepository(this)

        setContent {
            EinkTheme {
                MainScreen(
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
fun MainScreen(
    storageAccessor: StorageAccessor,
    neoReaderRepository: NeoReaderRepository,
    refreshSignal: Int,
    onRequestGithubPermissions: () -> Unit,
    onOpenPhase0: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var profile by remember { mutableStateOf(DeviceProfileResolver.resolve(context)) }
    var hasPermission by remember { mutableStateOf(storageAccessor.hasStoragePermission()) }
    var permissionSummary by remember { mutableStateOf(storageAccessor.getPermissionSummary()) }
    var bookResult by remember { mutableStateOf<BookQueryResult?>(null) }
    var fileProbe by remember { mutableStateOf<FileProbeResult?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }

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

    val refreshData: () -> Unit = {
        isRefreshing = true
        profile = DeviceProfileResolver.resolve(context)
        hasPermission = storageAccessor.hasStoragePermission()
        permissionSummary = storageAccessor.getPermissionSummary()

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

        // Card 4: Diagnostics & Hardware Testing
        EinkCard(title = "4. Diagnostics Suite") {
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
