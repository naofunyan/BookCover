package com.booxcover.app.ui.screens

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.booxcover.app.R
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.localization.AppLocalization
import com.booxcover.app.ui.UiTestTags
import com.booxcover.app.ui.components.ChevronUpDownIcon
import com.booxcover.app.ui.components.GlobeVectorIcon
import com.booxcover.app.ui.theme.AtkinsonHyperlegible
import com.booxcover.app.ui.theme.BrutalistCloseButton
import com.booxcover.app.ui.theme.BrutalistShadowBox
import com.booxcover.app.ui.theme.BooxUiScale
import com.booxcover.app.ui.theme.EinkBlack
import com.booxcover.app.ui.theme.EinkDarkGray
import com.booxcover.app.ui.theme.EinkLightGray
import com.booxcover.app.ui.theme.EinkWhite
import com.booxcover.app.ui.theme.LocalBooxUiProfile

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
    state: BooxCoverUiState,
    callbacks: BooxCoverCallbacks,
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
    onFinishOnboarding: () -> Unit,
    onSkipOnboarding: () -> Unit,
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

    BackHandler(enabled = isLanguageMenuOpen || allowBackToCaller) {
        if (isLanguageMenuOpen) {
            isLanguageMenuOpen = false
        } else if (allowBackToCaller) {
            onSkipOnboarding()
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

    val canAttemptCreateCover = state.hasPermission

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

    val isAccessStageComplete = state.hasPermission

    LaunchedEffect(
        currentStage,
        canAttemptCreateCover,
        isCoverReady,
        state.isNotOwnerConflict,
        state.isRefreshing,
        state.bookResult,
        isGeneratingStarter,
        starterError
    ) {
        if (currentStage == OnboardingStage.LINK_BOOX &&
            canAttemptCreateCover &&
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

    Box(modifier = Modifier.fillMaxSize().background(EinkWhite)) {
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
                        onSkip = onSkipOnboarding
                    )
                    HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)
                    OnboardingStepperBar(
                        activeStage = currentStage,
                        isAccessDone = isAccessStageComplete,
                        isLinkDone = stage2Confirmed,
                        onSelectStage = { target ->
                            updateOnboardingProgress(stage = target)
                        }
                    )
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
                val baseUiProfile = LocalBooxUiProfile.current
                val uiRules = BooxUiScale.resolveForEffectiveViewport(
                    group = baseUiProfile.group,
                    uiScale = baseUiProfile.uiScale,
                    rawPortraitWidthDp = baseUiProfile.rawPortraitWidthDp,
                    effectiveWidthDp = maxWidth.value,
                    effectiveHeightDp = maxHeight.value
                )
                val isStep1TwoColumn = uiRules.isStep1TwoColumn(isPlayFlavor = isPlayFlavor)
                val scrollState = rememberScrollState()
                LaunchedEffect(currentStage) {
                    scrollState.scrollTo(0)
                }
                val horizontalPad = if (uiRules.isLandscape || maxWidth >= 540.dp) 26.dp else 16.dp
                val verticalPad = if (uiRules.isLandscape) 24.dp else 18.dp
                val maxContentWidth = uiRules.maxOnboardingWidthDp(
                    isAccessStage = currentStage == OnboardingStage.ACCESS,
                    isSyncStage = currentStage == OnboardingStage.SYNC,
                    isPlayFlavor = isPlayFlavor
                ).dp

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = horizontalPad, vertical = verticalPad),
                    horizontalAlignment = Alignment.CenterHorizontally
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
                                    hasStoragePermission = state.hasPermission,
                                    grantedFolders = state.grantedBookFolders,
                                    onRequestPermission = callbacks.onRequestStoragePermission,
                                    onRemoveFolder = { folder ->
                                        callbacks.onRemoveSafFolder(folder.uri)
                                    },
                                    onContinueStep2 = {
                                        updateOnboardingProgress(stage = OnboardingStage.LINK_BOOX)
                                    }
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
                                    }
                                )
                            }

                            OnboardingStage.SYNC -> {
                                OnboardingStageSync(
                                    state = state,
                                    callbacks = callbacks,
                                    subtextMaxWidthDp = uiRules.step3SubtextMaxDp,
                                    onGoToStep2 = {
                                        updateOnboardingProgress(stage = OnboardingStage.LINK_BOOX)
                                    },
                                    onFinishOnboarding = onFinishOnboarding
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isLanguageMenuOpen) {
            OnboardingLanguageOverlay(
                title = stringResource(R.string.onboarding_language_dialog_title),
                selectedCode = state.selectedLanguageCode,
                onDismiss = { isLanguageMenuOpen = false },
                onSelectLanguage = { code ->
                    callbacks.onSelectLanguage(code)
                    isLanguageMenuOpen = false
                }
            )
        }
    }
}

@Composable
internal fun TactileBox(
    modifier: Modifier = Modifier,
    shadowOffset: Dp = 3.dp,
    content: @Composable () -> Unit
) {
    BrutalistShadowBox(
        modifier = modifier,
        shadowOffset = shadowOffset,
        propagateMinConstraints = true
    ) {
        content()
    }
}

@Composable
internal fun TactilePrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    inverted: Boolean = false,
    @DrawableRes leadingIconRes: Int? = null,
    @DrawableRes trailingIconRes: Int? = null
) {
    val bg = when {
        !enabled -> EinkLightGray
        inverted -> EinkWhite
        else -> EinkBlack
    }
    val fg = when {
        !enabled -> EinkDarkGray
        inverted -> EinkBlack
        else -> EinkWhite
    }
    val borderColor = if (enabled) EinkBlack else EinkDarkGray

    TactileBox(
        modifier = modifier.fillMaxWidth(),
        shadowOffset = if (enabled) 3.dp else 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .background(bg, RectangleShape)
                .border(2.dp, borderColor, RectangleShape)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIconRes != null) {
                Icon(
                    painter = painterResource(id = leadingIconRes),
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = fg,
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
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

    TactileBox(modifier = modifier, shadowOffset = 3.dp) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 44.dp)
                .background(bg, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = text,
                color = fg,
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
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
private fun OnboardingHeader(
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
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        val isCompactNarrow = maxWidth < 480.dp

        @Composable
        fun HeaderActionsRow() {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val langBg = if (isLanguageMenuOpen) EinkBlack else EinkWhite
                val langFg = if (isLanguageMenuOpen) EinkWhite else EinkBlack
                TactileBox(shadowOffset = 2.dp) {
                    Row(
                        modifier = Modifier
                            .testTag(UiTestTags.ONBOARDING_LANG_CHIP)
                            .defaultMinSize(minHeight = 36.dp)
                            .background(langBg, RectangleShape)
                            .border(1.5.dp, EinkBlack, RectangleShape)
                            .clickable(onClick = onToggleLanguageMenu)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        GlobeVectorIcon(tint = langFg, size = 14.dp)
                        val activeLang = AppLocalization.optionForCode(selectedLanguageCode)
                        Text(
                            text = if (activeLang.code == "SYSTEM") {
                                stringResource(R.string.language_system_chip)
                            } else {
                                activeLang.code
                            },
                            color = langFg,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            letterSpacing = 0.6.sp
                        )
                        ChevronUpDownIcon(pointingDown = true, tint = langFg, size = 11.dp)
                    }
                }

                TactileBox(shadowOffset = 2.dp) {
                    Box(
                        modifier = Modifier
                            .testTag(UiTestTags.ONBOARDING_SKIP)
                            .defaultMinSize(minHeight = 36.dp)
                            .background(EinkWhite, RectangleShape)
                            .border(1.5.dp, EinkBlack, RectangleShape)
                            .clickable(onClick = onSkip)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_skip),
                            color = EinkBlack,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            letterSpacing = 0.8.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (isCompactNarrow) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        letterSpacing = 0.5.sp,
                        maxLines = 1
                    )
                    HeaderActionsRow()
                }
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterStart
                ) {
                    VersionEditionBadge(label = versionBadgeText)
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.app_name),
                    color = EinkBlack,
                    fontFamily = AtkinsonHyperlegible,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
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

@Composable
private fun VersionEditionBadge(label: String) {
    Box(
        modifier = Modifier
            .background(EinkBlack, RectangleShape)
            .border(1.5.dp, EinkBlack, RectangleShape)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = EinkWhite,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 0.7.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun OnboardingLanguageOverlay(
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
        TactileBox(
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
                        .background(EinkLightGray)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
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
                                        fontFamily = AtkinsonHyperlegible,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                }
                                Text(
                                    text = nativeLabel,
                                    color = if (isSelected) EinkWhite else EinkBlack,
                                    fontFamily = AtkinsonHyperlegible,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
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
                isDone -> EinkWhite
                else -> EinkLightGray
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

            Row(
                modifier = Modifier
                    .testTag(stepTag)
                    .weight(1f)
                    .fillMaxHeight()
                    .background(bg, RectangleShape)
                    .clickable(enabled = !isActive && isUnlocked) { onSelectStage(stage) }
                    .padding(horizontal = 8.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isDone) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_check),
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                }
                Text(
                    text = label,
                    color = fg,
                    fontFamily = AtkinsonHyperlegible,
                    fontWeight = if (isActive || isDone) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 12.sp,
                    letterSpacing = 0.5.sp,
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

