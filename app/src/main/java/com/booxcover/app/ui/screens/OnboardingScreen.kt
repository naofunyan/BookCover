package com.booxcover.app.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.booxcover.app.R
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.storage.SafGrantedFolder
import com.booxcover.app.ui.theme.AtkinsonHyperlegible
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
    starterSourceNote: String?,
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
    val copy = OnboardingLocalization.copyFor(state.selectedLanguageCode)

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
    var hasOpenedBooxSettings by remember { mutableStateOf(false) }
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
    val canFinishSetup = isAccessStageComplete && stage2Confirmed

    LaunchedEffect(currentStage, canAttemptCreateCover, isCoverReady, isGeneratingStarter, starterError) {
        if (currentStage == OnboardingStage.LINK_BOOX &&
            canAttemptCreateCover &&
            !isCoverReady &&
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
                Column(modifier = Modifier.fillMaxWidth().background(EinkWhite)) {
                    OnboardingHeader(
                        storageFlavor = state.storageFlavor,
                        copy = copy,
                        selectedLanguageCode = state.selectedLanguageCode,
                        isLanguageMenuOpen = isLanguageMenuOpen,
                        onToggleLanguageMenu = { isLanguageMenuOpen = !isLanguageMenuOpen },
                        onSkip = onSkipOnboarding
                    )
                    HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)
                    OnboardingStepperBar(
                        activeStage = currentStage,
                        copy = copy,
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
                                    copy = copy,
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
                                    copy = copy,
                                    isCoverReady = isCoverReady,
                                    isNotOwnerConflict = state.isNotOwnerConflict,
                                    isGeneratingStarter = isGeneratingStarter,
                                    starterError = starterError,
                                    starterSourceNote = starterSourceNote,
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
                                    copy = copy,
                                    callbacks = callbacks,
                                    isAccessDone = isAccessStageComplete,
                                    isLinkDone = stage2Confirmed,
                                    canFinishSetup = canFinishSetup,
                                    subtextMaxWidthDp = uiRules.step3SubtextMaxDp,
                                    onGoToStep1 = {
                                        updateOnboardingProgress(stage = OnboardingStage.ACCESS)
                                    },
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
                title = copy.languageDialogTitle,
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
private fun TactileBox(
    modifier: Modifier = Modifier,
    shadowOffset: Dp = 3.dp,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier.padding(end = shadowOffset, bottom = shadowOffset),
        propagateMinConstraints = true
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = shadowOffset, y = shadowOffset)
                .background(EinkBlack, RectangleShape)
        )
        content()
    }
}

@Composable
private fun TactilePrimaryButton(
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
private fun TactileActionButton(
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
    copy: OnboardingCopy,
    selectedLanguageCode: String,
    isLanguageMenuOpen: Boolean,
    onToggleLanguageMenu: () -> Unit,
    onSkip: () -> Unit
) {
    val versionBadgeText = when (storageFlavor.lowercase()) {
        "play" -> copy.setupPlayVersion
        "fdroid" -> copy.setupFdroidVersion
        else -> copy.setupGithubVersion
    }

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
                            .defaultMinSize(minHeight = 36.dp)
                            .background(langBg, RectangleShape)
                            .border(1.5.dp, EinkBlack, RectangleShape)
                            .clickable(onClick = onToggleLanguageMenu)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        GlobeVectorIcon(tint = langFg, size = 14.dp)
                        val activeLang = OnboardingLocalization.optionForCode(selectedLanguageCode)
                        Text(
                            text = if (activeLang.code == "SYSTEM") "SYS" else activeLang.code,
                            color = langFg,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            letterSpacing = 0.6.sp
                        )
                        ChevronDownVectorIcon(tint = langFg, size = 11.dp)
                    }
                }

                TactileBox(shadowOffset = 2.dp) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 36.dp)
                            .background(EinkWhite, RectangleShape)
                            .border(1.5.dp, EinkBlack, RectangleShape)
                            .clickable(onClick = onSkip)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = copy.skip,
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_auto_stories),
                            contentDescription = null,
                            tint = EinkBlack,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "BooxCover",
                            color = EinkBlack,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
                            letterSpacing = 0.5.sp,
                            maxLines = 1
                        )
                    }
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
                Row(
                    modifier = Modifier.align(Alignment.CenterStart),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_auto_stories),
                        contentDescription = null,
                        tint = EinkBlack,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "BooxCover",
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        letterSpacing = 0.5.sp,
                        maxLines = 1
                    )
                }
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
private fun GlobeVectorIcon(tint: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Square)
        val r = (this.size.minDimension / 2f) - 1.dp.toPx()
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        drawCircle(color = tint, radius = r, center = c, style = stroke)
        drawLine(
            color = tint,
            start = Offset(c.x - r, c.y),
            end = Offset(c.x + r, c.y),
            strokeWidth = 1.4.dp.toPx()
        )
        drawOval(
            color = tint,
            topLeft = Offset(c.x - r * 0.48f, c.y - r),
            size = Size(r * 0.96f, r * 2f),
            style = stroke
        )
    }
}

@Composable
private fun ChevronDownVectorIcon(tint: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.15f, h * 0.30f)
            lineTo(w * 0.50f, h * 0.70f)
            lineTo(w * 0.85f, h * 0.30f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Square, join = StrokeJoin.Miter)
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
            .fillMaxSize()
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
                    Box(
                        modifier = Modifier
                            .border(1.dp, EinkBlack, RectangleShape)
                            .background(EinkWhite, RectangleShape)
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "✕",
                            color = EinkBlack,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }
                HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)

                val selectedOptionCode = OnboardingLocalization.optionForCode(selectedCode).code
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    OnboardingLocalization.languages.forEachIndexed { index, lang ->
                        val isSelected = lang.code.equals(selectedOptionCode, ignoreCase = true)
                        Row(
                            modifier = Modifier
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
                                        text = if (lang.code == "SYSTEM") "SYS" else lang.code,
                                        color = if (isSelected) EinkWhite else EinkBlack,
                                        fontFamily = AtkinsonHyperlegible,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                }
                                Text(
                                    text = lang.nativeLabel,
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
                        if (index < OnboardingLocalization.languages.lastIndex) {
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
    copy: OnboardingCopy,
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
            val label = when (stage) {
                OnboardingStage.ACCESS -> copy.step1Tab
                OnboardingStage.LINK_BOOX -> copy.step2Tab
                OnboardingStage.SYNC -> copy.step3Tab
            }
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

            Row(
                modifier = Modifier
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

private const val SCREENSAVER_RELATIVE_PATH = "Pictures/cover.png"

@Composable
private fun OnboardingStageAccess(
    isTwoColumn: Boolean,
    isPlayFlavor: Boolean,
    hasStoragePermission: Boolean,
    copy: OnboardingCopy,
    grantedFolders: List<SafGrantedFolder>,
    onRequestPermission: () -> Unit,
    onRemoveFolder: (SafGrantedFolder) -> Unit,
    onContinueStep2: () -> Unit
) {
    if (isTwoColumn) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(0.95f)) {
                BookToLockscreenDiagram(
                    footerLeft = copy.diagramFooterLeft
                )
            }
            Box(modifier = Modifier.weight(1.05f)) {
                AccessActionColumn(
                    isTwoColumn = true,
                    isPlayFlavor = isPlayFlavor,
                    hasStoragePermission = hasStoragePermission,
                    copy = copy,
                    grantedFolders = grantedFolders,
                    onRequestPermission = onRequestPermission,
                    onRemoveFolder = onRemoveFolder,
                    onContinueStep2 = onContinueStep2
                )
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            BookToLockscreenDiagram(
                footerLeft = copy.diagramFooterLeft
            )
            AccessActionColumn(
                isTwoColumn = false,
                isPlayFlavor = isPlayFlavor,
                hasStoragePermission = hasStoragePermission,
                copy = copy,
                grantedFolders = grantedFolders,
                onRequestPermission = onRequestPermission,
                onRemoveFolder = onRemoveFolder,
                onContinueStep2 = onContinueStep2
            )
        }
    }
}

@Composable
private fun BookToLockscreenDiagram(
    footerLeft: String
) {
    TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(EinkLightGray, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
        ) {
            Image(
                painter = painterResource(id = R.drawable.onboarding_book_diagram),
                contentDescription = "$footerLeft ($SCREENSAVER_RELATIVE_PATH)",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkLightGray)
            )
        }
    }
}

@Composable
private fun AccessActionColumn(
    isTwoColumn: Boolean,
    isPlayFlavor: Boolean,
    hasStoragePermission: Boolean,
    copy: OnboardingCopy,
    grantedFolders: List<SafGrantedFolder>,
    onRequestPermission: () -> Unit,
    onRemoveFolder: (SafGrantedFolder) -> Unit,
    onContinueStep2: () -> Unit
) {
    if (isPlayFlavor) {
        PlayAccessActionColumn(
            copy = copy,
            grantedFolders = grantedFolders,
            onRequestPermission = onRequestPermission,
            onRemoveFolder = onRemoveFolder,
            onContinueStep2 = onContinueStep2
        )
    } else {
        val textAlign = if (isTwoColumn) TextAlign.Start else TextAlign.Center
        val horizontalAlign = if (isTwoColumn) Alignment.Start else Alignment.CenterHorizontally
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = horizontalAlign
        ) {
            Text(
                text = copy.step1GithubEyebrow,
                color = EinkDarkGray,
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 1.2.sp,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = copy.step1GithubTitle,
                color = EinkBlack,
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 23.sp,
                lineHeight = 28.sp,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "${copy.step1GithubBody} $SCREENSAVER_RELATIVE_PATH.",
                color = EinkDarkGray,
                fontFamily = AtkinsonHyperlegible,
                fontSize = 16.sp,
                lineHeight = 23.sp,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth()
            )

            if (hasStoragePermission) {
                TactilePrimaryButton(
                    text = copy.continueToStep2Cta,
                    onClick = onContinueStep2,
                    trailingIconRes = R.drawable.ic_arrow_forward,
                    inverted = false
                )
            } else {
                TactilePrimaryButton(
                    text = copy.step1GithubCta,
                    onClick = onRequestPermission,
                    trailingIconRes = R.drawable.ic_arrow_forward,
                    inverted = false
                )
            }
        }
    }
}

@Composable
private fun PlayAccessActionColumn(
    copy: OnboardingCopy,
    grantedFolders: List<SafGrantedFolder>,
    onRequestPermission: () -> Unit,
    onRemoveFolder: (SafGrantedFolder) -> Unit,
    onContinueStep2: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = copy.step1PlayEyebrow,
            color = EinkDarkGray,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            letterSpacing = 1.2.sp
        )

        Text(
            text = copy.step1PlayTitle,
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 23.sp,
            lineHeight = 28.sp
        )

        Text(
            text = "${copy.step1PlayBody} $SCREENSAVER_RELATIVE_PATH.",
            color = EinkDarkGray,
            fontFamily = AtkinsonHyperlegible,
            fontSize = 16.sp,
            lineHeight = 23.sp
        )

        if (grantedFolders.isNotEmpty()) {
            TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkWhite, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(EinkLightGray)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${copy.grantedFoldersHeader} (${grantedFolders.size})",
                            color = EinkBlack,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            letterSpacing = 0.6.sp
                        )
                        Text(
                            text = copy.readOnlyTag,
                            color = EinkDarkGray,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                    HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)

                    grantedFolders.forEachIndexed { index, folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = EinkBlack,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = folder.displayLabel,
                                    color = EinkBlack,
                                    fontFamily = AtkinsonHyperlegible,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .border(1.dp, EinkBlack, RectangleShape)
                                    .background(EinkWhite, RectangleShape)
                                    .clickable { onRemoveFolder(folder) }
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = copy.removeFolderLabel,
                                    color = EinkBlack,
                                    fontFamily = AtkinsonHyperlegible,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        if (index < grantedFolders.lastIndex) {
                            HorizontalDivider(thickness = 1.dp, color = EinkBlack)
                        }
                    }
                }
            }

            TactilePrimaryButton(
                text = copy.addAnotherFolderCta,
                onClick = onRequestPermission,
                inverted = true
            )

            TactilePrimaryButton(
                text = copy.continueToStep2Cta,
                onClick = onContinueStep2,
                trailingIconRes = R.drawable.ic_arrow_forward,
                inverted = false
            )
        } else {
            TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(2.dp, EinkBlack, RectangleShape)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(EinkWhite, RectangleShape)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = copy.step1PlayAllowedTitle,
                                color = EinkBlack,
                                fontFamily = AtkinsonHyperlegible,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                letterSpacing = 0.6.sp,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .background(EinkBlack, RectangleShape)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = copy.step1PlayAllowedBadge,
                                    color = EinkWhite,
                                    fontFamily = AtkinsonHyperlegible,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.8.sp
                                )
                            }
                        }
                        Text(
                            text = copy.step1PlayAllowedList,
                            color = EinkDarkGray,
                            fontFamily = AtkinsonHyperlegible,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }

                    HorizontalDivider(thickness = 1.5.dp, color = EinkBlack)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(EinkLightGray, RectangleShape)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = copy.step1PlayDownloadTitle,
                                color = EinkBlack,
                                fontFamily = AtkinsonHyperlegible,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                letterSpacing = 0.6.sp,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .background(EinkWhite, RectangleShape)
                                    .border(1.dp, EinkBlack, RectangleShape)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = copy.step1PlayDownloadBadge,
                                    color = EinkBlack,
                                    fontFamily = AtkinsonHyperlegible,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.8.sp
                                )
                            }
                        }
                        Text(
                            text = copy.step1PlayDownloadBody,
                            color = EinkDarkGray,
                            fontFamily = AtkinsonHyperlegible,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                }
            }

            TactilePrimaryButton(
                text = copy.selectBookFolderCta,
                onClick = onRequestPermission,
                trailingIconRes = R.drawable.ic_arrow_forward,
                inverted = false
            )
        }
    }
}

@Composable
private fun OnboardingStageLinkBoox(
    hasStoragePermission: Boolean,
    copy: OnboardingCopy,
    isCoverReady: Boolean,
    isNotOwnerConflict: Boolean,
    isGeneratingStarter: Boolean,
    starterError: String?,
    starterSourceNote: String?,
    starterThumbnail: Bitmap?,
    hasActiveBook: Boolean,
    fileSizeBytes: Long,
    hasOpenedBooxSettings: Boolean,
    wallpaperSignalState: WallpaperSignalState,
    onRetryGenerateStarter: () -> Unit,
    onClearConflictingCover: () -> Unit,
    onGoToStep1: () -> Unit,
    onOpenBooxSettings: () -> Unit,
    onConfirmSelected: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        BooxScreensaverMockupCard(copy = copy)
        LinkBooxInstructionsContent(
            hasStoragePermission = hasStoragePermission,
            copy = copy,
            isCoverReady = isCoverReady,
            isNotOwnerConflict = isNotOwnerConflict,
            isGeneratingStarter = isGeneratingStarter,
            starterError = starterError,
            starterSourceNote = starterSourceNote,
            starterThumbnail = starterThumbnail,
            hasActiveBook = hasActiveBook,
            fileSizeBytes = fileSizeBytes,
            hasOpenedBooxSettings = hasOpenedBooxSettings,
            wallpaperSignalState = wallpaperSignalState,
            onRetryGenerateStarter = onRetryGenerateStarter,
            onClearConflictingCover = onClearConflictingCover,
            onGoToStep1 = onGoToStep1,
            onOpenBooxSettings = onOpenBooxSettings,
            onConfirmSelected = onConfirmSelected
        )
    }
}

@Composable
private fun InitialCoverStatusStrip(
    hasStoragePermission: Boolean,
    copy: OnboardingCopy,
    isCoverReady: Boolean,
    isNotOwnerConflict: Boolean,
    isGeneratingStarter: Boolean,
    starterError: String?,
    starterSourceNote: String?,
    starterThumbnail: Bitmap?,
    hasActiveBook: Boolean,
    fileSizeBytes: Long,
    wallpaperSignalState: WallpaperSignalState,
    onRetryGenerateStarter: () -> Unit,
    onClearConflictingCover: () -> Unit,
    onGoToStep1: () -> Unit
) {
    val needsAccessFirst = !isCoverReady && !isNotOwnerConflict && !hasStoragePermission && !isGeneratingStarter && starterError == null
    when {
        isGeneratingStarter -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkBlack, RectangleShape)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_bolt),
                    contentDescription = null,
                    tint = EinkWhite,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = copy.creatingTitle,
                        color = EinkWhite,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        letterSpacing = 0.6.sp
                    )
                    Text(
                        text = "${copy.creatingSubtitlePrefix} $SCREENSAVER_RELATIVE_PATH",
                        color = EinkLightGray,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        needsAccessFirst -> {
            TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkLightGray, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = copy.needStep1BeforeOpenNotice,
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                    TactileActionButton(
                        text = copy.goToStep1Cta,
                        onClick = onGoToStep1,
                        isInverted = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        (isNotOwnerConflict || starterError != null) && !isCoverReady -> {
            TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkLightGray, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isNotOwnerConflict) copy.conflictErrorTitle else copy.createErrorTitle,
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = if (isNotOwnerConflict) copy.conflictErrorBody else starterError.orEmpty(),
                        color = EinkDarkGray,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                    if (isNotOwnerConflict) {
                        TactileActionButton(
                            text = copy.clearConflictCta,
                            onClick = onClearConflictingCover,
                            isInverted = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    TactileActionButton(
                        text = copy.retryCreateCta,
                        onClick = onRetryGenerateStarter,
                        isInverted = !isNotOwnerConflict,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        isCoverReady -> {
            val kbLabel = if (fileSizeBytes > 0L) {
                "${(fileSizeBytes / 1024L).coerceAtLeast(1L)} KB"
            } else {
                "READY"
            }
            val isSyncedFromBook =
                hasActiveBook || starterSourceNote?.startsWith("Synced from", ignoreCase = true) == true
            val isDetected = wallpaperSignalState == WallpaperSignalState.DETECTED
            val isNotDetected = wallpaperSignalState == WallpaperSignalState.NOT_DETECTED

            TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .background(EinkWhite, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                ) {
                    Box(
                        modifier = Modifier
                            .width(80.dp)
                            .fillMaxHeight()
                            .defaultMinSize(minHeight = 104.dp)
                            .background(if (starterThumbnail != null) EinkLightGray else EinkBlack)
                    ) {
                        if (starterThumbnail != null) {
                            Image(
                                bitmap = starterThumbnail.asImageBitmap(),
                                contentDescription = SCREENSAVER_RELATIVE_PATH,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_check),
                                contentDescription = null,
                                tint = EinkWhite,
                                modifier = Modifier
                                    .size(18.dp)
                                    .align(Alignment.Center)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(EinkBlack)
                    )

                    when {
                        isDetected -> {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(EinkBlack)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_check),
                                            contentDescription = null,
                                            tint = EinkWhite,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = copy.wallpaperDetectedTitle,
                                            color = EinkWhite,
                                            fontFamily = AtkinsonHyperlegible,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 13.sp,
                                            letterSpacing = 0.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = copy.wallpaperDetectedBody,
                                        color = EinkLightGray,
                                        fontFamily = AtkinsonHyperlegible,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .border(1.dp, EinkWhite, RectangleShape)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = kbLabel,
                                        color = EinkWhite,
                                        fontFamily = AtkinsonHyperlegible,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }

                        isNotDetected -> {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(EinkLightGray)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = copy.wallpaperNotDetectedTitle,
                                    color = EinkBlack,
                                    fontFamily = AtkinsonHyperlegible,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    letterSpacing = 0.5.sp
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = copy.wallpaperNotDetectedBody,
                                    color = EinkDarkGray,
                                    fontFamily = AtkinsonHyperlegible,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp
                                )
                            }
                        }

                        else -> {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(EinkWhite)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "$SCREENSAVER_RELATIVE_PATH · ${copy.readyTag}",
                                        color = EinkBlack,
                                        fontFamily = AtkinsonHyperlegible,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isSyncedFromBook) {
                                        Text(
                                            text = copy.syncedBookSubtitle,
                                            color = EinkDarkGray,
                                            fontFamily = AtkinsonHyperlegible,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = kbLabel,
                                    color = EinkDarkGray,
                                    fontFamily = AtkinsonHyperlegible,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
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
private fun LinkBooxInstructionsContent(
    hasStoragePermission: Boolean,
    copy: OnboardingCopy,
    isCoverReady: Boolean,
    isNotOwnerConflict: Boolean,
    isGeneratingStarter: Boolean,
    starterError: String?,
    starterSourceNote: String?,
    starterThumbnail: Bitmap?,
    hasActiveBook: Boolean,
    fileSizeBytes: Long,
    hasOpenedBooxSettings: Boolean,
    wallpaperSignalState: WallpaperSignalState,
    onRetryGenerateStarter: () -> Unit,
    onClearConflictingCover: () -> Unit,
    onGoToStep1: () -> Unit,
    onOpenBooxSettings: () -> Unit,
    onConfirmSelected: () -> Unit
) {
    val needsAccessFirst = !isCoverReady && !isNotOwnerConflict && !hasStoragePermission && !isGeneratingStarter && starterError == null
    val canOpenBooxWallpaper = isCoverReady && !isGeneratingStarter
    val isSignalDetected = wallpaperSignalState == WallpaperSignalState.DETECTED
    val isNoSignal = wallpaperSignalState == WallpaperSignalState.NOT_DETECTED

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Text(
            text = copy.step2Eyebrow,
            color = EinkDarkGray,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            letterSpacing = 1.2.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Text(
            text = copy.step2Title,
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 22.sp,
            lineHeight = 27.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            NumberedInstructionRow(number = "1", text = copy.step2Rule1)
            val rule2Text = if (copy.step2Rule2Suffix.isBlank()) {
                copy.step2Rule2Prefix
            } else {
                "${copy.step2Rule2Prefix} $SCREENSAVER_RELATIVE_PATH${copy.step2Rule2Suffix}"
            }
            NumberedInstructionRow(number = "2", text = rule2Text)
            NumberedInstructionRow(number = "3", text = copy.step2Rule3)
        }

        InitialCoverStatusStrip(
            hasStoragePermission = hasStoragePermission,
            copy = copy,
            isCoverReady = isCoverReady,
            isNotOwnerConflict = isNotOwnerConflict,
            isGeneratingStarter = isGeneratingStarter,
            starterError = starterError,
            starterSourceNote = starterSourceNote,
            starterThumbnail = starterThumbnail,
            hasActiveBook = hasActiveBook,
            fileSizeBytes = fileSizeBytes,
            wallpaperSignalState = wallpaperSignalState,
            onRetryGenerateStarter = onRetryGenerateStarter,
            onClearConflictingCover = onClearConflictingCover,
            onGoToStep1 = onGoToStep1
        )

        TactilePrimaryButton(
            text = when {
                !canOpenBooxWallpaper && !needsAccessFirst && !isNotOwnerConflict && starterError == null -> copy.waitCreatingCta
                isNoSignal -> copy.openBooxAgainCta
                else -> copy.openBooxScreensaverCta
            },
            onClick = onOpenBooxSettings,
            enabled = canOpenBooxWallpaper,
            trailingIconRes = if (canOpenBooxWallpaper) R.drawable.ic_arrow_forward else null,
            inverted = isSignalDetected
        )

        TactilePrimaryButton(
            text = when {
                isSignalDetected -> copy.continueToStep3Cta
                hasOpenedBooxSettings -> copy.selectedDoneCta
                else -> copy.alreadySelectedCta
            },
            onClick = onConfirmSelected,
            enabled = canOpenBooxWallpaper,
            leadingIconRes = null,
            inverted = !isSignalDetected
        )
    }
}

@Composable
private fun NumberedInstructionRow(number: String, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(EinkBlack, RectangleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                color = EinkWhite,
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }
        Text(
            text = text,
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun BooxScreensaverMockupCard(copy: OnboardingCopy) {
    TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(EinkWhite, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
        ) {
            Image(
                painter = painterResource(id = R.drawable.onboarding_boox_link_diagram),
                contentDescription = copy.mockupFlowHeader,
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkLightGray)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnboardingStageSync(
    state: BooxCoverUiState,
    copy: OnboardingCopy,
    callbacks: BooxCoverCallbacks,
    isAccessDone: Boolean,
    isLinkDone: Boolean,
    canFinishSetup: Boolean,
    subtextMaxWidthDp: Float = 540f,
    onGoToStep1: () -> Unit,
    onGoToStep2: () -> Unit,
    onFinishOnboarding: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        val isPlayFlavor = state.storageFlavor == "play"
        val density = LocalDensity.current
        val textMeasurer = rememberTextMeasurer()
        val stage3ActionWidth = remember(
            copy.onLabel,
            copy.offLabel,
            copy.batteryCta,
            copy.openAppManagementCta,
            density
        ) {
            val buttonTextStyle = TextStyle(
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                letterSpacing = 0.5.sp
            )
            // Horizontal chrome: 2 * 14.dp padding + 2 * 2.dp border + 3.dp TactileBox shadow + 1.dp rounding slack
            val baseChromeDp = 36.dp
            val iconChromeDp = 21.dp // 6.dp spacer + 15.dp trailing arrow icon
            val toggleMaxPx = maxOf(
                textMeasurer.measure(copy.onLabel, buttonTextStyle).size.width,
                textMeasurer.measure(copy.offLabel, buttonTextStyle).size.width
            )
            val ctaMaxPx = maxOf(
                textMeasurer.measure(copy.batteryCta, buttonTextStyle).size.width,
                textMeasurer.measure(copy.openAppManagementCta, buttonTextStyle).size.width
            )
            with(density) {
                maxOf(
                    toggleMaxPx.toDp() + baseChromeDp,
                    ctaMaxPx.toDp() + baseChromeDp + iconChromeDp,
                    108.dp
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = copy.step3Eyebrow,
                color = EinkDarkGray,
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 1.2.sp,
                textAlign = TextAlign.Center
            )

            Text(
                text = copy.step3Title,
                color = EinkBlack,
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 23.sp,
                lineHeight = 28.sp,
                textAlign = TextAlign.Center
            )

            Text(
                text = copy.step3GithubBody,
                color = EinkDarkGray,
                fontFamily = AtkinsonHyperlegible,
                fontSize = 16.sp,
                lineHeight = 23.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = subtextMaxWidthDp.dp)
            )
        }

        if (state.isAutoSyncSupported) {
            TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkWhite, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = copy.autoSyncTitle,
                            color = EinkBlack,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            letterSpacing = 0.5.sp
                        )
                        Text(
                            text = if (isPlayFlavor) copy.autoSyncPlayBody else copy.autoSyncBody,
                            color = EinkDarkGray,
                            fontFamily = AtkinsonHyperlegible,
                            fontSize = 15.sp,
                            lineHeight = 21.sp
                        )
                    }

                    TactileActionButton(
                        text = if (state.isAutoSyncEnabled) copy.onLabel else copy.offLabel,
                        onClick = { callbacks.onToggleAutoSync(!state.isAutoSyncEnabled) },
                        isInverted = state.isAutoSyncEnabled,
                        modifier = Modifier.width(stage3ActionWidth)
                    )
                }
            }
        }

        val batteryBodyText = if (isPlayFlavor) copy.batteryPlayBody else copy.batteryBody
        if (state.isBatteryOptimizedWhitelisted) {
            TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkWhite, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = copy.batteryTitle,
                            color = EinkBlack,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            letterSpacing = 0.5.sp,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Stage3Badge(
                            text = "✓ ${copy.batteryAllowedBadge}",
                            isInverted = true
                        )
                    }
                    Text(
                        text = batteryBodyText,
                        color = EinkDarkGray,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 15.sp,
                        lineHeight = 21.sp
                    )
                }
            }
        } else {
            Stage3RecommendedActionCard(
                title = copy.batteryTitle,
                badge = copy.batteryRecommendedBadge,
                body = batteryBodyText,
                ctaText = copy.batteryCta,
                ctaModifier = Modifier.width(stage3ActionWidth),
                onClick = callbacks.onOpenBatteryWhitelist
            )
        }

        Stage3RecommendedActionCard(
            title = copy.booxAppFreezeTitle,
            badge = copy.batteryRecommendedBadge,
            body = copy.booxAppFreezeBody,
            note = copy.booxAppFreezeNote,
            ctaText = copy.openAppManagementCta,
            ctaModifier = Modifier.width(stage3ActionWidth),
            onClick = callbacks.onOpenBooxAppManagement
        )

        TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkWhite, RectangleShape)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = copy.naviBallTitle,
                                color = EinkBlack,
                                fontFamily = AtkinsonHyperlegible,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                letterSpacing = 0.5.sp,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            Stage3Badge(
                                text = if (state.isNaviBallSyncEnabled) {
                                    copy.naviBallActiveBadge
                                } else {
                                    copy.naviBallOptionalBadge
                                },
                                isInverted = state.isNaviBallSyncEnabled,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                        Text(
                            text = copy.naviBallBodyOff,
                            color = EinkDarkGray,
                            fontFamily = AtkinsonHyperlegible,
                            fontSize = 15.sp,
                            lineHeight = 21.sp
                        )
                    }

                    TactileActionButton(
                        text = if (state.isNaviBallSyncEnabled) copy.onLabel else copy.offLabel,
                        onClick = { callbacks.onToggleNaviBallSync(!state.isNaviBallSyncEnabled) },
                        isInverted = state.isNaviBallSyncEnabled,
                        modifier = Modifier.width(stage3ActionWidth)
                    )
                }

                if (state.isNaviBallSyncEnabled) {
                    TactileActionButton(
                        text = copy.openNaviBallSettingsCta,
                        onClick = callbacks.onOpenNaviBallSettings,
                        isInverted = false,
                        trailingIconRes = R.drawable.ic_arrow_forward,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EinkWhite, RectangleShape)
                    .border(2.dp, EinkBlack, RectangleShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = copy.quickTileTitle,
                            color = EinkBlack,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            letterSpacing = 0.5.sp,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                        Stage3Badge(
                            text = copy.quickTileBadge,
                            isInverted = false,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }

                    Text(
                        text = copy.quickTileBody,
                        color = EinkDarkGray,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 15.sp,
                        lineHeight = 21.sp
                    )
                }

                TactileActionButton(
                    text = if (state.isQuickTileAdded) copy.tileAddedCta else copy.addTileCta,
                    onClick = callbacks.onAddQuickTile,
                    isInverted = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (!canFinishSetup) {
            TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkWhite, RectangleShape)
                        .border(2.dp, EinkBlack, RectangleShape)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = copy.finishBlockedTitle,
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 0.6.sp
                    )
                    StepPrerequisiteRow(
                        label = copy.step1Tab,
                        done = isAccessDone,
                        doneLabel = copy.stepStatusDone,
                        missingLabel = copy.stepStatusMissing,
                        onClick = onGoToStep1
                    )
                    StepPrerequisiteRow(
                        label = copy.step2Tab,
                        done = isLinkDone,
                        doneLabel = copy.stepStatusDone,
                        missingLabel = copy.stepStatusMissing,
                        onClick = onGoToStep2
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TactileActionButton(
                text = copy.backCta,
                onClick = onGoToStep2,
                isInverted = false,
                modifier = Modifier
                    .widthIn(min = stage3ActionWidth)
                    .defaultMinSize(minHeight = 52.dp)
            )
            TactilePrimaryButton(
                text = copy.finishCta,
                onClick = onFinishOnboarding,
                enabled = canFinishSetup,
                leadingIconRes = R.drawable.ic_check,
                inverted = false,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun Stage3Badge(
    text: String,
    isInverted: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(if (isInverted) EinkBlack else EinkLightGray, RectangleShape)
            .border(1.5.dp, EinkBlack, RectangleShape)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            color = if (isInverted) EinkWhite else EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 10.5.sp,
            letterSpacing = 0.5.sp
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Stage3RecommendedActionCard(
    title: String,
    badge: String,
    body: String,
    ctaText: String,
    note: String? = null,
    ctaModifier: Modifier = Modifier.defaultMinSize(minWidth = 96.dp),
    onClick: () -> Unit
) {
    TactileBox(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(EinkWhite, RectangleShape)
                .border(2.dp, EinkBlack, RectangleShape)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = title,
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    Stage3Badge(
                        text = badge,
                        isInverted = false,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }
                Text(
                    text = body,
                    color = EinkDarkGray,
                    fontFamily = AtkinsonHyperlegible,
                    fontSize = 15.sp,
                    lineHeight = 21.sp
                )
                if (!note.isNullOrBlank()) {
                    Text(
                        text = note,
                        color = EinkDarkGray,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
            }
            TactileActionButton(
                text = ctaText,
                onClick = onClick,
                isInverted = false,
                trailingIconRes = R.drawable.ic_arrow_forward,
                modifier = ctaModifier
            )
        }
    }
}

@Composable
private fun StepPrerequisiteRow(
    label: String,
    done: Boolean,
    doneLabel: String,
    missingLabel: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(EinkWhite, RectangleShape)
            .border(1.dp, EinkBlack, RectangleShape)
            .clickable(enabled = !done, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
        )
        Box(
            modifier = Modifier
                .background(if (done) EinkBlack else EinkWhite, RectangleShape)
                .border(1.dp, EinkBlack, RectangleShape)
                .padding(horizontal = 7.dp, vertical = 2.dp)
        ) {
            Text(
                text = if (done) doneLabel else missingLabel,
                color = if (done) EinkWhite else EinkBlack,
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.Bold,
                fontSize = 10.5.sp,
                letterSpacing = 0.5.sp
            )
        }
    }
}
