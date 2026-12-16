package com.naofunyan.bookcover.ui.screens

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.ui.UiTestTags
import com.naofunyan.bookcover.ui.components.ChevronUpDownIcon
import com.naofunyan.bookcover.ui.components.GlobeVectorIcon
import com.naofunyan.bookcover.ui.theme.BooxTextSizes
import com.naofunyan.bookcover.ui.theme.GoogleSansFlex
import com.naofunyan.bookcover.ui.theme.BrutalistCloseButton
import com.naofunyan.bookcover.ui.theme.BrutalistShadowBox
import com.naofunyan.bookcover.ui.theme.BooxUiScale
import com.naofunyan.bookcover.ui.theme.EinkBlack
import com.naofunyan.bookcover.ui.theme.EinkDarkGray
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.ui.theme.LocalBooxUiProfile

internal enum class OnboardingStage {
    ACCESS,
    LINK_BOOX,
    SYNC
}

enum class WallpaperSignalState {
    IDLE,
    DETECTED,
    NOT_DETECTED
}

internal fun resolveInitialOnboardingStage(
    hasPermission: Boolean,
    isPlayFlavor: Boolean,
    savedStageName: String?,
    savedLinkConfirmed: Boolean
): OnboardingStage {
    if (!hasPermission) return OnboardingStage.ACCESS
    return when (savedStageName) {
        OnboardingStage.SYNC.name -> {
            if (savedLinkConfirmed) OnboardingStage.SYNC else OnboardingStage.LINK_BOOX
        }
        OnboardingStage.LINK_BOOX.name -> OnboardingStage.LINK_BOOX
        OnboardingStage.ACCESS.name -> OnboardingStage.ACCESS
        else -> if (!isPlayFlavor) OnboardingStage.LINK_BOOX else OnboardingStage.ACCESS
    }
}

@Composable
fun OnboardingScreen(
    state: BookCoverUiState,
    callbacks: BookCoverCallbacks,
    isInitialCoverReady: Boolean,
    isGeneratingStarter: Boolean,
    starterError: String?,
    starterSyncedFromBook: Boolean = false,
    starterThumbnail: Bitmap? = null,
    wallpaperSignalState: WallpaperSignalState = WallpaperSignalState.IDLE,
    initialStageName: String? = null,
    initialLinkConfirmed: Boolean = false,
    onOnboardingProgressChanged: (stageName: String, linkConfirmed: Boolean) -> Unit = { _, _ -> },
    onRetryGenerateStarter: () -> Unit,
    onCloseOnboarding: () -> Unit,
    allowBackToCaller: Boolean = false
) {
    val isPlayFlavor = state.storageFlavor == "play"
    val isCoverReady = !state.isNotOwnerConflict && (isInitialCoverReady || state.fileExists)

    var currentStage by remember {
        mutableStateOf(
            resolveInitialOnboardingStage(
                hasPermission = state.hasPermission,
                isPlayFlavor = isPlayFlavor,
                savedStageName = initialStageName,
                savedLinkConfirmed = initialLinkConfirmed
            )
        )
    }
    var stage2Confirmed by remember {
        mutableStateOf(state.hasPermission && initialLinkConfirmed)
    }
    var hasOpenedBooxSettings by rememberSaveable { mutableStateOf(false) }
    var isLanguageMenuOpen by remember { mutableStateOf(false) }
    var isReadingAppsOpen by remember { mutableStateOf(false) }

    BackHandler(enabled = isReadingAppsOpen || isLanguageMenuOpen || allowBackToCaller) {
        if (isReadingAppsOpen) {
            isReadingAppsOpen = false
        } else if (isLanguageMenuOpen) {
            isLanguageMenuOpen = false
        } else if (allowBackToCaller) {
            onCloseOnboarding()
        }
    }

    fun updateOnboardingProgress(
        stage: OnboardingStage = currentStage,
        linkConfirmed: Boolean = stage2Confirmed
    ) {
        currentStage = stage
        stage2Confirmed = linkConfirmed
        onOnboardingProgressChanged(stage.name, linkConfirmed)
    }

    LaunchedEffect(wallpaperSignalState) {
        if (wallpaperSignalState == WallpaperSignalState.DETECTED) {
            updateOnboardingProgress(linkConfirmed = true)
        }
    }

    LaunchedEffect(state.hasPermission, isPlayFlavor) {
        if (!state.hasPermission) {
            updateOnboardingProgress(
                stage = OnboardingStage.ACCESS,
                linkConfirmed = false
            )
        } else if (!isPlayFlavor && currentStage == OnboardingStage.ACCESS) {
            updateOnboardingProgress(stage = OnboardingStage.LINK_BOOX)
        }
    }

    LaunchedEffect(
        currentStage,
        state.hasPermission,
        isCoverReady,
        state.isNotOwnerConflict,
        state.isRefreshing,
        state.bookResult,
        isGeneratingStarter,
        starterError
    ) {
        if (currentStage == OnboardingStage.LINK_BOOX &&
            state.hasPermission &&
            !isCoverReady &&
            !state.isNotOwnerConflict &&
            !state.isRefreshing &&
            state.bookResult != null &&
            !isGeneratingStarter &&
            starterError == null
        ) {
            onRetryGenerateStarter()
        }
    }

    val baseUiProfile = LocalBooxUiProfile.current

    @Suppress("UnusedBoxWithConstraintsScope")
    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(EinkWhite)) {
        val uiRules = BooxUiScale.resolveForEffectiveViewport(
            group = baseUiProfile.group,
            uiScale = baseUiProfile.uiScale,
            rawPortraitWidthDp = baseUiProfile.rawPortraitWidthDp,
            effectiveWidthDp = maxWidth.value,
            effectiveHeightDp = maxHeight.value
        )
        Scaffold(
            containerColor = EinkWhite,
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkWhite)
                        .statusBarsPadding()
                ) {
                    OnboardingHeader(
                        storageFlavor = state.storageFlavor,
                        selectedLanguageCode = state.selectedLanguageCode,
                        isLanguageMenuOpen = isLanguageMenuOpen,
                        onToggleLanguageMenu = { isLanguageMenuOpen = !isLanguageMenuOpen },
                        onSkip = onCloseOnboarding
                    )
                    HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)
                    OnboardingStepperBar(
                        activeStage = currentStage,
                        isAccessDone = state.hasPermission,
                        isLinkDone = stage2Confirmed,
                        onSelectStage = { target ->
                            updateOnboardingProgress(stage = target)
                        }
                    )
                }
            },
            bottomBar = {
                if (currentStage == OnboardingStage.ACCESS || currentStage == OnboardingStage.SYNC) {
                    val isSyncStage = currentStage == OnboardingStage.SYNC
                    val isCompactMobileBottom = !uiRules.isLandscape && uiRules.effectiveWidthDp < 480f
                    val bottomHorizontalPad = if (uiRules.isLandscape || uiRules.effectiveWidthDp >= 540f) 26.dp else 16.dp
                    val bottomVerticalPad = if (isCompactMobileBottom) 12.dp else 16.dp
                    val resolvedBottomWidth = uiRules.maxOnboardingWidthDp(
                        isAccessStage = !isSyncStage,
                        isSyncStage = isSyncStage,
                        isPlayFlavor = isPlayFlavor,
                        isLinkStage = false
                    ).dp
                    val bottomMaxWidth = if (!isSyncStage && uiRules.isStep1TwoColumn(isPlayFlavor)) {
                        resolvedBottomWidth.coerceAtMost(520.dp)
                    } else {
                        resolvedBottomWidth
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(EinkWhite)
                            .navigationBarsPadding(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = bottomHorizontalPad, vertical = bottomVerticalPad),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = bottomMaxWidth)
                            ) {
                                if (isSyncStage) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TactileActionButton(
                                            text = stringResource(R.string.onboarding_back_cta),
                                            onClick = { updateOnboardingProgress(stage = OnboardingStage.LINK_BOOX) },
                                            isInverted = false,
                                            modifier = Modifier
                                                .widthIn(min = if (isCompactMobileBottom) 88.dp else 108.dp)
                                                .defaultMinSize(minHeight = 52.dp)
                                        )
                                        TactilePrimaryButton(
                                            text = stringResource(R.string.onboarding_finish_cta),
                                            onClick = onCloseOnboarding,
                                            inverted = false,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                } else {
                                    when {
                                        !isPlayFlavor && state.hasPermission -> {
                                            TactilePrimaryButton(
                                                text = stringResource(R.string.onboarding_continue_step2_cta),
                                                onClick = { updateOnboardingProgress(stage = OnboardingStage.LINK_BOOX) },
                                                trailingIconRes = R.drawable.ic_arrow_forward,
                                                inverted = false
                                            )
                                        }

                                        !isPlayFlavor -> {
                                            TactilePrimaryButton(
                                                text = stringResource(R.string.banner_perm_direct_cta),
                                                onClick = callbacks.onRequestStoragePermission,
                                                modifier = Modifier.testTag(UiTestTags.ONBOARDING_GITHUB_PERMISSION_CTA),
                                                trailingIconRes = R.drawable.ic_arrow_forward,
                                                inverted = false
                                            )
                                        }

                                        state.grantedBookFolders.isNotEmpty() -> {
                                            TactilePrimaryButton(
                                                text = stringResource(R.string.onboarding_continue_step2_cta),
                                                onClick = { updateOnboardingProgress(stage = OnboardingStage.LINK_BOOX) },
                                                trailingIconRes = R.drawable.ic_arrow_forward,
                                                inverted = false
                                            )
                                        }

                                        else -> {
                                            TactilePrimaryButton(
                                                text = stringResource(R.string.onboarding_select_book_folder_cta),
                                                onClick = callbacks.onRequestStoragePermission,
                                                trailingIconRes = R.drawable.ic_arrow_forward,
                                                inverted = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            @Suppress("UnusedBoxWithConstraintsScope")
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(EinkWhite)
                    .padding(innerPadding)
            ) {
                val viewportHeight = maxHeight
                val isStep1TwoColumn = uiRules.isStep1TwoColumn(isPlayFlavor = isPlayFlavor)
                val isStep2TwoColumn = uiRules.isStep2TwoColumn()
                val isStep3TwoColumnGrid = uiRules.isStep3TwoColumnGrid()
                val isCompactMobile = maxWidth < 480.dp && !uiRules.isLandscape
                val centerVertically = (currentStage == OnboardingStage.ACCESS && isStep1TwoColumn) ||
                    (currentStage == OnboardingStage.LINK_BOOX && isStep2TwoColumn)
                val scrollState = rememberScrollState()
                LaunchedEffect(currentStage) {
                    scrollState.scrollTo(0)
                }
                val horizontalPad = if (uiRules.isLandscape || maxWidth >= 540.dp) 26.dp else 16.dp
                val verticalPad = when {
                    uiRules.isLandscape -> 24.dp
                    isCompactMobile -> 14.dp
                    else -> 18.dp
                }
                val maxContentWidth = uiRules.maxOnboardingWidthDp(
                    isAccessStage = currentStage == OnboardingStage.ACCESS,
                    isSyncStage = currentStage == OnboardingStage.SYNC,
                    isPlayFlavor = isPlayFlavor,
                    isLinkStage = currentStage == OnboardingStage.LINK_BOOX
                ).dp

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = horizontalPad, vertical = verticalPad)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = (viewportHeight - verticalPad * 2).coerceAtLeast(0.dp)),
                        contentAlignment = if (centerVertically) Alignment.Center else Alignment.TopCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = maxContentWidth)
                        ) {
                            when (currentStage) {
                                OnboardingStage.ACCESS -> {
                                    OnboardingStageAccess(
                                        isTwoColumn = isStep1TwoColumn,
                                        isPlayFlavor = isPlayFlavor,
                                        grantedFolders = state.grantedBookFolders,
                                        onRequestPermission = callbacks.onRequestStoragePermission,
                                        onRemoveFolder = { folder ->
                                            callbacks.onRemoveSafFolder(folder.uri)
                                        },
                                        isCompactMobile = isCompactMobile
                                    )
                                }

                                OnboardingStage.LINK_BOOX -> {
                                    OnboardingStageLinkBoox(
                                        hasStoragePermission = state.hasPermission,
                                        isCoverReady = isCoverReady,
                                        isNotOwnerConflict = state.isNotOwnerConflict,
                                        isGeneratingStarter = isGeneratingStarter,
                                        starterError = starterError,
                                        starterSyncedFromBook = starterSyncedFromBook,
                                        starterThumbnail = starterThumbnail,
                                        hasActiveBook = state.hasPermission && state.bookResult is BookQueryResult.Success,
                                        fileSizeBytes = state.fileSizeBytes,
                                        hasOpenedBooxSettings = hasOpenedBooxSettings,
                                        isLinkConfirmed = stage2Confirmed,
                                        wallpaperSignalState = wallpaperSignalState,
                                        onRetryGenerateStarter = onRetryGenerateStarter,
                                        onClearConflictingCover = callbacks.onClearConflictingCover,
                                        onGoToStep1 = {
                                            updateOnboardingProgress(stage = OnboardingStage.ACCESS)
                                        },
                                        onOpenBooxSettings = {
                                            hasOpenedBooxSettings = true
                                            callbacks.onOpenBooxScreensaverSettings()
                                        },
                                        onConfirmSelected = {
                                            updateOnboardingProgress(
                                                stage = OnboardingStage.SYNC,
                                                linkConfirmed = true
                                            )
                                        },
                                        isCompactMobile = isCompactMobile,
                                        isTwoColumn = isStep2TwoColumn
                                    )
                                }

                                OnboardingStage.SYNC -> {
                                    OnboardingStageSync(
                                        state = state,
                                        callbacks = callbacks,
                                        subtextMaxWidthDp = uiRules.step3SubtextMaxDp,
                                        onOpenReadingApps = { isReadingAppsOpen = true },
                                        isCompactMobile = isCompactMobile,
                                        isTwoColumnGrid = isStep3TwoColumnGrid
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isLanguageMenuOpen) {
            OnboardingLanguageOverlay(
                title = stringResource(R.string.settings_language_title),
                selectedCode = state.selectedLanguageCode,
                onDismiss = { isLanguageMenuOpen = false },
                onSelectLanguage = { code ->
                    callbacks.onSelectLanguage(code)
                    isLanguageMenuOpen = false
                }
            )
        }

        if (isReadingAppsOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(EinkWhite)
                    .statusBarsPadding()
            ) {
                SettingsReadingAppsView(
                    state = state,
                    callbacks = callbacks,
                    onBack = { isReadingAppsOpen = false }
                )
            }
        }
    }
}

@Composable
internal fun TactilePrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    inverted: Boolean = false,
    @DrawableRes trailingIconRes: Int? = null
) {
    val bg = when {
        !enabled -> EinkWhite
        inverted -> EinkWhite
        else -> EinkBlack
    }
    val fg = when {
        !enabled -> EinkDarkGray
        inverted -> EinkBlack
        else -> EinkWhite
    }
    val borderColor = if (enabled) EinkBlack else EinkDarkGray

    BrutalistShadowBox(
        modifier = modifier.fillMaxWidth(),
        shadowOffset = if (enabled) 3.dp else 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .background(bg, RectangleShape)
                .border(2.dp, borderColor, RectangleShape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = text,
                color = fg,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.BodySecondary,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (trailingIconRes != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    painter = painterResource(id = trailingIconRes),
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
internal fun TactileActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isInverted: Boolean = false,
    @DrawableRes trailingIconRes: Int? = null
) {
    val bg = if (isInverted) EinkBlack else EinkWhite
    val fg = if (isInverted) EinkWhite else EinkBlack

    BrutalistShadowBox(modifier = modifier, shadowOffset = 3.dp) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 44.dp)
                .background(bg, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = text,
                color = fg,
                fontFamily = GoogleSansFlex,
                fontWeight = FontWeight.Bold,
                fontSize = BooxTextSizes.Control,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (trailingIconRes != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    painter = painterResource(id = trailingIconRes),
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
internal fun OnboardingHeader(
    storageFlavor: String,
    selectedLanguageCode: String,
    isLanguageMenuOpen: Boolean,
    onToggleLanguageMenu: () -> Unit,
    onSkip: () -> Unit
) {
    val versionBadgeText = stringResource(
        when (storageFlavor.lowercase()) {
            "play" -> R.string.onboarding_setup_play
            "fdroid" -> R.string.onboarding_setup_fdroid
            else -> R.string.onboarding_setup_github
        }
    )

    @Suppress("UnusedBoxWithConstraintsScope")
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(EinkWhite)
    ) {
        val isCompactNarrow = maxWidth < 480.dp

        @Composable
        fun HeaderActionsRow(compact: Boolean = false) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
            ) {
                val langBg = if (isLanguageMenuOpen) EinkBlack else EinkWhite
                val langFg = if (isLanguageMenuOpen) EinkWhite else EinkBlack
                val activeLang = AppLocalization.optionForCode(selectedLanguageCode)
                val langChipText = if (activeLang.code == "SYSTEM") {
                    stringResource(R.string.language_system_chip)
                } else {
                    activeLang.code
                }
                val langA11y = "${stringResource(R.string.settings_language_title)}: $langChipText"
                BrutalistShadowBox(shadowOffset = 2.dp) {
                    Row(
                        modifier = Modifier
                            .testTag(UiTestTags.ONBOARDING_LANG_CHIP)
                            .defaultMinSize(minHeight = if (compact) 34.dp else 36.dp)
                            .background(langBg, RectangleShape)
                            .border(1.5.dp, EinkBlack, RectangleShape)
                            .semantics(mergeDescendants = true) {
                                contentDescription = langA11y
                            }
                            .clickable(role = Role.Button, onClick = onToggleLanguageMenu)
                            .padding(
                                horizontal = if (compact) 8.dp else 10.dp,
                                vertical = if (compact) 6.dp else 7.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        GlobeVectorIcon(tint = langFg, size = if (compact) 13.dp else 14.dp)
                        Text(
                            text = langChipText,
                            color = langFg,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (compact) 12.sp else BooxTextSizes.Caption,
                            letterSpacing = if (compact) 0.4.sp else 0.6.sp
                        )
                        ChevronUpDownIcon(
                            pointingDown = true,
                            tint = langFg,
                            size = if (compact) 10.dp else 11.dp
                        )
                    }
                }

                BrutalistShadowBox(shadowOffset = 2.dp) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = if (compact) 34.dp else 36.dp)
                            .background(EinkWhite, RectangleShape)
                            .border(1.5.dp, EinkBlack, RectangleShape)
                            .clickable(role = Role.Button, onClick = onSkip)
                            .padding(
                                horizontal = if (compact) 8.dp else 12.dp,
                                vertical = if (compact) 6.dp else 7.dp
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_skip),
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (compact) 12.sp else BooxTextSizes.Caption,
                            letterSpacing = if (compact) 0.5.sp else 0.8.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (isCompactNarrow) 14.dp else 16.dp,
                    vertical = if (isCompactNarrow) 10.dp else 12.dp
                )
        ) {
            if (isCompactNarrow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            color = EinkBlack,
                            fontFamily = GoogleSansFlex,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            letterSpacing = 0.3.sp,
                            maxLines = 1
                        )
                        VersionEditionBadge(label = versionBadgeText, compact = true)
                    }
                    HeaderActionsRow(compact = true)
                }
            } else {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.app_name),
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = BooxTextSizes.PageHeader,
                        letterSpacing = 0.5.sp,
                        maxLines = 1,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )
                    Box(modifier = Modifier.align(Alignment.Center)) {
                        VersionEditionBadge(label = versionBadgeText)
                    }
                    Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                        HeaderActionsRow()
                    }
                }
            }
        }
    }
}

@Composable
private fun VersionEditionBadge(label: String, compact: Boolean = false) {
    Box(
        modifier = Modifier
            .background(EinkBlack, RectangleShape)
            .border(1.5.dp, EinkBlack, RectangleShape)
            .padding(
                horizontal = if (compact) 6.dp else 8.dp,
                vertical = if (compact) 2.dp else 3.dp
            )
    ) {
        Text(
            text = label,
            color = EinkWhite,
            fontFamily = GoogleSansFlex,
            fontWeight = FontWeight.Bold,
            fontSize = if (compact) 10.5.sp else BooxTextSizes.Caption,
            letterSpacing = if (compact) 0.4.sp else 0.7.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun OnboardingLanguageOverlay(
    title: String,
    selectedCode: String,
    onDismiss: () -> Unit,
    onSelectLanguage: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .testTag(UiTestTags.ONBOARDING_LANG_OVERLAY)
            .fillMaxSize()
            .statusBarsPadding()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(top = 56.dp, end = 14.dp, start = 14.dp),
        contentAlignment = Alignment.TopEnd
    ) {
        BrutalistShadowBox(
            modifier = Modifier.width(280.dp),
            shadowOffset = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkWhite, RectangleShape)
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
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        color = EinkBlack,
                        fontFamily = GoogleSansFlex,
                        fontWeight = FontWeight.Bold,
                        fontSize = BooxTextSizes.Caption,
                        letterSpacing = 0.8.sp
                    )
                    BrutalistCloseButton(
                        onClick = onDismiss,
                        buttonSize = 28.dp,
                        iconSize = 16.dp,
                        borderWidth = 1.5.dp
                    )
                }
                HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)

                val selectedOptionCode = AppLocalization.optionForCode(selectedCode).code
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    AppLocalization.languages.forEachIndexed { index, lang ->
                        val isSelected = lang.code.equals(selectedOptionCode, ignoreCase = true)
                        val chipLabel = if (lang.code == "SYSTEM") {
                            stringResource(R.string.language_system_chip)
                        } else {
                            lang.code
                        }
                        val nativeLabel = lang.nativeLabelRes?.let { stringResource(it) }
                            ?: lang.fallbackNativeLabel
                        Row(
                            modifier = Modifier
                                .testTag(UiTestTags.onboardingLangOption(lang.code))
                                .fillMaxWidth()
                                .background(if (isSelected) EinkBlack else EinkWhite, RectangleShape)
                                .clickable { onSelectLanguage(lang.code) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .border(
                                            1.dp,
                                            if (isSelected) EinkWhite else EinkBlack,
                                            RectangleShape
                                        )
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = chipLabel,
                                        color = if (isSelected) EinkWhite else EinkBlack,
                                        fontFamily = GoogleSansFlex,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = BooxTextSizes.Caption
                                    )
                                }
                                Text(
                                    text = nativeLabel,
                                    color = if (isSelected) EinkWhite else EinkBlack,
                                    fontFamily = GoogleSansFlex,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = BooxTextSizes.BodySecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isSelected) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = EinkWhite,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        if (index < AppLocalization.languages.lastIndex) {
                            HorizontalDivider(thickness = 1.dp, color = EinkBlack)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingStepperBar(
    activeStage: OnboardingStage,
    isAccessDone: Boolean,
    isLinkDone: Boolean,
    onSelectStage: (OnboardingStage) -> Unit
) {
    val stages = OnboardingStage.entries

    @Suppress("UnusedBoxWithConstraintsScope")
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isCompactMobile = maxWidth < 480.dp

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(EinkWhite)
                .border(1.5.dp, EinkBlack, RectangleShape)
                .height(IntrinsicSize.Min)
        ) {
            stages.forEachIndexed { index, stage ->
                val label = stringResource(
                    when (stage) {
                        OnboardingStage.ACCESS -> R.string.onboarding_step1_tab
                        OnboardingStage.LINK_BOOX -> R.string.onboarding_step2_tab
                        OnboardingStage.SYNC -> R.string.onboarding_step3_tab
                    }
                )
                val isActive = stage == activeStage
                val isUnlocked = when (stage) {
                    OnboardingStage.ACCESS -> true
                    OnboardingStage.LINK_BOOX -> isAccessDone
                    OnboardingStage.SYNC -> isAccessDone && isLinkDone
                }
                val isDone = when (stage) {
                    OnboardingStage.ACCESS -> isAccessDone && !isActive
                    OnboardingStage.LINK_BOOX -> isLinkDone && !isActive
                    OnboardingStage.SYNC -> false
                }

                val bg = when {
                    isActive -> EinkBlack
                    else -> EinkWhite
                }
                val fg = when {
                    isActive -> EinkWhite
                    isUnlocked -> EinkBlack
                    else -> EinkDarkGray
                }

                val stepTag = when (stage) {
                    OnboardingStage.ACCESS -> UiTestTags.ONBOARDING_STEP_ACCESS
                    OnboardingStage.LINK_BOOX -> UiTestTags.ONBOARDING_STEP_LINK
                    OnboardingStage.SYNC -> UiTestTags.ONBOARDING_STEP_SYNC
                }
                val tabWeight = if (isCompactMobile) {
                    when (stage) {
                        OnboardingStage.ACCESS -> 0.95f
                        OnboardingStage.LINK_BOOX -> 1.20f
                        OnboardingStage.SYNC -> 0.85f
                    }
                } else {
                    1f
                }

                Row(
                    modifier = Modifier
                        .testTag(stepTag)
                        .weight(tabWeight)
                        .fillMaxHeight()
                        .background(bg, RectangleShape)
                        .semantics(mergeDescendants = true) {
                            selected = isActive
                        }
                        .clickable(enabled = !isActive && isUnlocked, role = Role.Tab) {
                            onSelectStage(stage)
                        }
                        .padding(
                            horizontal = if (isCompactMobile) 4.dp else 8.dp,
                            vertical = if (isCompactMobile) 10.dp else 11.dp
                        ),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isDone) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_check),
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(if (isCompactMobile) 12.dp else 14.dp)
                        )
                        Spacer(modifier = Modifier.width(if (isCompactMobile) 3.dp else 5.dp))
                    }
                    Text(
                        text = label,
                        color = fg,
                        fontFamily = GoogleSansFlex,
                        fontWeight = if (isActive || isDone) FontWeight.Bold else FontWeight.Medium,
                        fontSize = if (isCompactMobile) 11.5.sp else BooxTextSizes.Caption,
                        letterSpacing = if (isCompactMobile) 0.2.sp else 0.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (index < stages.lastIndex) {
                    Box(
                        modifier = Modifier
                            .width(1.5.dp)
                            .fillMaxHeight()
                            .background(EinkBlack)
                    )
                }
            }
        }
    }
}

