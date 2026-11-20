package com.booxcover.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.booxcover.app.R
import com.booxcover.app.data.ReadingProgress
import com.booxcover.app.preferences.ProgressFormat
import com.booxcover.app.preferences.ProgressOverlayPosition
import com.booxcover.app.preferences.ProgressOverlayStyle
import com.booxcover.app.preferences.RenderConfig
import com.booxcover.app.ui.theme.AtkinsonHyperlegible
import com.booxcover.app.ui.theme.BrutalistActionButton
import com.booxcover.app.ui.theme.EinkBlack
import com.booxcover.app.ui.theme.EinkDarkGray
import com.booxcover.app.ui.theme.EinkWhite

@Composable
internal fun ReadingProgressControlsCard(
    renderConfig: RenderConfig,
    bookProgress: ReadingProgress?,
    hasActiveBook: Boolean,
    onToggleOverlay: (Boolean) -> Unit,
    onStyleChange: (ProgressOverlayStyle) -> Unit,
    onFormatChange: (ProgressFormat) -> Unit,
    onPositionChange: (ProgressOverlayStyle, ProgressOverlayPosition) -> Unit
) {
    var showStyleModal by remember { mutableStateOf(false) }
    val styles = ProgressOverlayStyle.entries
    val activeStyle = renderConfig.progressOverlayStyle
    val activeIdx = styles.indexOf(activeStyle).coerceAtLeast(0)
    val previewProgress = bookProgress ?: ReadingProgress(
        currentPage = 192,
        totalPages = 300,
        percentage = 64
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(EinkWhite)
            .border(2.dp, EinkBlack, RectangleShape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.progress_card_title),
                color = EinkBlack,
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                letterSpacing = 0.6.sp,
                modifier = Modifier.weight(1f)
            )
            BrutalistConnectedTrack {
                ProgressToggleChip(
                    text = stringResource(R.string.common_off),
                    isSelected = !renderConfig.showProgressOverlay,
                    onClick = { onToggleOverlay(false) }
                )
                BrutalistTrackDivider()
                ProgressToggleChip(
                    text = stringResource(R.string.common_on),
                    isSelected = renderConfig.showProgressOverlay,
                    onClick = { onToggleOverlay(true) }
                )
            }
        }

        if (renderConfig.showProgressOverlay) {
            if (hasActiveBook && bookProgress == null) {
                Text(
                    text = stringResource(R.string.progress_sample_notice),
                    color = EinkBlack,
                    fontFamily = AtkinsonHyperlegible,
                    fontSize = 11.sp,
                    letterSpacing = 0.3.sp
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.progress_style_label),
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = stringResource(R.string.progress_index_of_total, activeIdx + 1, styles.size),
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 11.sp
                    )
                }

                BrutalistConnectedTrack(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .background(EinkWhite)
                            .clickable {
                                val prevIdx = (activeIdx - 1 + styles.size) % styles.size
                                onStyleChange(styles[prevIdx])
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        ChevronStepIcon(directionLeft = true, tint = EinkBlack)
                    }
                    BrutalistTrackDivider()
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(EinkWhite)
                            .clickable { showStyleModal = true }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProgressStyleWireframeIcon(
                                style = activeStyle,
                                tint = EinkBlack,
                                modifier = Modifier.size(width = 16.dp, height = 20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(activeStyle.displayNameRes),
                                color = EinkBlack,
                                fontFamily = AtkinsonHyperlegible,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                letterSpacing = 0.4.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Grid2x2Icon(tint = EinkBlack)
                    }
                    BrutalistTrackDivider()
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .background(EinkWhite)
                            .clickable {
                                val nextIdx = (activeIdx + 1) % styles.size
                                onStyleChange(styles[nextIdx])
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        ChevronStepIcon(directionLeft = false, tint = EinkBlack)
                    }
                }
            }

            val showsText = activeStyle.showsText
            val formatLabelColor = if (showsText) EinkBlack else EinkDarkGray
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.progress_value_format_label),
                        color = formatLabelColor,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = if (showsText) {
                            stringResource(
                                R.string.progress_shows_as,
                                previewProgress.formatted(renderConfig.progressFormat)
                            )
                        } else {
                            stringResource(R.string.progress_na_edge_bar)
                        },
                        color = formatLabelColor,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 11.sp
                    )
                }

                BrutalistConnectedTrack(modifier = Modifier.fillMaxWidth()) {
                    BrutalistSegmentItem(
                        text = stringResource(R.string.progress_format_percent),
                        isSelected = renderConfig.progressFormat == ProgressFormat.PERCENT,
                        enabled = showsText,
                        onClick = { onFormatChange(ProgressFormat.PERCENT) },
                        modifier = Modifier.weight(1f)
                    )
                    BrutalistTrackDivider()
                    BrutalistSegmentItem(
                        text = stringResource(R.string.progress_format_page),
                        isSelected = renderConfig.progressFormat == ProgressFormat.PAGE,
                        enabled = showsText,
                        onClick = { onFormatChange(ProgressFormat.PAGE) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            ProgressPositionDropdownSection(
                activeStyle = activeStyle,
                activePosition = renderConfig.effectiveProgressPosition(activeStyle),
                onSelectPosition = { pos -> onPositionChange(activeStyle, pos) }
            )
        }
    }

    if (showStyleModal) {
        ProgressStylePickerDialog(
            selectedStyle = activeStyle,
            onSelectStyle = { style ->
                onStyleChange(style)
                showStyleModal = false
            },
            onDismiss = { showStyleModal = false }
        )
    }
}

@Composable
private fun ProgressToggleChip(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .background(if (isSelected) EinkBlack else EinkWhite)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (isSelected) EinkWhite else EinkBlack,
            fontFamily = AtkinsonHyperlegible,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            letterSpacing = 0.4.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun ProgressStylePickerDialog(
    selectedStyle: ProgressOverlayStyle,
    onSelectStyle: (ProgressOverlayStyle) -> Unit,
    onDismiss: () -> Unit
) {
    val localizedContext = LocalContext.current
    val localizedConfig = LocalConfiguration.current
    Dialog(onDismissRequest = onDismiss) {
        CompositionLocalProvider(
            LocalContext provides localizedContext,
            LocalConfiguration provides localizedConfig
        ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 4.dp, bottom = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .offset(x = 4.dp, y = 4.dp)
                    .background(EinkBlack)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(2.dp, EinkBlack, RectangleShape)
                    .background(EinkWhite)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkWhite)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.progress_style_label),
                            color = EinkBlack,
                            fontFamily = AtkinsonHyperlegible,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            letterSpacing = 0.6.sp
                        )
                        Text(
                            text = stringResource(R.string.progress_style_modal_subtitle),
                            color = EinkDarkGray,
                            fontFamily = AtkinsonHyperlegible,
                            fontSize = 12.sp,
                            letterSpacing = 0.3.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(EinkWhite, RectangleShape)
                            .border(2.dp, EinkBlack, RectangleShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(12.dp)) {
                            val strokePx = 2.dp.toPx()
                            drawLine(
                                color = EinkBlack,
                                start = Offset(0f, 0f),
                                end = Offset(size.width, size.height),
                                strokeWidth = strokePx
                            )
                            drawLine(
                                color = EinkBlack,
                                start = Offset(size.width, 0f),
                                end = Offset(0f, size.height),
                                strokeWidth = strokePx
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 2.dp, color = EinkBlack)

                val rows = ProgressOverlayStyle.entries.chunked(2)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { style ->
                                val idx = ProgressOverlayStyle.entries.indexOf(style)
                                val isActive = style == selectedStyle
                                val cardBg = EinkWhite

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .padding(end = 2.dp, bottom = 2.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .offset(x = 2.dp, y = 2.dp)
                                            .background(EinkBlack, RectangleShape)
                                    )
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .fillMaxHeight()
                                            .border(2.dp, EinkBlack, RectangleShape)
                                            .background(cardBg)
                                            .clickable { onSelectStyle(style) }
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            ProgressStyleWireframeIcon(
                                                style = style,
                                                tint = EinkBlack,
                                                modifier = Modifier.size(width = 20.dp, height = 24.dp)
                                            )
                                            if (isActive) {
                                                Box(
                                                    modifier = Modifier
                                                        .background(EinkBlack, RectangleShape)
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.progress_style_active_badge),
                                                        color = EinkWhite,
                                                        fontFamily = AtkinsonHyperlegible,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 11.sp,
                                                        letterSpacing = 0.4.sp
                                                    )
                                                }
                                            } else {
                                                Text(
                                                    text = stringResource(R.string.progress_style_index_badge, idx + 1),
                                                    color = EinkDarkGray,
                                                    fontFamily = AtkinsonHyperlegible,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.sp,
                                                    letterSpacing = 0.4.sp
                                                )
                                            }
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(
                                                text = stringResource(style.displayNameRes),
                                                color = EinkBlack,
                                                fontFamily = AtkinsonHyperlegible,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                letterSpacing = 0.4.sp
                                            )
                                            Text(
                                                text = stringResource(style.descriptionRes),
                                                color = EinkBlack,
                                                fontFamily = AtkinsonHyperlegible,
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp
                                            )
                                        }
                                    }
                                }
                            }
                            if (rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 2.dp, color = EinkBlack)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EinkWhite)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.progress_style_modal_hint),
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontSize = 12.sp,
                        letterSpacing = 0.3.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    BrutalistActionButton(
                        text = stringResource(R.string.common_close),
                        isInverted = false,
                        onClick = onDismiss
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun ProgressStyleWireframeIcon(
    style: ProgressOverlayStyle,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val stroke = (size.width * 0.11f).coerceAtLeast(1.5f)
        val half = stroke / 2f
        drawRect(
            color = tint,
            topLeft = Offset(half, half),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(width = stroke)
        )
        when (style) {
            ProgressOverlayStyle.EDGE_BAR -> {
                drawRect(
                    color = tint,
                    topLeft = Offset(size.width * 0.15f, size.height * 0.75f),
                    size = Size(size.width * 0.70f, size.height * 0.13f)
                )
            }
            ProgressOverlayStyle.CORNER_PILL -> {
                drawRect(
                    color = tint,
                    topLeft = Offset(size.width * 0.44f, size.height * 0.65f),
                    size = Size(size.width * 0.38f, size.height * 0.20f)
                )
            }
            ProgressOverlayStyle.FOOTER -> {
                drawRect(
                    color = tint,
                    topLeft = Offset(half, size.height * 0.70f),
                    size = Size(size.width - stroke, size.height * 0.28f)
                )
            }
            ProgressOverlayStyle.BOOKMARK -> {
                drawRect(
                    color = tint,
                    topLeft = Offset(size.width * 0.56f, half),
                    size = Size(size.width * 0.25f, size.height * 0.36f)
                )
            }
        }
    }
}

@Composable
private fun Grid2x2Icon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(14.dp)) {
        val cell = size.width * 0.34f
        val leftX = size.width * 0.08f
        val rightX = size.width - leftX - cell
        val topY = size.height * 0.08f
        val bottomY = size.height - topY - cell
        val sz = Size(cell, cell)
        drawRect(color = tint, topLeft = Offset(leftX, topY), size = sz)
        drawRect(color = tint, topLeft = Offset(rightX, topY), size = sz)
        drawRect(color = tint, topLeft = Offset(leftX, bottomY), size = sz)
        drawRect(color = tint, topLeft = Offset(rightX, bottomY), size = sz)
    }
}

@Composable
private fun ChevronStepIcon(
    directionLeft: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(14.dp)) {
        val p = Path().apply {
            if (directionLeft) {
                moveTo(size.width * 0.68f, size.height * 0.18f)
                lineTo(size.width * 0.32f, size.height * 0.50f)
                lineTo(size.width * 0.68f, size.height * 0.82f)
            } else {
                moveTo(size.width * 0.32f, size.height * 0.18f)
                lineTo(size.width * 0.68f, size.height * 0.50f)
                lineTo(size.width * 0.32f, size.height * 0.82f)
            }
        }
        drawPath(
            path = p,
            color = tint,
            style = Stroke(
                width = (size.width * 0.16f).coerceAtLeast(2f),
                cap = StrokeCap.Square,
                join = StrokeJoin.Miter
            )
        )
    }
}

@Composable
private fun ProgressPositionDropdownSection(
    activeStyle: ProgressOverlayStyle,
    activePosition: ProgressOverlayPosition,
    onSelectPosition: (ProgressOverlayPosition) -> Unit
) {
    val options = remember(activeStyle) { ProgressOverlayPosition.optionsFor(activeStyle) }
    val activeIdx = options.indexOf(activePosition).coerceAtLeast(0)
    var showMenu by remember(activeStyle) { mutableStateOf(false) }
    var triggerWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val gapPx = with(density) { 4.dp.roundToPx() }
    val upwardProvider = remember(gapPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val x = anchorBounds.left
                val aboveY = anchorBounds.top - popupContentSize.height - gapPx
                val y = aboveY.coerceAtLeast(gapPx)
                return IntOffset(x, y)
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.progress_position_label),
                color = EinkBlack,
                fontFamily = AtkinsonHyperlegible,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 0.5.sp
            )
            Text(
                text = stringResource(R.string.progress_index_of_total, activeIdx + 1, options.size),
                color = EinkBlack,
                fontFamily = AtkinsonHyperlegible,
                fontSize = 11.sp
            )
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        triggerWidthPx = coords.size.width
                    }
                    .border(2.dp, EinkBlack, RectangleShape)
                    .background(EinkWhite)
                    .clickable { showMenu = !showMenu }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ProgressPositionWireframeIcon(
                        style = activeStyle,
                        position = activePosition,
                        tint = EinkBlack,
                        modifier = Modifier.size(width = 16.dp, height = 20.dp)
                    )
                    Text(
                        text = stringResource(activePosition.displayNameRes),
                        color = EinkBlack,
                        fontFamily = AtkinsonHyperlegible,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 0.4.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                ChevronUpDownIcon(pointingDown = showMenu, tint = EinkBlack)
            }

            if (showMenu) {
                val menuWidthDp = with(density) { triggerWidthPx.toDp() }
                val optionLabels = options.map { stringResource(it.displayNameRes) }
                Popup(
                    popupPositionProvider = upwardProvider,
                    onDismissRequest = { showMenu = false },
                    properties = PopupProperties(focusable = true)
                ) {
                    Box(
                        modifier = Modifier
                            .then(
                                if (triggerWidthPx > 0) Modifier.width(menuWidthDp + 3.dp)
                                else Modifier.fillMaxWidth()
                            )
                            .padding(end = 3.dp, bottom = 3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .offset(x = 3.dp, y = 3.dp)
                                .background(EinkBlack)
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState())
                                .border(2.dp, EinkBlack, RectangleShape)
                                .background(EinkWhite)
                        ) {
                            options.forEachIndexed { idx, opt ->
                                if (idx > 0) {
                                    HorizontalDivider(thickness = 2.dp, color = EinkBlack)
                                }
                                val isSelected = opt == activePosition
                                val rowBg = if (isSelected) EinkBlack else EinkWhite
                                val rowFg = if (isSelected) EinkWhite else EinkBlack
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(rowBg)
                                        .clickable {
                                            onSelectPosition(opt)
                                            showMenu = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        ProgressPositionWireframeIcon(
                                            style = activeStyle,
                                            position = opt,
                                            tint = rowFg,
                                            modifier = Modifier.size(width = 16.dp, height = 20.dp)
                                        )
                                        Text(
                                            text = optionLabels[idx],
                                            color = rowFg,
                                            fontFamily = AtkinsonHyperlegible,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            letterSpacing = 0.4.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (isSelected) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "✓",
                                            color = rowFg,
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
    }
}

@Composable
private fun ProgressPositionWireframeIcon(
    style: ProgressOverlayStyle,
    position: ProgressOverlayPosition,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val stroke = (size.width * 0.11f).coerceAtLeast(1.5f)
        val half = stroke / 2f
        drawRect(
            color = tint,
            topLeft = Offset(half, half),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(width = stroke)
        )
        when (style) {
            ProgressOverlayStyle.EDGE_BAR -> {
                if (position == ProgressOverlayPosition.LEFT || position == ProgressOverlayPosition.RIGHT) {
                    val x = if (position == ProgressOverlayPosition.LEFT) size.width * 0.12f else size.width * 0.77f
                    drawRect(
                        color = tint,
                        topLeft = Offset(x, size.height * 0.15f),
                        size = Size(size.width * 0.11f, size.height * 0.70f)
                    )
                } else {
                    val y = if (position == ProgressOverlayPosition.TOP) size.height * 0.12f else size.height * 0.77f
                    drawRect(
                        color = tint,
                        topLeft = Offset(size.width * 0.15f, y),
                        size = Size(size.width * 0.70f, size.height * 0.11f)
                    )
                }
            }
            ProgressOverlayStyle.FOOTER -> {
                val y = if (position == ProgressOverlayPosition.TOP) half else size.height * 0.72f
                drawRect(
                    color = tint,
                    topLeft = Offset(half, y),
                    size = Size(size.width - stroke, size.height * 0.26f)
                )
            }
            ProgressOverlayStyle.BOOKMARK -> {
                val x = if (position == ProgressOverlayPosition.TOP_LEFT) size.width * 0.18f else size.width * 0.56f
                drawRect(
                    color = tint,
                    topLeft = Offset(x, half),
                    size = Size(size.width * 0.25f, size.height * 0.36f)
                )
            }
            ProgressOverlayStyle.CORNER_PILL -> {
                val isLeft = position == ProgressOverlayPosition.TOP_LEFT ||
                    position == ProgressOverlayPosition.MID_LEFT ||
                    position == ProgressOverlayPosition.BOTTOM_LEFT
                val x = if (isLeft) size.width * 0.16f else size.width * 0.46f
                val y = when (position) {
                    ProgressOverlayPosition.TOP_LEFT,
                    ProgressOverlayPosition.TOP_RIGHT -> size.height * 0.14f
                    ProgressOverlayPosition.MID_LEFT,
                    ProgressOverlayPosition.MID_RIGHT -> size.height * 0.41f
                    else -> size.height * 0.67f
                }
                drawRect(
                    color = tint,
                    topLeft = Offset(x, y),
                    size = Size(size.width * 0.38f, size.height * 0.19f)
                )
            }
        }
    }
}

@Composable
private fun ChevronUpDownIcon(
    pointingDown: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(14.dp)) {
        val p = Path().apply {
            if (pointingDown) {
                moveTo(size.width * 0.18f, size.height * 0.34f)
                lineTo(size.width * 0.50f, size.height * 0.66f)
                lineTo(size.width * 0.82f, size.height * 0.34f)
            } else {
                moveTo(size.width * 0.18f, size.height * 0.66f)
                lineTo(size.width * 0.50f, size.height * 0.34f)
                lineTo(size.width * 0.82f, size.height * 0.66f)
            }
        }
        drawPath(
            path = p,
            color = tint,
            style = Stroke(
                width = (size.width * 0.16f).coerceAtLeast(2f),
                cap = StrokeCap.Square,
                join = StrokeJoin.Miter
            )
        )
    }
}
