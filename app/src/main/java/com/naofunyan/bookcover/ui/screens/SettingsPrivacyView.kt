package com.naofunyan.bookcover.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.preferences.ExcludedFoldersQuery
import com.naofunyan.bookcover.preferences.HiddenBookBehavior
import com.naofunyan.bookcover.preferences.HiddenBooksQuery
import com.naofunyan.bookcover.preferences.HiddenBooksSortOrder
import com.naofunyan.bookcover.preferences.IgnoredFormatGroup
import com.naofunyan.bookcover.preferences.PrivacyExclusionMatcher
import java.util.Locale
import kotlin.math.roundToInt
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.components.ChevronStepIcon
import com.naofunyan.bookcover.ui.components.ChevronUpDownIcon
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.BrutalistActionButton
import com.naofunyan.bookcover.ui.theme.BrutalistCloseButton
import com.naofunyan.bookcover.ui.theme.BrutalistPrimaryButton
import com.naofunyan.bookcover.ui.theme.BrutalistSectionCard
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkDarkGray
import com.naofunyan.bookcover.ui.theme.EinkLightGray
import com.naofunyan.bookcover.ui.theme.EinkMutedText
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex

private enum class PrivacyTargetsSubView {
    ROOT,
    EXCLUDED_FOLDERS,
    HIDDEN_BOOKS
}

@Composable
internal fun SettingsPrivacyView(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    onBack: () -> Unit,
    sideButtonScrollEvent: SideButtonScrollEvent? = null
) {
    val scrollState = rememberScrollState()
    var activeSubView by remember { mutableStateOf(PrivacyTargetsSubView.ROOT) }
    var lastHandledScrollId by remember { mutableStateOf(sideButtonScrollEvent?.id) }
    val exclusions = state.renderConfig.privacyExclusions

    val internalShortLabel = stringResource(R.string.storage_internal_short)
    val internalFullLabel = stringResource(R.string.storage_internal_full)
    val sdCardTemplate = stringResource(R.string.storage_sd_card, "%s")
    val formatFolderLabel: (String) -> String = remember(internalShortLabel, internalFullLabel, sdCardTemplate) {
        { path ->
            PrivacyExclusionMatcher.formatFolderDisplayLabel(
                canonicalPath = path,
                internalShortLabel = internalShortLabel,
                internalFullLabel = internalFullLabel,
                sdCardFormatter = { volume -> String.format(sdCardTemplate, volume) }
            )
        }
    }

    LaunchedEffect(sideButtonScrollEvent?.id, activeSubView) {
        val event = sideButtonScrollEvent ?: return@LaunchedEffect
        if (event.id == lastHandledScrollId) return@LaunchedEffect
        lastHandledScrollId = event.id
        if (activeSubView == PrivacyTargetsSubView.ROOT) {
            scrollState.jumpPage(event.direction)
        }
    }

    BackHandler(enabled = activeSubView != PrivacyTargetsSubView.ROOT) {
        activeSubView = PrivacyTargetsSubView.ROOT
    }

    when (activeSubView) {
        PrivacyTargetsSubView.ROOT -> {
            Box(
                modifier = Modifier
                    .testTag(UiTestTags.SETTINGS_PRIVACY_EXCLUSIONS_VIEW)
                    .fillMaxSize()
                    .background(EinkWhite)
            ) {
                // Tap-swallowing sibling scrim behind the content so descendant semantics stay unmerged.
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
                        title = stringResource(R.string.settings_privacy_exclusions_title),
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
                        val cardInnerWidthDp = (maxWidth.coerceAtMost(860.dp) - 64.dp).coerceAtLeast(160.dp)
                        val openLabel = stringResource(R.string.common_open)
                        val actionButtonWidth = rememberUnifiedSettingsButtonWidth(
                            buttons = listOf(
                                openLabel to true
                            )
                        )

                        Column(
                            modifier = Modifier
                                .widthIn(max = 860.dp)
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            // Card 1: Privacy Mode
                            BrutalistSectionCard(
                                title = stringResource(R.string.settings_privacy_section_privacy_mode),
                                iconRes = R.drawable.ic_visibility_off
                            ) {
                                SettingsToggleRow(
                                    title = stringResource(R.string.settings_privacy_hide_reading_banner_title),
                                    description = stringResource(R.string.settings_privacy_hide_reading_banner_desc),
                                    checked = state.hideReadingBannerInPrivacyMode,
                                    onCheckedChange = callbacks.onToggleHideReadingBannerInPrivacyMode,
                                    buttonWidth = actionButtonWidth,
                                    stackCompact = stackRowActions,
                                    modifier = Modifier.testTag(UiTestTags.SETTINGS_PRIVACY_HIDE_READING_BANNER_ROW)
                                )
                            }

                            // Card 2: Exclusion Rules (Behavior + Format)
                            BrutalistSectionCard(
                                title = stringResource(R.string.settings_privacy_section_rules),
                                iconRes = R.drawable.ic_rule
                            ) {
                                // Row 1: When a Book Is Excluded (compact dropdown)
                                ExcludedBehaviorDropdownRow(
                                    selectedBehavior = exclusions.hiddenBookBehavior,
                                    stackButtonAtBottom = stackRowActions,
                                    maxMenuWidthDp = cardInnerWidthDp,
                                    onSelectBehavior = callbacks.onHiddenBookBehaviorChange
                                )

                                HorizontalDivider(thickness = 2.dp, color = EinkBlack)

                                // Row 2: Exclude by Format
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.settings_privacy_formats_title),
                                            color = EinkBlack,
                                            fontFamily = GoogleSansFlex,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = BooxTextSizes.Title
                                        )
                                        Text(
                                            text = stringResource(R.string.settings_privacy_formats_desc),
                                            color = EinkBlack,
                                            fontFamily = GoogleSansFlex,
                                            fontSize = BooxTextSizes.Body,
                                            lineHeight = 21.sp
                                        )
                                    }

                                    val formatItems = listOf(
                                        IgnoredFormatGroup.PDF to R.string.settings_privacy_format_pdf,
                                        IgnoredFormatGroup.CBZ_ZIP to R.string.settings_privacy_format_cbz_zip,
                                        IgnoredFormatGroup.EPUB to R.string.settings_privacy_format_epub,
                                        IgnoredFormatGroup.MOBI to R.string.settings_privacy_format_mobi,
                                        IgnoredFormatGroup.AZW to R.string.settings_privacy_format_azw
                                    )
                                    @Suppress("UnusedBoxWithConstraintsScope")
                                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                        val useFiveColumns = maxWidth >= 520.dp
                                        if (useFiveColumns) {
                                            FormatToggleTrackRow(
                                                items = formatItems,
                                                ignoredFormats = exclusions.ignoredFormats,
                                                onToggle = callbacks.onToggleIgnoredFormat
                                            )
                                        } else {
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                FormatToggleTrackRow(
                                                    items = formatItems.take(3),
                                                    ignoredFormats = exclusions.ignoredFormats,
                                                    onToggle = callbacks.onToggleIgnoredFormat
                                                )
                                                FormatToggleTrackRow(
                                                    items = formatItems.drop(3),
                                                    ignoredFormats = exclusions.ignoredFormats,
                                                    onToggle = callbacks.onToggleIgnoredFormat
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Card 3: Folders & Books navigation rows
                            BrutalistSectionCard(
                                title = stringResource(R.string.settings_privacy_section_targets),
                                iconRes = R.drawable.ic_rule_folder
                            ) {
                                val foldersDesc = if (exclusions.ignoredFolders.isEmpty()) {
                                    stringResource(R.string.settings_privacy_folders_row_desc_empty)
                                } else {
                                    stringResource(
                                        R.string.settings_privacy_folders_row_desc_count,
                                        exclusions.ignoredFolders.size
                                    )
                                }
                                SettingsActionRow(
                                    title = stringResource(R.string.settings_privacy_folders_title),
                                    description = foldersDesc,
                                    buttonText = openLabel,
                                    buttonInverted = false,
                                    trailingIconRes = R.drawable.ic_arrow_forward,
                                    buttonMinWidth = actionButtonWidth,
                                    stackButtonAtBottom = stackRowActions,
                                    modifier = Modifier.testTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_ROW),
                                    onButtonClick = {
                                        activeSubView = PrivacyTargetsSubView.EXCLUDED_FOLDERS
                                    }
                                )

                                HorizontalDivider(thickness = 2.dp, color = EinkBlack)

                                val booksDesc = if (exclusions.hiddenBooks.isEmpty()) {
                                    stringResource(R.string.settings_privacy_books_row_desc_empty)
                                } else {
                                    stringResource(
                                        R.string.settings_privacy_books_row_desc_count,
                                        exclusions.hiddenBooks.size
                                    )
                                }
                                SettingsActionRow(
                                    title = stringResource(R.string.settings_privacy_books_title),
                                    description = booksDesc,
                                    buttonText = openLabel,
                                    buttonInverted = false,
                                    trailingIconRes = R.drawable.ic_arrow_forward,
                                    buttonMinWidth = actionButtonWidth,
                                    stackButtonAtBottom = stackRowActions,
                                    modifier = Modifier.testTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_ROW),
                                    onButtonClick = {
                                        activeSubView = PrivacyTargetsSubView.HIDDEN_BOOKS
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        PrivacyTargetsSubView.EXCLUDED_FOLDERS -> SettingsExcludedFoldersView(
            state = state,
            callbacks = callbacks,
            formatFolderLabel = formatFolderLabel,
            onBack = { activeSubView = PrivacyTargetsSubView.ROOT },
            sideButtonScrollEvent = sideButtonScrollEvent
        )

        PrivacyTargetsSubView.HIDDEN_BOOKS -> SettingsHiddenBooksView(
            state = state,
            callbacks = callbacks,
            onBack = { activeSubView = PrivacyTargetsSubView.ROOT },
            sideButtonScrollEvent = sideButtonScrollEvent
        )
    }
}

@Composable
private fun SettingsExcludedFoldersView(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    formatFolderLabel: (String) -> String,
    onBack: () -> Unit,
    sideButtonScrollEvent: SideButtonScrollEvent? = null
) {
    val scrollState = rememberScrollState()
    var lastHandledScrollId by remember { mutableStateOf(sideButtonScrollEvent?.id) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var sortOrder by remember(state.excludedFoldersSortOrder) { mutableStateOf(state.excludedFoldersSortOrder) }
    var currentPage by rememberSaveable { mutableIntStateOf(0) }
    var showRemoveAllConfirm by remember { mutableStateOf(false) }
    var isSearchFocused by remember { mutableStateOf(false) }
    val contentTopInRootPx = remember { FloatArray(1) }
    val searchBarTopInScrollPx = remember { IntArray(1) }
    val exclusions = state.renderConfig.privacyExclusions
    val activeBook = (state.bookResult as? BookQueryResult.Success)?.book
    val configuration = LocalConfiguration.current
    val currentLocale = remember(configuration) {
        configuration.locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
    }
    val showSearchAndSort = exclusions.ignoredFolders.size > ExcludedFoldersQuery.DEFAULT_PAGE_SIZE
    val isSearchActive = showSearchAndSort && searchQuery.isNotBlank()
    val filteredFolders = remember(
        exclusions.ignoredFolders,
        searchQuery,
        sortOrder,
        formatFolderLabel,
        currentLocale,
        showSearchAndSort
    ) {
        ExcludedFoldersQuery.filterAndSort(
            folders = exclusions.ignoredFolders,
            query = if (showSearchAndSort) searchQuery else "",
            sortOrder = sortOrder,
            formatLabel = formatFolderLabel,
            locale = currentLocale
        )
    }
    val paginated = remember(filteredFolders, currentPage) {
        ExcludedFoldersQuery.paginate(filteredFolders, currentPage)
    }

    LaunchedEffect(showSearchAndSort) {
        if (!showSearchAndSort) {
            searchQuery = ""
        }
    }

    LaunchedEffect(searchQuery, sortOrder) {
        currentPage = 0
    }

    LaunchedEffect(paginated.currentPage) {
        if (currentPage != paginated.currentPage) {
            currentPage = paginated.currentPage
        }
    }

    LaunchedEffect(exclusions.ignoredFolders.size) {
        if (exclusions.ignoredFolders.size < 2) {
            showRemoveAllConfirm = false
        }
    }

    LaunchedEffect(Unit) {
        callbacks.onPruneMissingHiddenBooks()
    }

    DisposableEffect(Unit) {
        onDispose {
            callbacks.onDismissPrunedHiddenBooksNotice()
        }
    }

    LaunchedEffect(sideButtonScrollEvent?.id) {
        val event = sideButtonScrollEvent ?: return@LaunchedEffect
        if (event.id != lastHandledScrollId) {
            lastHandledScrollId = event.id
            if (paginated.totalPages > 1) {
                if (event.direction > 0 && paginated.currentPage < paginated.totalPages - 1) {
                    currentPage = paginated.currentPage + 1
                } else if (event.direction < 0 && paginated.currentPage > 0) {
                    currentPage = paginated.currentPage - 1
                } else {
                    scrollState.jumpPage(event.direction)
                }
            } else {
                scrollState.jumpPage(event.direction)
            }
        }
    }

    BackHandler(enabled = showRemoveAllConfirm) {
        showRemoveAllConfirm = false
    }

    Box(
        modifier = Modifier
            .testTag(UiTestTags.SETTINGS_PRIVACY_FOLDERS_VIEW)
            .fillMaxSize()
            .background(EinkWhite)
    ) {
        // Tap-swallowing sibling scrim behind the content so descendant semantics stay unmerged.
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
                title = stringResource(R.string.settings_privacy_folders_title),
                onBack = onBack
            )

            @Suppress("UnusedBoxWithConstraintsScope")
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(scrollState),
                contentAlignment = Alignment.TopCenter
            ) {
                val stackRowActions = maxWidth < 460.dp
                val density = LocalDensity.current
                val searchTopPaddingPx = with(density) { 12.dp.roundToPx() }
                LaunchedEffect(isSearchFocused, scrollState.viewportSize, scrollState.maxValue, searchQuery) {
                    if (isSearchFocused) {
                        withFrameNanos { }
                        val targetY = (searchBarTopInScrollPx[0] - searchTopPaddingPx).coerceAtLeast(0)
                        if (scrollState.value < targetY) {
                            scrollState.scrollTo(targetY.coerceAtMost(scrollState.maxValue))
                        }
                    }
                }
                val contentInnerWidthDp = (maxWidth.coerceAtMost(860.dp) - 32.dp).coerceAtLeast(160.dp)
                val addFolderLabel = stringResource(R.string.settings_privacy_folders_add)
                val ignoreLabel = stringResource(R.string.settings_privacy_folders_ignore_current)
                val removeLabel = stringResource(R.string.common_remove)
                val removeAllLabel = stringResource(R.string.settings_privacy_folders_remove_all)
                val rootWarningText = stringResource(R.string.settings_privacy_folders_root_warning)
                val showRemoveAll = exclusions.ignoredFolders.size >= 2 && !isSearchActive
                val stackHeaderActions = if (showRemoveAll) maxWidth < 520.dp else stackRowActions
                val secondaryButtonWidth = rememberUnifiedSettingsButtonWidth(
                    buttons = listOf(
                        ignoreLabel to false,
                        removeLabel to false
                    )
                )
                val addButtonWidth = rememberUnifiedSettingsButtonWidth(
                    buttons = listOf(addFolderLabel to false)
                )
                val removeAllButtonWidth = rememberUnifiedSettingsButtonWidth(
                    buttons = listOf(removeAllLabel to false)
                )
                var stablePageCardHeightPx by remember(stackRowActions, density) { mutableIntStateOf(0) }
                LaunchedEffect(paginated.totalPages > 1) {
                    if (paginated.totalPages <= 1) {
                        stablePageCardHeightPx = 0
                    }
                }
                val cardMinHeight = if (paginated.totalPages > 1 && stablePageCardHeightPx > 0) {
                    with(density) { stablePageCardHeightPx.toDp() }
                } else {
                    Dp.Unspecified
                }

                val currentFolder = activeBook?.let {
                    PrivacyExclusionMatcher.extractParentFolderPath(it.nativeAbsolutePath)
                }
                val isCurrentFolderIgnored = currentFolder != null && exclusions.ignoredFolders.any { folder ->
                    PrivacyExclusionMatcher.isPathInsideFolder(activeBook.nativeAbsolutePath, folder)
                }

                Column(
                    modifier = Modifier
                        .widthIn(max = 860.dp)
                        .fillMaxWidth()
                        .onGloballyPositioned { contentTopInRootPx[0] = it.positionInRoot().y }
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    if (currentFolder != null && !isCurrentFolderIgnored) {
                        val isRootFolder = PrivacyExclusionMatcher.isTopLevelOrRootFolder(currentFolder)
                        val currentBookPrefix = stringResource(R.string.settings_privacy_folders_current_book_prefix)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ExclusionSectionEyebrow(
                                text = stringResource(R.string.settings_privacy_books_current_label)
                            )
                            BrutalistShadowBox(
                                modifier = Modifier.fillMaxWidth(),
                                shadowOffset = 3.dp
                            ) {
                                val infoBlock: @Composable (Modifier) -> Unit = { mod ->
                                    Column(
                                        modifier = mod,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = formatFolderLabel(currentFolder),
                                            color = EinkBlack,
                                            fontFamily = GoogleSansFlex,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = BooxTextSizes.Title,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildAnnotatedString {
                                                withStyle(
                                                    SpanStyle(
                                                        color = EinkMutedText,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                ) {
                                                    append(currentBookPrefix)
                                                    append(" ")
                                                }
                                                withStyle(
                                                    SpanStyle(
                                                        color = EinkBlack,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                ) {
                                                    append(activeBook.title)
                                                }
                                            },
                                            fontFamily = GoogleSansFlex,
                                            fontSize = BooxTextSizes.Body,
                                            lineHeight = 21.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (isRootFolder) {
                                            Spacer(modifier = Modifier.height(2.dp))
                                            RootFolderWarningBadge(text = rootWarningText)
                                        }
                                    }
                                }

                                val cardModifier = Modifier
                                    .fillMaxWidth()
                                    .background(EinkWhite)
                                    .border(2.dp, EinkBlack, RectangleShape)
                                    .padding(16.dp)

                                if (stackRowActions) {
                                    Column(
                                        modifier = cardModifier,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        infoBlock(Modifier.fillMaxWidth())
                                        SettingsRowFixedButton(
                                            text = ignoreLabel,
                                            isInverted = false,
                                            fullWidth = true,
                                            modifier = Modifier.testTag(
                                                UiTestTags.SETTINGS_PRIVACY_IGNORE_CURRENT_FOLDER_BUTTON
                                            ),
                                            onClick = { callbacks.onAddIgnoredFolder(currentFolder) }
                                        )
                                    }
                                } else {
                                    Row(
                                        modifier = cardModifier,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        infoBlock(Modifier.weight(1f))
                                        SettingsRowFixedButton(
                                            text = ignoreLabel,
                                            isInverted = false,
                                            minWidth = secondaryButtonWidth,
                                            modifier = Modifier.testTag(
                                                UiTestTags.SETTINGS_PRIVACY_IGNORE_CURRENT_FOLDER_BUTTON
                                            ),
                                            onClick = { callbacks.onAddIgnoredFolder(currentFolder) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val listHeaderText = stringResource(
                            R.string.settings_privacy_folders_list_header,
                            filteredFolders.size
                        )
                        val headerCopyBlock: @Composable (Modifier) -> Unit = { mod ->
                            Column(
                                modifier = mod,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ExclusionSectionEyebrow(text = listHeaderText)
                                Text(
                                    text = stringResource(R.string.settings_privacy_folders_desc),
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = BooxTextSizes.Body,
                                    lineHeight = 21.sp
                                )
                            }
                        }
                        if (stackHeaderActions) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                headerCopyBlock(Modifier.fillMaxWidth())
                                if (showRemoveAll) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            SettingsRowFixedButton(
                                                text = removeAllLabel,
                                                isInverted = false,
                                                fullWidth = true,
                                                modifier = Modifier.testTag(
                                                    UiTestTags.SETTINGS_PRIVACY_FOLDERS_REMOVE_ALL_BUTTON
                                                ),
                                                onClick = { showRemoveAllConfirm = true }
                                            )
                                        }
                                        Box(modifier = Modifier.weight(1f)) {
                                            SettingsRowFixedButton(
                                                text = addFolderLabel,
                                                isInverted = true,
                                                fullWidth = true,
                                                modifier = Modifier.testTag(
                                                    UiTestTags.SETTINGS_PRIVACY_ADD_FOLDER_BUTTON
                                                ),
                                                onClick = callbacks.onPickIgnoredFolder
                                            )
                                        }
                                    }
                                } else {
                                    SettingsRowFixedButton(
                                        text = addFolderLabel,
                                        isInverted = true,
                                        fullWidth = true,
                                        modifier = Modifier.testTag(UiTestTags.SETTINGS_PRIVACY_ADD_FOLDER_BUTTON),
                                        onClick = callbacks.onPickIgnoredFolder
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                headerCopyBlock(Modifier.weight(1f))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (showRemoveAll) {
                                        SettingsRowFixedButton(
                                            text = removeAllLabel,
                                            isInverted = false,
                                            minWidth = removeAllButtonWidth,
                                            modifier = Modifier.testTag(
                                                UiTestTags.SETTINGS_PRIVACY_FOLDERS_REMOVE_ALL_BUTTON
                                            ),
                                            onClick = { showRemoveAllConfirm = true }
                                        )
                                    }
                                    SettingsRowFixedButton(
                                        text = addFolderLabel,
                                        isInverted = true,
                                        minWidth = addButtonWidth,
                                        modifier = Modifier.testTag(UiTestTags.SETTINGS_PRIVACY_ADD_FOLDER_BUTTON),
                                        onClick = callbacks.onPickIgnoredFolder
                                    )
                                }
                            }
                        }

                        if (showSearchAndSort) {
                            ExclusionSearchAndSortBar(
                                query = searchQuery,
                                sortOrder = sortOrder,
                                stackControls = stackRowActions,
                                maxRowWidthDp = contentInnerWidthDp,
                                placeholderRes = R.string.settings_privacy_folders_search_placeholder,
                                sortA11yRes = R.string.settings_privacy_folders_sort_a11y,
                                sortAzMenuLabelRes = R.string.settings_privacy_folders_sort_az,
                                sortZaMenuLabelRes = R.string.settings_privacy_folders_sort_za,
                                searchInputTag = UiTestTags.SETTINGS_PRIVACY_FOLDERS_SEARCH_INPUT,
                                searchClearTag = UiTestTags.SETTINGS_PRIVACY_FOLDERS_SEARCH_CLEAR,
                                sortTriggerTag = UiTestTags.SETTINGS_PRIVACY_FOLDERS_SORT_TRIGGER,
                                sortNewestTag = UiTestTags.SETTINGS_PRIVACY_FOLDERS_SORT_NEWEST,
                                sortOldestTag = UiTestTags.SETTINGS_PRIVACY_FOLDERS_SORT_OLDEST,
                                sortAscTag = UiTestTags.SETTINGS_PRIVACY_FOLDERS_SORT_TITLE_ASC,
                                sortDescTag = UiTestTags.SETTINGS_PRIVACY_FOLDERS_SORT_TITLE_DESC,
                                onQueryChange = { searchQuery = it },
                                onSelectSortOrder = { order ->
                                    sortOrder = order
                                    callbacks.onExcludedFoldersSortOrderChange(order)
                                },
                                onSearchFocusChanged = { isSearchFocused = it },
                                modifier = Modifier.onGloballyPositioned { coords ->
                                    searchBarTopInScrollPx[0] = (coords.positionInRoot().y - contentTopInRootPx[0])
                                        .roundToInt()
                                        .coerceAtLeast(0)
                                }
                            )
                        }

                        when {
                            exclusions.ignoredFolders.isEmpty() -> {
                                DashedEmptyStateBox(
                                    iconRes = R.drawable.ic_folder_limited,
                                    title = stringResource(R.string.settings_privacy_folders_empty),
                                    subtitle = stringResource(R.string.settings_privacy_folders_empty_subtitle)
                                )
                            }
                            filteredFolders.isEmpty() -> {
                                val clearSearchLabel = stringResource(R.string.settings_privacy_books_search_clear_cta)
                                DashedEmptyStateBox(
                                    iconRes = R.drawable.ic_search,
                                    title = stringResource(R.string.settings_privacy_folders_search_empty_title),
                                    subtitle = stringResource(
                                        R.string.settings_privacy_folders_search_empty_subtitle,
                                        searchQuery.trim()
                                    ),
                                    action = {
                                        SettingsRowFixedButton(
                                            text = clearSearchLabel,
                                            isInverted = false,
                                            modifier = Modifier.testTag(
                                                UiTestTags.SETTINGS_PRIVACY_FOLDERS_CLEAR_SEARCH_BUTTON
                                            ),
                                            onClick = { searchQuery = "" }
                                        )
                                    }
                                )
                            }
                            else -> {
                                ExclusionSavedListCard(
                                    minHeight = cardMinHeight,
                                    onMeasuredHeightPx = { measuredHeight ->
                                        if (paginated.totalPages > 1 &&
                                            paginated.pageItems.size == ExcludedFoldersQuery.DEFAULT_PAGE_SIZE &&
                                            measuredHeight > stablePageCardHeightPx
                                        ) {
                                            stablePageCardHeightPx = measuredHeight
                                        }
                                    }
                                ) {
                                    paginated.pageItems.forEachIndexed { index, folderPath ->
                                        if (index > 0) {
                                            HorizontalDivider(thickness = 2.dp, color = EinkBlack)
                                        }
                                        ExclusionSavedItemRow(
                                            label = formatFolderLabel(folderPath),
                                            showRootWarning = PrivacyExclusionMatcher.isTopLevelOrRootFolder(
                                                folderPath
                                            ),
                                            rootWarningText = rootWarningText,
                                            buttonText = removeLabel,
                                            buttonMinWidth = secondaryButtonWidth,
                                            stackButtonAtBottom = stackRowActions,
                                            onButtonClick = { callbacks.onRemoveIgnoredFolder(folderPath) }
                                        )
                                    }
                                    if (paginated.totalPages > 1 &&
                                        paginated.pageItems.size < ExcludedFoldersQuery.DEFAULT_PAGE_SIZE
                                    ) {
                                        HorizontalDivider(thickness = 2.dp, color = EinkBlack)
                                    }
                                }

                                if (paginated.totalPages > 1) {
                                    ExclusionPaginationBar(
                                        currentPage = paginated.currentPage,
                                        totalPages = paginated.totalPages,
                                        compact = stackRowActions,
                                        prevTag = UiTestTags.SETTINGS_PRIVACY_FOLDERS_PAGE_PREV,
                                        nextTag = UiTestTags.SETTINGS_PRIVACY_FOLDERS_PAGE_NEXT,
                                        indicatorTag = UiTestTags.SETTINGS_PRIVACY_FOLDERS_PAGE_INDICATOR,
                                        onPrev = {
                                            currentPage = (paginated.currentPage - 1).coerceAtLeast(0)
                                        },
                                        onNext = {
                                            currentPage = (paginated.currentPage + 1)
                                                .coerceAtMost(paginated.totalPages - 1)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showRemoveAllConfirm) {
            BrutalistExclusionConfirmDialog(
                dialogTag = UiTestTags.SETTINGS_PRIVACY_FOLDERS_REMOVE_ALL_DIALOG,
                confirmTag = UiTestTags.SETTINGS_PRIVACY_FOLDERS_REMOVE_ALL_CONFIRM,
                cancelTag = UiTestTags.SETTINGS_PRIVACY_FOLDERS_REMOVE_ALL_CANCEL,
                title = stringResource(R.string.settings_privacy_folders_remove_all_dialog_title),
                body = stringResource(
                    R.string.settings_privacy_folders_remove_all_dialog_body,
                    exclusions.ignoredFolders.size
                ),
                confirmLabel = stringResource(R.string.settings_privacy_folders_remove_all),
                onDismiss = { showRemoveAllConfirm = false },
                onConfirm = {
                    showRemoveAllConfirm = false
                    callbacks.onRemoveAllIgnoredFolders()
                }
            )
        }
    }
}

@Composable
private fun SettingsHiddenBooksView(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    onBack: () -> Unit,
    sideButtonScrollEvent: SideButtonScrollEvent? = null
) {
    val scrollState = rememberScrollState()
    var lastHandledScrollId by remember { mutableStateOf(sideButtonScrollEvent?.id) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var sortOrder by remember(state.hiddenBooksSortOrder) { mutableStateOf(state.hiddenBooksSortOrder) }
    var currentPage by rememberSaveable { mutableIntStateOf(0) }
    var showUnhideAllConfirm by remember { mutableStateOf(false) }
    var isSearchFocused by remember { mutableStateOf(false) }
    val contentTopInRootPx = remember { FloatArray(1) }
    val searchBarTopInScrollPx = remember { IntArray(1) }
    val exclusions = state.renderConfig.privacyExclusions
    val activeBook = (state.bookResult as? BookQueryResult.Success)?.book
    val configuration = LocalConfiguration.current
    val currentLocale = remember(configuration) {
        configuration.locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
    }
    val filteredBooks = remember(exclusions.hiddenBooks, searchQuery, sortOrder, currentLocale) {
        HiddenBooksQuery.filterAndSort(
            entries = exclusions.hiddenBooks,
            query = searchQuery,
            sortOrder = sortOrder,
            locale = currentLocale
        )
    }
    val paginated = remember(filteredBooks, currentPage) {
        HiddenBooksQuery.paginate(filteredBooks, currentPage)
    }
    val isSearchActive = searchQuery.isNotBlank() && exclusions.hiddenBooks.isNotEmpty()

    LaunchedEffect(searchQuery, sortOrder) {
        currentPage = 0
    }

    LaunchedEffect(paginated.currentPage) {
        if (currentPage != paginated.currentPage) {
            currentPage = paginated.currentPage
        }
    }

    LaunchedEffect(exclusions.hiddenBooks.size) {
        if (exclusions.hiddenBooks.size < 2) {
            showUnhideAllConfirm = false
        }
    }

    LaunchedEffect(exclusions.hiddenBooks.isEmpty()) {
        if (exclusions.hiddenBooks.isEmpty()) {
            searchQuery = ""
        }
    }

    LaunchedEffect(Unit) {
        callbacks.onPruneMissingHiddenBooks()
    }

    DisposableEffect(Unit) {
        onDispose {
            callbacks.onDismissPrunedHiddenBooksNotice()
        }
    }

    LaunchedEffect(sideButtonScrollEvent?.id) {
        val event = sideButtonScrollEvent ?: return@LaunchedEffect
        if (event.id != lastHandledScrollId) {
            lastHandledScrollId = event.id
            if (paginated.totalPages > 1) {
                if (event.direction > 0 && paginated.currentPage < paginated.totalPages - 1) {
                    currentPage = paginated.currentPage + 1
                } else if (event.direction < 0 && paginated.currentPage > 0) {
                    currentPage = paginated.currentPage - 1
                } else {
                    scrollState.jumpPage(event.direction)
                }
            } else {
                scrollState.jumpPage(event.direction)
            }
        }
    }

    BackHandler(enabled = showUnhideAllConfirm) {
        showUnhideAllConfirm = false
    }

    Box(
        modifier = Modifier
            .testTag(UiTestTags.SETTINGS_PRIVACY_BOOKS_VIEW)
            .fillMaxSize()
            .background(EinkWhite)
    ) {
        // Tap-swallowing sibling scrim behind the content so descendant semantics stay unmerged.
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
                title = stringResource(R.string.settings_privacy_books_title),
                onBack = onBack
            )

            @Suppress("UnusedBoxWithConstraintsScope")
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(scrollState),
                contentAlignment = Alignment.TopCenter
            ) {
                val stackRowActions = maxWidth < 460.dp
                val density = LocalDensity.current
                val searchTopPaddingPx = with(density) { 12.dp.roundToPx() }
                LaunchedEffect(isSearchFocused, scrollState.viewportSize, scrollState.maxValue, searchQuery) {
                    if (isSearchFocused) {
                        withFrameNanos { }
                        val targetY = (searchBarTopInScrollPx[0] - searchTopPaddingPx).coerceAtLeast(0)
                        if (scrollState.value < targetY) {
                            scrollState.scrollTo(targetY.coerceAtMost(scrollState.maxValue))
                        }
                    }
                }
                val contentInnerWidthDp = (maxWidth.coerceAtMost(860.dp) - 32.dp).coerceAtLeast(160.dp)
                val addBookLabel = stringResource(R.string.settings_privacy_books_add)
                val hideLabel = stringResource(R.string.settings_privacy_books_hide_current)
                val unhideLabel = stringResource(R.string.settings_privacy_books_unhide)
                val unhideAllLabel = stringResource(R.string.settings_privacy_books_unhide_all)
                val showUnhideAll = exclusions.hiddenBooks.size >= 2 && !isSearchActive
                val stackHeaderActions = if (showUnhideAll) maxWidth < 520.dp else stackRowActions
                val actionButtonWidth = rememberUnifiedSettingsButtonWidth(
                    buttons = listOf(
                        hideLabel to false,
                        unhideLabel to false
                    )
                )
                val addButtonWidth = rememberUnifiedSettingsButtonWidth(
                    buttons = listOf(addBookLabel to false)
                )
                val unhideAllButtonWidth = rememberUnifiedSettingsButtonWidth(
                    buttons = listOf(unhideAllLabel to false)
                )
                var stablePageCardHeightPx by remember(stackRowActions, density) { mutableIntStateOf(0) }
                LaunchedEffect(paginated.totalPages > 1) {
                    if (paginated.totalPages <= 1) {
                        stablePageCardHeightPx = 0
                    }
                }
                val cardMinHeight = if (paginated.totalPages > 1 && stablePageCardHeightPx > 0) {
                    with(density) { stablePageCardHeightPx.toDp() }
                } else {
                    Dp.Unspecified
                }

                val isCurrentBookHidden = activeBook != null &&
                    exclusions.hiddenBooks.any { PrivacyExclusionMatcher.matchesHiddenBook(activeBook, it) }

                Column(
                    modifier = Modifier
                        .widthIn(max = 860.dp)
                        .fillMaxWidth()
                        .onGloballyPositioned { contentTopInRootPx[0] = it.positionInRoot().y }
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    if (state.prunedHiddenBookTitles.isNotEmpty()) {
                        PrunedHiddenBooksBanner(
                            titles = state.prunedHiddenBookTitles,
                            stackButtonAtBottom = stackRowActions,
                            onDismiss = callbacks.onDismissPrunedHiddenBooksNotice
                        )
                    }

                    if (activeBook != null && !isCurrentBookHidden) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ExclusionSectionEyebrow(
                                text = stringResource(R.string.settings_privacy_books_current_label)
                            )
                            BrutalistShadowBox(
                                modifier = Modifier.fillMaxWidth(),
                                shadowOffset = 3.dp
                            ) {
                                val infoBlock: @Composable (Modifier) -> Unit = { mod ->
                                    Column(
                                        modifier = mod,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = activeBook.title,
                                            color = EinkBlack,
                                            fontFamily = GoogleSansFlex,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = BooxTextSizes.Title,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (activeBook.authors.isNotBlank()) {
                                            Text(
                                                text = activeBook.authors,
                                                color = EinkMutedText,
                                                fontFamily = GoogleSansFlex,
                                                fontSize = BooxTextSizes.Body,
                                                lineHeight = 21.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                val cardModifier = Modifier
                                    .fillMaxWidth()
                                    .background(EinkWhite)
                                    .border(2.dp, EinkBlack, RectangleShape)
                                    .padding(16.dp)

                                if (stackRowActions) {
                                    Column(
                                        modifier = cardModifier,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        infoBlock(Modifier.fillMaxWidth())
                                        SettingsRowFixedButton(
                                            text = hideLabel,
                                            isInverted = false,
                                            fullWidth = true,
                                            modifier = Modifier.testTag(
                                                UiTestTags.SETTINGS_PRIVACY_HIDE_CURRENT_BOOK_BUTTON
                                            ),
                                            onClick = {
                                                callbacks.onHideBook(
                                                    activeBook.uuid,
                                                    activeBook.title,
                                                    activeBook.nativeAbsolutePath
                                                )
                                            }
                                        )
                                    }
                                } else {
                                    Row(
                                        modifier = cardModifier,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        infoBlock(Modifier.weight(1f))
                                        SettingsRowFixedButton(
                                            text = hideLabel,
                                            isInverted = false,
                                            minWidth = actionButtonWidth,
                                            modifier = Modifier.testTag(
                                                UiTestTags.SETTINGS_PRIVACY_HIDE_CURRENT_BOOK_BUTTON
                                            ),
                                            onClick = {
                                                callbacks.onHideBook(
                                                    activeBook.uuid,
                                                    activeBook.title,
                                                    activeBook.nativeAbsolutePath
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val listHeaderText = stringResource(
                            R.string.settings_privacy_books_list_header,
                            filteredBooks.size
                        )
                        val headerCopyBlock: @Composable (Modifier) -> Unit = { mod ->
                            Column(
                                modifier = mod,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ExclusionSectionEyebrow(text = listHeaderText)
                                Text(
                                    text = stringResource(R.string.settings_privacy_books_desc),
                                    color = EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = BooxTextSizes.Body,
                                    lineHeight = 21.sp
                                )
                            }
                        }
                        if (stackHeaderActions) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                headerCopyBlock(Modifier.fillMaxWidth())
                                if (showUnhideAll) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            SettingsRowFixedButton(
                                                text = unhideAllLabel,
                                                isInverted = false,
                                                fullWidth = true,
                                                modifier = Modifier.testTag(
                                                    UiTestTags.SETTINGS_PRIVACY_BOOKS_UNHIDE_ALL_BUTTON
                                                ),
                                                onClick = { showUnhideAllConfirm = true }
                                            )
                                        }
                                        Box(modifier = Modifier.weight(1f)) {
                                            SettingsRowFixedButton(
                                                text = addBookLabel,
                                                isInverted = true,
                                                fullWidth = true,
                                                modifier = Modifier.testTag(UiTestTags.SETTINGS_PRIVACY_ADD_BOOK_BUTTON),
                                                onClick = callbacks.onPickHiddenBook
                                            )
                                        }
                                    }
                                } else {
                                    SettingsRowFixedButton(
                                        text = addBookLabel,
                                        isInverted = true,
                                        fullWidth = true,
                                        modifier = Modifier.testTag(UiTestTags.SETTINGS_PRIVACY_ADD_BOOK_BUTTON),
                                        onClick = callbacks.onPickHiddenBook
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                headerCopyBlock(Modifier.weight(1f))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (showUnhideAll) {
                                        SettingsRowFixedButton(
                                            text = unhideAllLabel,
                                            isInverted = false,
                                            minWidth = unhideAllButtonWidth,
                                            modifier = Modifier.testTag(
                                                UiTestTags.SETTINGS_PRIVACY_BOOKS_UNHIDE_ALL_BUTTON
                                            ),
                                            onClick = { showUnhideAllConfirm = true }
                                        )
                                    }
                                    SettingsRowFixedButton(
                                        text = addBookLabel,
                                        isInverted = true,
                                        minWidth = addButtonWidth,
                                        modifier = Modifier.testTag(UiTestTags.SETTINGS_PRIVACY_ADD_BOOK_BUTTON),
                                        onClick = callbacks.onPickHiddenBook
                                    )
                                }
                            }
                        }

                        if (exclusions.hiddenBooks.isNotEmpty()) {
                            ExclusionSearchAndSortBar(
                                query = searchQuery,
                                sortOrder = sortOrder,
                                stackControls = stackRowActions,
                                maxRowWidthDp = contentInnerWidthDp,
                                placeholderRes = R.string.settings_privacy_books_search_placeholder,
                                sortA11yRes = R.string.settings_privacy_books_sort_a11y,
                                sortAzMenuLabelRes = R.string.settings_privacy_books_sort_az,
                                sortZaMenuLabelRes = R.string.settings_privacy_books_sort_za,
                                searchInputTag = UiTestTags.SETTINGS_PRIVACY_BOOKS_SEARCH_INPUT,
                                searchClearTag = UiTestTags.SETTINGS_PRIVACY_BOOKS_SEARCH_CLEAR,
                                sortTriggerTag = UiTestTags.SETTINGS_PRIVACY_BOOKS_SORT_TRIGGER,
                                sortNewestTag = UiTestTags.SETTINGS_PRIVACY_BOOKS_SORT_NEWEST,
                                sortOldestTag = UiTestTags.SETTINGS_PRIVACY_BOOKS_SORT_OLDEST,
                                sortAscTag = UiTestTags.SETTINGS_PRIVACY_BOOKS_SORT_TITLE_ASC,
                                sortDescTag = UiTestTags.SETTINGS_PRIVACY_BOOKS_SORT_TITLE_DESC,
                                onQueryChange = { searchQuery = it },
                                onSelectSortOrder = { order ->
                                    sortOrder = order
                                    callbacks.onHiddenBooksSortOrderChange(order)
                                },
                                onSearchFocusChanged = { isSearchFocused = it },
                                modifier = Modifier.onGloballyPositioned { coords ->
                                    searchBarTopInScrollPx[0] = (coords.positionInRoot().y - contentTopInRootPx[0])
                                        .roundToInt()
                                        .coerceAtLeast(0)
                                }
                            )
                        }

                        when {
                            exclusions.hiddenBooks.isEmpty() -> {
                                DashedEmptyStateBox(
                                    iconRes = R.drawable.ic_book_hide,
                                    title = stringResource(R.string.settings_privacy_books_empty),
                                    subtitle = stringResource(R.string.settings_privacy_books_empty_subtitle)
                                )
                            }
                            filteredBooks.isEmpty() -> {
                                val clearSearchLabel = stringResource(R.string.settings_privacy_books_search_clear_cta)
                                DashedEmptyStateBox(
                                    iconRes = R.drawable.ic_search,
                                    title = stringResource(R.string.settings_privacy_books_search_empty_title),
                                    subtitle = stringResource(
                                        R.string.settings_privacy_books_search_empty_subtitle,
                                        searchQuery.trim()
                                    ),
                                    action = {
                                        SettingsRowFixedButton(
                                            text = clearSearchLabel,
                                            isInverted = false,
                                            modifier = Modifier.testTag(
                                                UiTestTags.SETTINGS_PRIVACY_BOOKS_CLEAR_SEARCH_BUTTON
                                            ),
                                            onClick = { searchQuery = "" }
                                        )
                                    }
                                )
                            }
                            else -> {
                                ExclusionSavedListCard(
                                    minHeight = cardMinHeight,
                                    onMeasuredHeightPx = { measuredHeight ->
                                        if (paginated.totalPages > 1 &&
                                            paginated.pageItems.size == HiddenBooksQuery.DEFAULT_PAGE_SIZE &&
                                            measuredHeight > stablePageCardHeightPx
                                        ) {
                                            stablePageCardHeightPx = measuredHeight
                                        }
                                    }
                                ) {
                                    paginated.pageItems.forEachIndexed { index, entry ->
                                        if (index > 0) {
                                            HorizontalDivider(thickness = 2.dp, color = EinkBlack)
                                        }
                                        ExclusionSavedItemRow(
                                            label = entry.title,
                                            showRootWarning = false,
                                            rootWarningText = "",
                                            buttonText = unhideLabel,
                                            buttonMinWidth = actionButtonWidth,
                                            stackButtonAtBottom = stackRowActions,
                                            onButtonClick = {
                                                callbacks.onUnhideBook(entry.uuid, entry.normalizedPath)
                                            }
                                        )
                                    }
                                    if (paginated.totalPages > 1 &&
                                        paginated.pageItems.size < HiddenBooksQuery.DEFAULT_PAGE_SIZE
                                    ) {
                                        HorizontalDivider(thickness = 2.dp, color = EinkBlack)
                                    }
                                }

                                if (paginated.totalPages > 1) {
                                    ExclusionPaginationBar(
                                        currentPage = paginated.currentPage,
                                        totalPages = paginated.totalPages,
                                        compact = stackRowActions,
                                        prevTag = UiTestTags.SETTINGS_PRIVACY_BOOKS_PAGE_PREV,
                                        nextTag = UiTestTags.SETTINGS_PRIVACY_BOOKS_PAGE_NEXT,
                                        indicatorTag = UiTestTags.SETTINGS_PRIVACY_BOOKS_PAGE_INDICATOR,
                                        onPrev = {
                                            currentPage = (paginated.currentPage - 1).coerceAtLeast(0)
                                        },
                                        onNext = {
                                            currentPage = (paginated.currentPage + 1)
                                                .coerceAtMost(paginated.totalPages - 1)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showUnhideAllConfirm) {
            BrutalistExclusionConfirmDialog(
                dialogTag = UiTestTags.SETTINGS_PRIVACY_BOOKS_UNHIDE_ALL_DIALOG,
                confirmTag = UiTestTags.SETTINGS_PRIVACY_BOOKS_UNHIDE_ALL_CONFIRM,
                cancelTag = UiTestTags.SETTINGS_PRIVACY_BOOKS_UNHIDE_ALL_CANCEL,
                title = stringResource(R.string.settings_privacy_books_unhide_all_dialog_title),
                body = stringResource(
                    R.string.settings_privacy_books_unhide_all_dialog_body,
                    exclusions.hiddenBooks.size
                ),
                confirmLabel = stringResource(R.string.settings_privacy_books_unhide_all),
                onDismiss = { showUnhideAllConfirm = false },
                onConfirm = {
                    showUnhideAllConfirm = false
                    callbacks.onUnhideAllBooks()
                }
            )
        }
    }
}

@Composable
private fun FormatToggleTrackRow(
    items: List<Pair<IgnoredFormatGroup, Int>>,
    ignoredFormats: Set<IgnoredFormatGroup>,
    onToggle: (IgnoredFormatGroup) -> Unit
) {
    BrutalistConnectedTrack(modifier = Modifier.fillMaxWidth()) {
        items.forEachIndexed { index, (group, labelRes) ->
            val isSelected = group in ignoredFormats
            if (index > 0) {
                val prevSelected = items[index - 1].first in ignoredFormats
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(if (prevSelected && isSelected) EinkWhite else EinkBlack)
                )
            }
            BrutalistSegmentItem(
                text = stringResource(labelRes),
                isSelected = isSelected,
                onClick = { onToggle(group) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("${UiTestTags.SETTINGS_PRIVACY_FORMAT_PREFIX}${group.name}")
            )
        }
    }
}

@Composable
private fun ExcludedBehaviorDropdownRow(
    selectedBehavior: HiddenBookBehavior,
    stackButtonAtBottom: Boolean,
    maxMenuWidthDp: Dp,
    onSelectBehavior: (HiddenBookBehavior) -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

    val descriptionRes = if (selectedBehavior == HiddenBookBehavior.PRIVACY_COVER) {
        R.string.settings_privacy_behavior_desc_privacy_cover
    } else {
        R.string.settings_privacy_behavior_desc_keep_previous
    }

    val rowModifier = Modifier
        .fillMaxWidth()
        .clickable { showMenu = !showMenu }
        .padding(14.dp)

    if (stackButtonAtBottom) {
        Column(
            modifier = rowModifier,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_privacy_behavior_title),
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Title
                )
                Text(
                    text = stringResource(descriptionRes),
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontSize = BooxTextSizes.Body,
                    lineHeight = 21.sp,
                    minLines = 2
                )
            }
            ExcludedBehaviorTriggerWithPopup(
                selectedBehavior = selectedBehavior,
                showMenu = showMenu,
                fullWidth = true,
                maxMenuWidthDp = maxMenuWidthDp,
                onToggleMenu = { showMenu = !showMenu },
                onDismissMenu = { showMenu = false },
                onSelectBehavior = onSelectBehavior
            )
        }
    } else {
        Row(
            modifier = rowModifier,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_privacy_behavior_title),
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Title
                )
                Text(
                    text = stringResource(descriptionRes),
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontSize = BooxTextSizes.Body,
                    lineHeight = 21.sp,
                    minLines = 2
                )
            }
            ExcludedBehaviorTriggerWithPopup(
                selectedBehavior = selectedBehavior,
                showMenu = showMenu,
                fullWidth = false,
                maxMenuWidthDp = maxMenuWidthDp,
                onToggleMenu = { showMenu = !showMenu },
                onDismissMenu = { showMenu = false },
                onSelectBehavior = onSelectBehavior
            )
        }
    }
}

@Composable
private fun ExcludedBehaviorTriggerWithPopup(
    selectedBehavior: HiddenBookBehavior,
    showMenu: Boolean,
    fullWidth: Boolean,
    maxMenuWidthDp: Dp,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onSelectBehavior: (HiddenBookBehavior) -> Unit
) {
    var triggerWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val gapPx = with(density) { 4.dp.roundToPx() }
    val marginPx = with(density) { 8.dp.roundToPx() }
    val localizedContext = LocalContext.current
    val localizedConfig = LocalConfiguration.current
    val optionTextStyle = remember {
        TextStyle(
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.BodySecondary,
            letterSpacing = 0.4.sp
        )
    }
    val triggerTextStyle = remember {
        TextStyle(
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Control,
            letterSpacing = 0.4.sp
        )
    }
    val behaviorOptions = listOf(
        Triple(
            HiddenBookBehavior.PRIVACY_COVER,
            R.string.settings_privacy_behavior_privacy_cover,
            UiTestTags.SETTINGS_PRIVACY_BEHAVIOR_PRIVACY_COVER
        ),
        Triple(
            HiddenBookBehavior.KEEP_PREVIOUS_COVER,
            R.string.settings_privacy_behavior_keep_previous,
            UiTestTags.SETTINGS_PRIVACY_BEHAVIOR_KEEP_PREVIOUS
        )
    )
    val optionLabels = behaviorOptions.map { stringResource(it.second) }
    val widestLabelPx = optionLabels
        .map { rememberTextWidthPx(text = it, style = optionTextStyle) }
        .maxOrNull() ?: 0
    val widestLabelDp = with(density) { widestLabelPx.toDp() }
    val widestTriggerLabelPx = optionLabels
        .map { rememberTextWidthPx(text = it, style = triggerTextStyle) }
        .maxOrNull() ?: 0
    val widestTriggerLabelDp = with(density) { widestTriggerLabelPx.toDp() }
    val requiredTriggerWidthDp = (widestTriggerLabelDp + 44.dp).coerceAtLeast(116.dp)
    val triggerWidthDp = requiredTriggerWidthDp.coerceAtMost(maxMenuWidthDp)
    val requiredMenuInnerWidthDp = (widestLabelDp + 60.dp).coerceAtLeast(triggerWidthDp)
    val menuInnerWidthDp = if (fullWidth && triggerWidthPx > 0) {
        with(density) { triggerWidthPx.toDp() }
    } else {
        requiredMenuInnerWidthDp.coerceAtMost(maxMenuWidthDp)
    }

    val triggerLabelRes = if (selectedBehavior == HiddenBookBehavior.PRIVACY_COVER) {
        R.string.settings_privacy_behavior_privacy_cover
    } else {
        R.string.settings_privacy_behavior_keep_previous
    }

    val dropdownPositionProvider = remember(gapPx, marginPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val spaceBelow = windowSize.height - anchorBounds.bottom - gapPx - marginPx
                val spaceAbove = anchorBounds.top - gapPx - marginPx
                val y = if (spaceBelow >= popupContentSize.height || spaceBelow >= spaceAbove) {
                    (anchorBounds.bottom + gapPx)
                        .coerceAtMost((windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx))
                } else {
                    (anchorBounds.top - popupContentSize.height - gapPx).coerceAtLeast(marginPx)
                }
                val x = (anchorBounds.right - popupContentSize.width)
                    .coerceIn(marginPx, (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx))
                return IntOffset(x, y)
            }
        }
    }

    Box(modifier = if (fullWidth) Modifier.fillMaxWidth() else Modifier) {
        BrutalistShadowBox(
            modifier = if (fullWidth) Modifier.fillMaxWidth() else Modifier,
            shadowOffset = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .testTag(UiTestTags.SETTINGS_PRIVACY_BEHAVIOR_TRIGGER)
                    .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier.width(triggerWidthDp))
                    .defaultMinSize(minHeight = 42.dp)
                    .onSizeChanged { triggerWidthPx = it.width }
                    .background(EinkWhite, RectangleShape)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .clickable(onClick = onToggleMenu)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(triggerLabelRes),
                    color = EinkBlack,
                    style = triggerTextStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
                ChevronUpDownIcon(
                    pointingDown = !showMenu,
                    tint = EinkBlack,
                    size = 11.dp
                )
            }
        }

        if (showMenu) {
            Popup(
                popupPositionProvider = dropdownPositionProvider,
                onDismissRequest = onDismissMenu,
                properties = PopupProperties(focusable = true)
            ) {
                CompositionLocalProvider(
                    LocalDensity provides density,
                    LocalContext provides localizedContext,
                    LocalConfiguration provides localizedConfig
                ) {
                    BrutalistShadowBox(
                        modifier = Modifier.width(menuInnerWidthDp + 2.dp),
                        shadowOffset = 2.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState())
                                .border(2.dp, EinkBlack, RectangleShape)
                                .background(EinkWhite)
                        ) {
                            behaviorOptions.forEachIndexed { idx, (behavior, _, optionTag) ->
                                if (idx > 0) {
                                    HorizontalDivider(thickness = 2.dp, color = EinkBlack)
                                }
                                val isSelected = behavior == selectedBehavior
                                val rowBg = if (isSelected) EinkBlack else EinkWhite
                                val rowFg = if (isSelected) EinkWhite else EinkBlack
                                Row(
                                    modifier = Modifier
                                        .testTag(optionTag)
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 44.dp)
                                        .background(rowBg)
                                        .clickable {
                                            onSelectBehavior(behavior)
                                            onDismissMenu()
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = optionLabels[idx],
                                        color = rowFg,
                                        style = optionTextStyle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isSelected) {
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_check),
                                            contentDescription = null,
                                            tint = rowFg,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrunedHiddenBooksBanner(
    titles: List<String>,
    stackButtonAtBottom: Boolean,
    onDismiss: () -> Unit
) {
    val titleText = if (titles.size == 1) {
        stringResource(R.string.settings_privacy_books_pruned_title_single)
    } else {
        stringResource(R.string.settings_privacy_books_pruned_title_multi, titles.size)
    }
    val bodyText = if (titles.size == 1) {
        stringResource(R.string.settings_privacy_books_pruned_body_single, titles.first())
    } else {
        val summary = if (titles.size <= 3) {
            titles.joinToString(", ")
        } else {
            titles.take(3).joinToString(", ") + ", …"
        }
        stringResource(R.string.settings_privacy_books_pruned_body_multi, summary)
    }
    val dismissLabel = stringResource(R.string.settings_privacy_books_pruned_dismiss)
    val dismissButtonWidth = rememberUnifiedSettingsButtonWidth(
        buttons = listOf(dismissLabel to false)
    )

    val textBlock: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_warning_outline),
                    contentDescription = null,
                    tint = EinkBlack,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = titleText,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = BooxTextSizes.Title
                )
            }
            Text(
                text = bodyText,
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Medium,
                fontSize = BooxTextSizes.Body,
                lineHeight = 21.sp
            )
        }
    }

    BrutalistShadowBox(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(UiTestTags.SETTINGS_PRIVACY_PRUNED_BOOKS_BANNER),
        shadowOffset = 3.dp
    ) {
        val containerModifier = Modifier
            .fillMaxWidth()
            .background(EinkWhite)
            .border(2.dp, EinkBlack, RectangleShape)
            .padding(14.dp)

        if (stackButtonAtBottom) {
            Column(
                modifier = containerModifier,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                textBlock(Modifier.fillMaxWidth())
                SettingsRowFixedButton(
                    text = dismissLabel,
                    isInverted = false,
                    fullWidth = true,
                    modifier = Modifier.testTag(UiTestTags.SETTINGS_PRIVACY_PRUNED_BOOKS_DISMISS_BUTTON),
                    onClick = onDismiss
                )
            }
        } else {
            Row(
                modifier = containerModifier,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                textBlock(Modifier.weight(1f))
                SettingsRowFixedButton(
                    text = dismissLabel,
                    isInverted = false,
                    minWidth = dismissButtonWidth,
                    modifier = Modifier.testTag(UiTestTags.SETTINGS_PRIVACY_PRUNED_BOOKS_DISMISS_BUTTON),
                    onClick = onDismiss
                )
            }
        }
    }
}

@Composable
private fun ExclusionSectionEyebrow(text: String) {
    Text(
        text = text,
        color = EinkBlack,
        fontFamily = GoogleSansFlex,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        letterSpacing = 0.8.sp
    )
}

@Composable
private fun RootFolderWarningBadge(text: String) {
    Row(
        modifier = Modifier
            .border(1.5.dp, EinkBlack, RectangleShape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_warning_outline),
            contentDescription = null,
            tint = EinkBlack,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = text,
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Caption
        )
    }
}

@Composable
private fun ExclusionSearchAndSortBar(
    query: String,
    sortOrder: HiddenBooksSortOrder,
    stackControls: Boolean,
    maxRowWidthDp: Dp,
    placeholderRes: Int,
    sortA11yRes: Int,
    sortAzMenuLabelRes: Int,
    sortZaMenuLabelRes: Int,
    searchInputTag: String,
    searchClearTag: String,
    sortTriggerTag: String,
    sortNewestTag: String,
    sortOldestTag: String,
    sortAscTag: String,
    sortDescTag: String,
    onQueryChange: (String) -> Unit,
    onSelectSortOrder: (HiddenBooksSortOrder) -> Unit,
    onSearchFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (stackControls) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ExclusionSearchField(
                query = query,
                placeholderRes = placeholderRes,
                searchInputTag = searchInputTag,
                searchClearTag = searchClearTag,
                onQueryChange = onQueryChange,
                onFocusChanged = onSearchFocusChanged,
                modifier = Modifier.fillMaxWidth()
            )
            ExclusionSortDropdown(
                selectedOrder = sortOrder,
                fullWidth = true,
                maxRowWidthDp = maxRowWidthDp,
                sortA11yRes = sortA11yRes,
                sortAzMenuLabelRes = sortAzMenuLabelRes,
                sortZaMenuLabelRes = sortZaMenuLabelRes,
                sortTriggerTag = sortTriggerTag,
                sortNewestTag = sortNewestTag,
                sortOldestTag = sortOldestTag,
                sortAscTag = sortAscTag,
                sortDescTag = sortDescTag,
                onSelectOrder = onSelectSortOrder
            )
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ExclusionSearchField(
                query = query,
                placeholderRes = placeholderRes,
                searchInputTag = searchInputTag,
                searchClearTag = searchClearTag,
                onQueryChange = onQueryChange,
                onFocusChanged = onSearchFocusChanged,
                modifier = Modifier.weight(1f)
            )
            ExclusionSortDropdown(
                selectedOrder = sortOrder,
                fullWidth = false,
                maxRowWidthDp = maxRowWidthDp,
                sortA11yRes = sortA11yRes,
                sortAzMenuLabelRes = sortAzMenuLabelRes,
                sortZaMenuLabelRes = sortZaMenuLabelRes,
                sortTriggerTag = sortTriggerTag,
                sortNewestTag = sortNewestTag,
                sortOldestTag = sortOldestTag,
                sortAscTag = sortAscTag,
                sortDescTag = sortDescTag,
                onSelectOrder = onSelectSortOrder
            )
        }
    }
}

@Composable
private fun ExclusionSearchField(
    query: String,
    placeholderRes: Int,
    searchInputTag: String,
    searchClearTag: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onFocusChanged: (Boolean) -> Unit = {}
) {
    val focusManager = LocalFocusManager.current
    val placeholderText = stringResource(placeholderRes)
    val clearCd = stringResource(R.string.settings_privacy_books_search_clear_cd)
    val inputTextStyle = remember {
        TextStyle(
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Medium,
            fontSize = BooxTextSizes.Body
        )
    }

    BrutalistShadowBox(
        modifier = modifier,
        shadowOffset = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 44.dp)
                .background(EinkWhite, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
                .padding(start = 12.dp, end = if (query.isNotEmpty()) 4.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_search),
                contentDescription = null,
                tint = EinkBlack,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = inputTextStyle,
                cursorBrush = SolidColor(EinkBlack),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 44.dp)
                    .onFocusChanged { onFocusChanged(it.isFocused) }
                    .testTag(searchInputTag),
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = placeholderText,
                                color = EinkMutedText,
                                fontFamily = GoogleSansFlex,
                                fontWeight = FontWeight.Medium,
                                fontSize = BooxTextSizes.Body,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                }
            )
            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .testTag(searchClearTag)
                        .clickable(
                            role = Role.Button,
                            onClick = { onQueryChange("") }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = clearCd,
                        tint = EinkBlack,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

private data class ExclusionSortOption(
    val order: HiddenBooksSortOrder,
    val shortLabelRes: Int,
    val menuLabelRes: Int,
    val testTag: String
)

@Composable
private fun ExclusionSortDropdown(
    selectedOrder: HiddenBooksSortOrder,
    fullWidth: Boolean,
    maxRowWidthDp: Dp,
    sortA11yRes: Int,
    sortAzMenuLabelRes: Int,
    sortZaMenuLabelRes: Int,
    sortTriggerTag: String,
    sortNewestTag: String,
    sortOldestTag: String,
    sortAscTag: String,
    sortDescTag: String,
    onSelectOrder: (HiddenBooksSortOrder) -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    var triggerWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val gapPx = with(density) { 4.dp.roundToPx() }
    val marginPx = with(density) { 8.dp.roundToPx() }
    val localizedContext = LocalContext.current
    val localizedConfig = LocalConfiguration.current

    val optionTextStyle = remember {
        TextStyle(
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.BodySecondary,
            letterSpacing = 0.4.sp
        )
    }
    val triggerTextStyle = remember {
        TextStyle(
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.Control,
            letterSpacing = 0.4.sp
        )
    }
    val options = remember(
        sortAzMenuLabelRes,
        sortZaMenuLabelRes,
        sortNewestTag,
        sortOldestTag,
        sortAscTag,
        sortDescTag
    ) {
        listOf(
            ExclusionSortOption(
                order = HiddenBooksSortOrder.NEWEST,
                shortLabelRes = R.string.settings_privacy_books_sort_newest,
                menuLabelRes = R.string.settings_privacy_books_sort_newest,
                testTag = sortNewestTag
            ),
            ExclusionSortOption(
                order = HiddenBooksSortOrder.OLDEST,
                shortLabelRes = R.string.settings_privacy_books_sort_oldest,
                menuLabelRes = R.string.settings_privacy_books_sort_oldest,
                testTag = sortOldestTag
            ),
            ExclusionSortOption(
                order = HiddenBooksSortOrder.TITLE_ASC,
                shortLabelRes = R.string.settings_privacy_books_sort_az_short,
                menuLabelRes = sortAzMenuLabelRes,
                testTag = sortAscTag
            ),
            ExclusionSortOption(
                order = HiddenBooksSortOrder.TITLE_DESC,
                shortLabelRes = R.string.settings_privacy_books_sort_za_short,
                menuLabelRes = sortZaMenuLabelRes,
                testTag = sortDescTag
            )
        )
    }

    val shortLabels = options.map { stringResource(it.shortLabelRes) }
    val menuLabels = options.map { stringResource(it.menuLabelRes) }
    val selectedIndex = options.indexOfFirst { it.order == selectedOrder }.coerceAtLeast(0)
    val sortA11yText = stringResource(sortA11yRes, menuLabels[selectedIndex])

    val widestShortPx = shortLabels
        .map { rememberTextWidthPx(text = it, style = triggerTextStyle) }
        .maxOrNull() ?: 0
    val widestShortDp = with(density) { widestShortPx.toDp() }
    val widestMenuPx = menuLabels
        .map { rememberTextWidthPx(text = it, style = optionTextStyle) }
        .maxOrNull() ?: 0
    val widestMenuDp = with(density) { widestMenuPx.toDp() }

    val triggerWidthDp = (widestShortDp + 64.dp)
        .coerceAtLeast(116.dp)
        .coerceAtMost((maxRowWidthDp * 0.45f).coerceAtLeast(120.dp))
    val requiredMenuInnerWidthDp = (widestMenuDp + 60.dp).coerceAtLeast(triggerWidthDp)
    val menuInnerWidthDp = if (fullWidth && triggerWidthPx > 0) {
        with(density) { triggerWidthPx.toDp() }
    } else {
        requiredMenuInnerWidthDp.coerceAtMost(maxRowWidthDp)
    }

    val dropdownPositionProvider = remember(gapPx, marginPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val spaceBelow = windowSize.height - anchorBounds.bottom - gapPx - marginPx
                val spaceAbove = anchorBounds.top - gapPx - marginPx
                val y = if (spaceBelow >= popupContentSize.height || spaceBelow >= spaceAbove) {
                    (anchorBounds.bottom + gapPx)
                        .coerceAtMost((windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx))
                } else {
                    (anchorBounds.top - popupContentSize.height - gapPx).coerceAtLeast(marginPx)
                }
                val x = (anchorBounds.right - popupContentSize.width)
                    .coerceIn(marginPx, (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx))
                return IntOffset(x, y)
            }
        }
    }

    Box(modifier = if (fullWidth) Modifier.fillMaxWidth() else Modifier) {
        BrutalistShadowBox(
            modifier = if (fullWidth) Modifier.fillMaxWidth() else Modifier,
            shadowOffset = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .testTag(sortTriggerTag)
                    .semantics { contentDescription = sortA11yText }
                    .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier.width(triggerWidthDp))
                    .defaultMinSize(minHeight = 44.dp)
                    .onSizeChanged { triggerWidthPx = it.width }
                    .background(EinkWhite, RectangleShape)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .clickable(onClick = { showMenu = !showMenu })
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_sort),
                    contentDescription = null,
                    tint = EinkBlack,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = shortLabels[selectedIndex],
                    color = EinkBlack,
                    style = triggerTextStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
                ChevronUpDownIcon(
                    pointingDown = !showMenu,
                    tint = EinkBlack,
                    size = 11.dp
                )
            }
        }

        if (showMenu) {
            Popup(
                popupPositionProvider = dropdownPositionProvider,
                onDismissRequest = { showMenu = false },
                properties = PopupProperties(focusable = true)
            ) {
                CompositionLocalProvider(
                    LocalDensity provides density,
                    LocalContext provides localizedContext,
                    LocalConfiguration provides localizedConfig
                ) {
                    BrutalistShadowBox(
                        modifier = Modifier.width(menuInnerWidthDp + 2.dp),
                        shadowOffset = 2.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState())
                                .border(2.dp, EinkBlack, RectangleShape)
                                .background(EinkWhite)
                        ) {
                            options.forEachIndexed { idx, option ->
                                if (idx > 0) {
                                    HorizontalDivider(thickness = 2.dp, color = EinkBlack)
                                }
                                val isSelected = option.order == selectedOrder
                                val rowBg = if (isSelected) EinkBlack else EinkWhite
                                val rowFg = if (isSelected) EinkWhite else EinkBlack
                                Row(
                                    modifier = Modifier
                                        .testTag(option.testTag)
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 44.dp)
                                        .background(rowBg)
                                        .clickable {
                                            onSelectOrder(option.order)
                                            showMenu = false
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = menuLabels[idx],
                                        color = rowFg,
                                        style = optionTextStyle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isSelected) {
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_check),
                                            contentDescription = null,
                                            tint = rowFg,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExclusionPaginationBar(
    currentPage: Int,
    totalPages: Int,
    compact: Boolean,
    prevTag: String,
    nextTag: String,
    indicatorTag: String,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    val prevEnabled = currentPage > 0
    val nextEnabled = currentPage < totalPages - 1
    val indicatorText = if (compact) {
        stringResource(R.string.settings_privacy_books_page_indicator_compact, currentPage + 1, totalPages)
    } else {
        stringResource(R.string.settings_privacy_books_page_indicator, currentPage + 1, totalPages)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        PaginationStepButton(
            text = stringResource(R.string.settings_privacy_books_page_prev),
            directionLeft = true,
            enabled = prevEnabled,
            modifier = Modifier.testTag(prevTag),
            onClick = onPrev
        )

        Text(
            text = indicatorText,
            color = EinkBlack,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = BooxTextSizes.BodySecondary,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .testTag(indicatorTag)
        )

        PaginationStepButton(
            text = stringResource(R.string.settings_privacy_books_page_next),
            directionLeft = false,
            enabled = nextEnabled,
            modifier = Modifier.testTag(nextTag),
            onClick = onNext
        )
    }
}

@Composable
private fun PaginationStepButton(
    text: String,
    directionLeft: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val containerColor = if (enabled) EinkWhite else EinkLightGray
    val contentColor = if (enabled) EinkBlack else EinkDarkGray
    val borderColor = if (enabled) EinkBlack else EinkDarkGray

    val buttonContent: @Composable () -> Unit = {
        Row(
            modifier = modifier
                .defaultMinSize(minWidth = 88.dp, minHeight = 44.dp)
                .background(containerColor, RectangleShape)
                .border(2.dp, borderColor, RectangleShape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (directionLeft) {
                ChevronStepIcon(directionLeft = true, tint = contentColor)
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Control,
                letterSpacing = 0.4.sp,
                maxLines = 1
            )
            if (!directionLeft) {
                Spacer(modifier = Modifier.width(6.dp))
                ChevronStepIcon(directionLeft = false, tint = contentColor)
            }
        }
    }

    if (enabled) {
        BrutalistShadowBox(shadowOffset = 2.dp) {
            buttonContent()
        }
    } else {
        Box(modifier = Modifier.padding(end = 2.dp, bottom = 2.dp)) {
            buttonContent()
        }
    }
}

@Composable
private fun BrutalistExclusionConfirmDialog(
    dialogTag: String,
    confirmTag: String,
    cancelTag: String,
    title: String,
    body: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    Box(
        modifier = Modifier
            .testTag(dialogTag)
            .fillMaxSize()
            .background(EinkBlack.copy(alpha = 0.35f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .background(EinkWhite)
                .border(2.dp, EinkBlack, RectangleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkWhite)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(10.dp))
                BrutalistCloseButton(onClick = onDismiss)
            }

            HorizontalDivider(thickness = 2.dp, color = EinkBlack)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = body,
                    color = EinkBlack,
                    fontFamily = GoogleSansFlex,
                    fontWeight = FontWeight.Medium,
                    fontSize = 17.sp,
                    lineHeight = 25.sp
                )
                BrutalistPrimaryButton(
                    text = confirmLabel,
                    onClick = onConfirm,
                    modifier = Modifier.testTag(confirmTag)
                )
                BrutalistActionButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(cancelTag)
                )
            }
        }
    }
}

@Composable
private fun DashedEmptyStateBox(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    action: (@Composable () -> Unit)? = null
) {
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(EinkWhite)
            .drawBehind {
                val strokePx = 2.dp.toPx()
                val halfStroke = strokePx / 2f
                drawRect(
                    color = EinkBlack,
                    topLeft = Offset(halfStroke, halfStroke),
                    size = Size(
                        width = (size.width - strokePx).coerceAtLeast(0f),
                        height = (size.height - strokePx).coerceAtLeast(0f)
                    ),
                    style = Stroke(
                        width = strokePx,
                        pathEffect = dashEffect
                    )
                )
            }
            .padding(horizontal = 24.dp, vertical = 36.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = EinkBlack,
                modifier = Modifier.size(38.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Title,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Medium,
                fontSize = BooxTextSizes.Body,
                lineHeight = 21.sp,
                textAlign = TextAlign.Center
            )
            if (action != null) {
                Spacer(modifier = Modifier.height(12.dp))
                action()
            }
        }
    }
}

@Composable
private fun ExclusionSavedListCard(
    minHeight: Dp = Dp.Unspecified,
    onMeasuredHeightPx: ((Int) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    BrutalistShadowBox(
        modifier = Modifier.fillMaxWidth(),
        shadowOffset = 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (minHeight != Dp.Unspecified) Modifier.heightIn(min = minHeight) else Modifier)
                .then(
                    if (onMeasuredHeightPx != null) {
                        Modifier.onSizeChanged { onMeasuredHeightPx(it.height) }
                    } else {
                        Modifier
                    }
                )
                .background(EinkWhite)
                .border(2.dp, EinkBlack, RectangleShape),
            content = content
        )
    }
}

@Composable
private fun ExclusionSavedItemRow(
    label: String,
    showRootWarning: Boolean,
    rootWarningText: String,
    buttonText: String,
    buttonMinWidth: Dp,
    stackButtonAtBottom: Boolean,
    onButtonClick: () -> Unit
) {
    val labelBlock: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                color = EinkBlack,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.BodySecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (showRootWarning) {
                RootFolderWarningBadge(text = rootWarningText)
            }
        }
    }

    if (stackButtonAtBottom) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            labelBlock(Modifier.fillMaxWidth())
            SettingsRowFixedButton(
                text = buttonText,
                isInverted = false,
                fullWidth = true,
                onClick = onButtonClick
            )
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            labelBlock(Modifier.weight(1f))
            SettingsRowFixedButton(
                text = buttonText,
                isInverted = false,
                minWidth = buttonMinWidth,
                onClick = onButtonClick
            )
        }
    }
}
