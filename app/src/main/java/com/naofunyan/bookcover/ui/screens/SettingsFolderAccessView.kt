package com.naofunyan.bookcover.ui.screens

import android.annotation.SuppressLint
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.KoReaderSource
import com.naofunyan.bookcover.data.LibreraSource
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.data.ReaderSourceStatus
import com.naofunyan.bookcover.data.ReadestSource
import com.naofunyan.bookcover.storage.SafGrantedFolder
import com.naofunyan.bookcover.storage.SafStorageAccessor
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.BrutalistSectionCard
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkMutedText
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import java.util.Locale

internal data class BookFolderEntry(
    val folder: SafGrantedFolder,
    val coveredAppNames: List<String> = emptyList()
)

internal data class ReadingAppFolderEntry(
    val folder: SafGrantedFolder,
    val appNames: List<String>
)

internal data class ClassifiedSafFolders(
    val bookFolders: List<BookFolderEntry>,
    val readingAppFolders: List<ReadingAppFolderEntry>
)

@SuppressLint("SdCardPath")
private fun normalizeNativePath(path: String): String {
    val trimmed = path.trim().trimEnd('/')
    return when {
        trimmed == "/sdcard" -> "/storage/emulated/0"
        trimmed.startsWith("/sdcard/") -> "/storage/emulated/0/" + trimmed.removePrefix("/sdcard/")
        trimmed == "/storage/self/primary" -> "/storage/emulated/0"
        trimmed.startsWith("/storage/self/primary/") ->
            "/storage/emulated/0/" + trimmed.removePrefix("/storage/self/primary/")
        else -> trimmed
    }
}

internal fun classifySafGrantedFolders(
    grantedFolders: List<SafGrantedFolder>,
    readerSourceStatuses: List<ReaderSourceStatus>
): ClassifiedSafFolders {
    val appTargets: List<Pair<String, List<String>>> = if (readerSourceStatuses.isNotEmpty()) {
        readerSourceStatuses
            .filter { it.sourceId != ReaderSourceIds.NEOREADER }
            .map { status ->
                val rawTargets = status.customFolderPath
                    ?.takeIf { it.isNotBlank() }
                    ?.let { listOf(it) }
                    ?: status.defaultDataFolders
                status.displayName to rawTargets.map(::normalizeNativePath).filter { it.isNotBlank() }
            }
            .filter { it.second.isNotEmpty() }
    } else {
        listOf(
            "KOReader" to listOf(normalizeNativePath(KoReaderSource.DEFAULT_DATA_FOLDER)),
            "Librera" to listOf(normalizeNativePath(LibreraSource.DEFAULT_DATA_FOLDER)),
            "Readest" to listOf(normalizeNativePath(ReadestSource.DEFAULT_DATA_FOLDER))
        )
    }

    val autoDetectedAppTargets: List<Pair<String, String>> = readerSourceStatuses
        .filter {
            it.sourceId != ReaderSourceIds.NEOREADER &&
                it.customFolderPath.isNullOrBlank() &&
                !it.detectedFolderPath.isNullOrBlank()
        }
        .map { status ->
            status.displayName to normalizeNativePath(status.detectedFolderPath!!)
        }
        .filter { it.second.isNotBlank() }

    val bookFolders = mutableListOf<BookFolderEntry>()
    val readingAppFolders = mutableListOf<ReadingAppFolderEntry>()

    for (folder in grantedFolders) {
        val grantedPath = SafStorageAccessor.resolveNativePathFromTreeDocId(folder.treeDocId)
            ?.let(::normalizeNativePath)
        val exactApps = if (grantedPath != null) {
            appTargets
                .filter { (_, targetPaths) ->
                    targetPaths.any { target -> target.equals(grantedPath, ignoreCase = true) }
                }
                .map { it.first }
                .distinct()
        } else {
            emptyList()
        }

        if (exactApps.isNotEmpty()) {
            readingAppFolders.add(ReadingAppFolderEntry(folder = folder, appNames = exactApps))
        } else {
            val coveredFromTargets = appTargets
                .filter { (_, targetPaths) ->
                    targetPaths.any { target ->
                        SafStorageAccessor.resolveRelativeSegments(target, folder.treeDocId)
                            ?.isNotEmpty() == true
                    }
                }
                .map { it.first }
            val coveredFromDetected = autoDetectedAppTargets
                .filter { (_, detectedPath) ->
                    SafStorageAccessor.resolveRelativeSegments(detectedPath, folder.treeDocId) != null
                }
                .map { it.first }
            val coveredApps = (coveredFromTargets + coveredFromDetected).distinct()
            bookFolders.add(BookFolderEntry(folder = folder, coveredAppNames = coveredApps))
        }
    }

    return ClassifiedSafFolders(
        bookFolders = bookFolders,
        readingAppFolders = readingAppFolders
    )
}

/**
 * Dedicated Play-flavor sub-screen separating user book folders from reading app data folders.
 */
@Composable
internal fun SettingsFolderAccessView(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    onBack: () -> Unit,
    sideButtonScrollEvent: SideButtonScrollEvent? = null
) {
    val scrollState = rememberScrollState()

    LaunchedEffect(sideButtonScrollEvent?.id) {
        val event = sideButtonScrollEvent ?: return@LaunchedEffect
        scrollState.jumpPage(event.direction)
    }

    Box(
        modifier = Modifier
            .testTag(UiTestTags.SETTINGS_FOLDER_ACCESS_VIEW)
            .fillMaxSize()
            .background(EinkWhite)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        )
        Column(modifier = Modifier.fillMaxSize()) {
            SettingsSubScreenHeader(
                title = stringResource(R.string.settings_folder_access_title),
                onBack = onBack
            )

            @Suppress("UnusedBoxWithConstraintsScope")
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState),
                contentAlignment = Alignment.TopCenter
            ) {
                val stackRowActions = maxWidth < 460.dp
                val classified = remember(state.grantedBookFolders, state.readerSourceStatuses) {
                    classifySafGrantedFolders(state.grantedBookFolders, state.readerSourceStatuses)
                }
                val addButtonText = stringResource(
                    if (classified.bookFolders.isEmpty()) {
                        R.string.settings_saf_btn_add_first
                    } else {
                        R.string.settings_saf_btn_add_more
                    }
                )
                val removeButtonText = stringResource(R.string.common_remove)
                val actionButtonWidth = rememberUnifiedSettingsButtonWidth(
                    buttons = buildList {
                        add(addButtonText to false)
                        if (state.grantedBookFolders.isNotEmpty()) {
                            add(removeButtonText to false)
                        }
                    }
                )

                Column(
                    modifier = Modifier
                        .widthIn(max = 860.dp)
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // Card 1: Book Folders
                    BrutalistSectionCard(
                        title = stringResource(R.string.settings_saf_folders_title),
                        iconRes = R.drawable.ic_rule_folder,
                        modifier = Modifier.testTag(UiTestTags.SETTINGS_FOLDER_ACCESS_BOOK_CARD)
                    ) {
                        if (stackRowActions) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(EinkWhite)
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_saf_folders_desc),
                                    color = EinkBlack,
                                    fontSize = BooxTextSizes.Body,
                                    lineHeight = 21.sp
                                )
                                SettingsRowFixedButton(
                                    text = addButtonText,
                                    isInverted = classified.bookFolders.isEmpty(),
                                    minWidth = actionButtonWidth,
                                    fullWidth = true,
                                    onClick = callbacks.onRequestStoragePermission
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(EinkWhite)
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_saf_folders_desc),
                                    color = EinkBlack,
                                    fontSize = BooxTextSizes.Body,
                                    lineHeight = 21.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                SettingsRowFixedButton(
                                    text = addButtonText,
                                    isInverted = classified.bookFolders.isEmpty(),
                                    minWidth = actionButtonWidth,
                                    onClick = callbacks.onRequestStoragePermission
                                )
                            }
                        }

                        HorizontalDivider(thickness = 2.dp, color = EinkBlack)

                        if (classified.bookFolders.isEmpty()) {
                            val emptyNoticeRes = if (classified.readingAppFolders.isEmpty()) {
                                R.string.settings_saf_empty_notice
                            } else {
                                R.string.settings_saf_books_empty_notice
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(EinkWhite)
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .background(EinkBlack)
                                )
                                Text(
                                    text = stringResource(emptyNoticeRes),
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = BooxTextSizes.Caption,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else {
                            classified.bookFolders.forEachIndexed { index, entry ->
                                if (index > 0) {
                                    HorizontalDivider(thickness = 1.dp, color = EinkBlack)
                                }
                                FolderAccessItemRow(
                                    displayLabel = entry.folder.displayLabel,
                                    removeButtonText = removeButtonText,
                                    removeButtonTag = UiTestTags.settingsSafRemoveFolder(entry.folder.treeDocId),
                                    buttonMinWidth = actionButtonWidth,
                                    stackButtonAtBottom = stackRowActions,
                                    onRemove = { callbacks.onRemoveSafFolder(entry.folder.uri) },
                                    subtitleContent = {
                                        if (entry.coveredAppNames.isNotEmpty()) {
                                            Text(
                                                text = stringResource(
                                                    R.string.settings_saf_read_only_also_used_by,
                                                    entry.coveredAppNames.joinToString(", ").uppercase(Locale.US)
                                                ),
                                                color = EinkBlack,
                                                fontFamily = GoogleSansFlex,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = BooxTextSizes.Caption
                                            )
                                        } else {
                                            Text(
                                                text = stringResource(R.string.settings_saf_read_only_access),
                                                color = EinkMutedText,
                                                fontFamily = GoogleSansFlex,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = BooxTextSizes.Caption
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // Card 2: Reading App Folders
                    if (classified.readingAppFolders.isNotEmpty()) {
                        BrutalistSectionCard(
                            title = stringResource(R.string.settings_saf_app_folders_title),
                            iconRes = R.drawable.nav_cover,
                            modifier = Modifier.testTag(UiTestTags.SETTINGS_FOLDER_ACCESS_APP_CARD)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_saf_app_folders_desc),
                                color = EinkBlack,
                                fontSize = BooxTextSizes.Body,
                                lineHeight = 21.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(EinkWhite)
                                    .padding(14.dp)
                            )

                            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

                            classified.readingAppFolders.forEachIndexed { index, entry ->
                                if (index > 0) {
                                    HorizontalDivider(thickness = 1.dp, color = EinkBlack)
                                }
                                FolderAccessItemRow(
                                    displayLabel = entry.folder.displayLabel,
                                    removeButtonText = removeButtonText,
                                    removeButtonTag = UiTestTags.settingsSafRemoveFolder(entry.folder.treeDocId),
                                    buttonMinWidth = actionButtonWidth,
                                    stackButtonAtBottom = stackRowActions,
                                    onRemove = { callbacks.onRemoveSafFolder(entry.folder.uri) },
                                    subtitleContent = {
                                        Box(
                                            modifier = Modifier
                                                .border(1.dp, EinkBlack, RectangleShape)
                                                .background(EinkWhite)
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    R.string.settings_saf_used_by,
                                                    entry.appNames.joinToString(", ").uppercase(Locale.US)
                                                ),
                                                color = EinkBlack,
                                                fontFamily = GoogleSansFlex,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = BooxTextSizes.Caption,
                                                letterSpacing = 0.5.sp
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderAccessItemRow(
    displayLabel: String,
    removeButtonText: String,
    removeButtonTag: String,
    buttonMinWidth: Dp,
    stackButtonAtBottom: Boolean,
    onRemove: () -> Unit,
    subtitleContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val infoBlock: @Composable (Modifier) -> Unit = { blockModifier ->
        Row(
            modifier = blockModifier.height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(EinkBlack)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = displayLabel,
                    color = EinkBlack,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.BodySecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                subtitleContent()
            }
        }
    }

    if (stackButtonAtBottom) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .background(EinkWhite)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            infoBlock(Modifier.fillMaxWidth())
            SettingsRowFixedButton(
                text = removeButtonText,
                isInverted = false,
                modifier = Modifier.testTag(removeButtonTag),
                minWidth = buttonMinWidth,
                fullWidth = true,
                onClick = onRemove
            )
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .background(EinkWhite)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            infoBlock(Modifier.weight(1f))
            SettingsRowFixedButton(
                text = removeButtonText,
                isInverted = false,
                modifier = Modifier.testTag(removeButtonTag),
                minWidth = buttonMinWidth,
                onClick = onRemove
            )
        }
    }
}
