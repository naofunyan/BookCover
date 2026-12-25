package com.naofunyan.bookcover.renderer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.ReadingProgress
import com.naofunyan.bookcover.preferences.CanvasOrientation
import com.naofunyan.bookcover.preferences.MarginColor
import com.naofunyan.bookcover.preferences.OwnerInfoPosition
import com.naofunyan.bookcover.preferences.ProgressFormat
import com.naofunyan.bookcover.preferences.ProgressOverlayPosition
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.preferences.SyncPreferences
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

data class PlacementRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

enum class OwnerInfoStyle {
    PILL,
    EDITORIAL_BORDERLESS
}

object EinkCanvasRenderer {

    const val FRAMED_INSET_FRACTION = 0.90f

    internal const val TYPOGRAPHIC_INNER_MARGIN_FRACTION = 0.07f
    private const val FLYLEAF_OUTER_MARGIN_FRACTION = 0.060f
    internal const val FLYLEAF_INNER_MARGIN_FRACTION = 0.082f
    private const val FLYLEAF_OUTER_STROKE_FRACTION = 0.0038f
    private const val FLYLEAF_HAIRLINE_STROKE_FRACTION = 0.0018f

    fun normalizeRotationDegrees(degrees: Int): Int =
        SyncPreferences.normalizeRotationDegrees(degrees)

    fun effectiveSourceDimensions(
        srcWidth: Int,
        srcHeight: Int,
        rotationDegrees: Int
    ): Pair<Int, Int> {
        val rot = normalizeRotationDegrees(rotationDegrees)
        return if (rot == 90 || rot == 270) srcHeight to srcWidth else srcWidth to srcHeight
    }

    /**
     * Resolves the output canvas dimensions (width x height) for the device panel given the
     * user's [CanvasOrientation] preference and optional source artwork dimensions + rotation.
     *
     * - [CanvasOrientation.PORTRAIT]: always shortEdge x longEdge
     * - [CanvasOrientation.LANDSCAPE]: always longEdge x shortEdge
     * - [CanvasOrientation.AUTO]: matches the effective (post-rotation) cover orientation
     *   (landscape when effective width > height, portrait otherwise).
     */
    fun resolveCanvasDimensions(
        panelWidth: Int,
        panelHeight: Int,
        canvasOrientation: CanvasOrientation = CanvasOrientation.AUTO,
        srcWidth: Int = 0,
        srcHeight: Int = 0,
        rotationDegrees: Int = 0
    ): Pair<Int, Int> {
        val shortEdge = minOf(panelWidth, panelHeight).coerceAtLeast(1)
        val longEdge = maxOf(panelWidth, panelHeight).coerceAtLeast(1)
        val isLandscape = when (canvasOrientation) {
            CanvasOrientation.PORTRAIT -> false
            CanvasOrientation.LANDSCAPE -> true
            CanvasOrientation.AUTO -> {
                if (srcWidth > 0 && srcHeight > 0) {
                    val (effW, effH) = effectiveSourceDimensions(srcWidth, srcHeight, rotationDegrees)
                    effW > effH
                } else {
                    false
                }
            }
        }
        return if (isLandscape) longEdge to shortEdge else shortEdge to longEdge
    }

    /**
     * Pure function to calculate cover placement geometry.
     * Easily unit-testable on JVM across all Boox screen resolutions and aspect ratios.
     *
     * @param cropOffsetX Horizontal alignment fraction in 0.0f..1.0f (0.0f=left, 0.5f=center, 1.0f=right)
     * @param cropOffsetY Vertical alignment fraction in 0.0f..1.0f (0.0f=top, 0.5f=center, 1.0f=bottom)
     * @param rotationDegrees Clockwise cover rotation in 90-degree increments (0, 90, 180, 270)
     */
    fun computeDestinationRect(
        srcWidth: Int,
        srcHeight: Int,
        dstWidth: Int,
        dstHeight: Int,
        scaleMode: ScaleMode,
        cropOffsetX: Float = 0.5f,
        cropOffsetY: Float = 0.5f,
        rotationDegrees: Int = 0
    ): PlacementRect {
        if (srcWidth <= 0 || srcHeight <= 0 || dstWidth <= 0 || dstHeight <= 0) {
            return PlacementRect(0f, 0f, dstWidth.toFloat(), dstHeight.toFloat())
        }

        val (effSrcW, effSrcH) = effectiveSourceDimensions(srcWidth, srcHeight, rotationDegrees)

        val scale = when (scaleMode) {
            ScaleMode.STRETCH -> return PlacementRect(
                left = 0f,
                top = 0f,
                right = dstWidth.toFloat(),
                bottom = dstHeight.toFloat()
            )
            ScaleMode.FIT_CENTER -> {
                minOf(
                    dstWidth.toFloat() / effSrcW.toFloat(),
                    dstHeight.toFloat() / effSrcH.toFloat()
                )
            }
            ScaleMode.CENTER_CROP -> {
                maxOf(
                    dstWidth.toFloat() / effSrcW.toFloat(),
                    dstHeight.toFloat() / effSrcH.toFloat()
                )
            }
            ScaleMode.FRAMED -> {
                minOf(
                    dstWidth.toFloat() / effSrcW.toFloat(),
                    dstHeight.toFloat() / effSrcH.toFloat()
                ) * FRAMED_INSET_FRACTION
            }
        }

        val renderW = effSrcW * scale
        val renderH = effSrcH * scale

        val clampedX = if (scaleMode == ScaleMode.FRAMED) 0.5f else cropOffsetX.coerceIn(0f, 1f)
        val clampedY = if (scaleMode == ScaleMode.FRAMED) 0.5f else cropOffsetY.coerceIn(0f, 1f)

        val left = (dstWidth - renderW) * clampedX
        val top = (dstHeight - renderH) * clampedY

        return PlacementRect(
            left = left,
            top = top,
            right = left + renderW,
            bottom = top + renderH
        )
    }

    /**
     * Renders a source bitmap onto a target canvas of panelWidth x panelHeight.
     */
    fun renderCover(
        sourceBitmap: Bitmap,
        panelWidth: Int,
        panelHeight: Int,
        scaleMode: ScaleMode,
        marginColor: MarginColor,
        cropOffsetX: Float = 0.5f,
        cropOffsetY: Float = 0.5f,
        rotationDegrees: Int = 0,
        isColorEink: Boolean = false,
        einkEnhancementEnabled: Boolean = false
    ): Bitmap {
        val targetBitmap = createBitmap(panelWidth, panelHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(targetBitmap)

        val normalizedRotation = normalizeRotationDegrees(rotationDegrees)
        val analysis = if (einkEnhancementEnabled) {
            EinkImageOptimizer.analyzeCover(sourceBitmap)
        } else {
            null
        }
        val plan = analysis
            ?.let { EinkImageOptimizer.planEnhancement(it, isColorEink) }
            ?.takeUnless { it.isNoOp }

        val placement = computeDestinationRect(
            srcWidth = sourceBitmap.width,
            srcHeight = sourceBitmap.height,
            dstWidth = panelWidth,
            dstHeight = panelHeight,
            scaleMode = scaleMode,
            cropOffsetX = cropOffsetX,
            cropOffsetY = cropOffsetY,
            rotationDegrees = normalizedRotation
        )

        val marginSpec: SmartMarginSpec?
        val resolvedMarginBgArgb: Int
        when (marginColor) {
            MarginColor.WHITE -> {
                marginSpec = null
                resolvedMarginBgArgb = Color.WHITE
                canvas.drawColor(Color.WHITE)
            }
            MarginColor.BLACK -> {
                marginSpec = null
                resolvedMarginBgArgb = Color.BLACK
                canvas.drawColor(Color.BLACK)
            }
            MarginColor.AUTO -> {
                val samplingEdges = EinkImageOptimizer.resolveTouchingSourceEdges(
                    placement = placement,
                    canvasWidth = panelWidth,
                    canvasHeight = panelHeight,
                    scaleMode = scaleMode,
                    rotationDegrees = normalizedRotation
                )
                val sampled = EinkImageOptimizer.sampleSmartMargin(
                    sourceBitmap = sourceBitmap,
                    plan = plan,
                    scaleMode = scaleMode,
                    samplingEdges = samplingEdges
                )
                marginSpec = sampled
                when (sampled) {
                    is SmartMarginSpec.SolidColor -> {
                        resolvedMarginBgArgb = sampled.argb
                        canvas.drawColor(sampled.argb)
                    }
                    is SmartMarginSpec.BlurredBackdrop -> {
                        resolvedMarginBgArgb = sampled.fallbackArgb
                        canvas.drawColor(sampled.fallbackArgb)
                        val blurred = EinkImageOptimizer.renderBlurredBackdropBitmap(
                            sourceBitmap = sourceBitmap,
                            plan = plan,
                            isColorEink = isColorEink
                        )
                        try {
                            val backdropPlacement = computeDestinationRect(
                                srcWidth = blurred.width,
                                srcHeight = blurred.height,
                                dstWidth = panelWidth,
                                dstHeight = panelHeight,
                                scaleMode = ScaleMode.CENTER_CROP,
                                cropOffsetX = 0.5f,
                                cropOffsetY = 0.5f,
                                rotationDegrees = normalizedRotation
                            )
                            val backdropPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
                            drawBitmapWithRotation(
                                canvas = canvas,
                                bitmap = blurred,
                                placement = backdropPlacement,
                                rotationDegrees = normalizedRotation,
                                paint = backdropPaint
                            )
                        } finally {
                            if (!blurred.isRecycled) {
                                blurred.recycle()
                            }
                        }
                        canvas.drawColor(sampled.scrimArgb)
                    }
                }
            }
        }

        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val enhanceSourceBeforeDraw = plan != null && analysis.hasTrueTransparency
        if (enhanceSourceBeforeDraw) {
            val enhancedSource = sourceBitmap.copy(Bitmap.Config.ARGB_8888, true)
            try {
                EinkImageOptimizer.applyPlanToRegionInPlace(
                    targetBitmap = enhancedSource,
                    region = Rect(0, 0, enhancedSource.width, enhancedSource.height),
                    plan = plan
                )
                drawBitmapWithRotation(
                    canvas = canvas,
                    bitmap = enhancedSource,
                    placement = placement,
                    rotationDegrees = normalizedRotation,
                    paint = paint
                )
            } finally {
                if (!enhancedSource.isRecycled) {
                    enhancedSource.recycle()
                }
            }
        } else {
            drawBitmapWithRotation(
                canvas = canvas,
                bitmap = sourceBitmap,
                placement = placement,
                rotationDegrees = normalizedRotation,
                paint = paint
            )
            if (plan != null) {
                val placementRectInt = Rect(
                    floor(placement.left).toInt(),
                    floor(placement.top).toInt(),
                    ceil(placement.right).toInt(),
                    ceil(placement.bottom).toInt()
                )
                EinkImageOptimizer.applyPlanToRegionInPlace(
                    targetBitmap = targetBitmap,
                    region = placementRectInt,
                    plan = plan
                )
            }
        }

        if (marginSpec is SmartMarginSpec.BlurredBackdrop && scaleMode == ScaleMode.FIT_CENTER) {
            val hairlineStroke = 2f
            val half = hairlineStroke / 2f
            val hairlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = marginSpec.hairlineArgb
                style = Paint.Style.STROKE
                strokeWidth = hairlineStroke
            }
            if (placement.left > 1f) {
                canvas.drawLine(placement.left - half, placement.top, placement.left - half, placement.bottom, hairlinePaint)
            }
            if (placement.right < panelWidth - 1f) {
                canvas.drawLine(placement.right + half, placement.top, placement.right + half, placement.bottom, hairlinePaint)
            }
            if (placement.top > 1f) {
                canvas.drawLine(placement.left, placement.top - half, placement.right, placement.top - half, hairlinePaint)
            }
            if (placement.bottom < panelHeight - 1f) {
                canvas.drawLine(placement.left, placement.bottom + half, placement.right, placement.bottom + half, hairlinePaint)
            }
        }

        if (scaleMode == ScaleMode.FRAMED) {
            val unit = minOf(panelWidth, panelHeight).toFloat()
            val stroke = (unit * 0.003f).coerceAtLeast(2f)
            val offset = stroke * 1.5f
            val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = EinkImageOptimizer.contrastStrokeColor(resolvedMarginBgArgb)
                style = Paint.Style.STROKE
                strokeWidth = stroke
            }
            canvas.drawRect(
                placement.left - offset,
                placement.top - offset,
                placement.right + offset,
                placement.bottom + offset,
                framePaint
            )
        }
        return targetBitmap
    }

    private fun drawBitmapWithRotation(
        canvas: Canvas,
        bitmap: Bitmap,
        placement: PlacementRect,
        rotationDegrees: Int,
        paint: Paint
    ) {
        val srcRect = Rect(0, 0, bitmap.width, bitmap.height)
        if (rotationDegrees == 0) {
            val dstRect = RectF(placement.left, placement.top, placement.right, placement.bottom)
            canvas.drawBitmap(bitmap, srcRect, dstRect, paint)
        } else {
            val cx = (placement.left + placement.right) / 2f
            val cy = (placement.top + placement.bottom) / 2f
            val isSideways = rotationDegrees == 90 || rotationDegrees == 270
            val preW = if (isSideways) placement.height else placement.width
            val preH = if (isSideways) placement.width else placement.height
            canvas.withTranslation(cx, cy) {
                rotate(rotationDegrees.toFloat())
                val preRect = RectF(-preW / 2f, -preH / 2f, preW / 2f, preH / 2f)
                drawBitmap(bitmap, srcRect, preRect, paint)
            }
        }
    }

    @Volatile
    private var cachedTypographicTypefaces: Triple<Typeface?, Typeface?, Typeface?>? = null

    /**
     * Loads the bundled Google Sans Flex font family for typographic cover rendering.
     * Cached once per process to avoid reloading the 3.9 MB variable font on every render.
     * Returns (regular, bold, italic) and gracefully falls back to nulls in headless JVM tests.
     */
    fun loadTypographicTypefaces(context: Context): Triple<Typeface?, Typeface?, Typeface?> {
        cachedTypographicTypefaces?.let { return it }
        return synchronized(this) {
            cachedTypographicTypefaces?.let { return@synchronized it }
            try {
                val appCtx = context.applicationContext ?: context
                val regular = ResourcesCompat.getFont(appCtx, R.font.google_sans_flex)
                val bold = regular?.let { Typeface.create(it, 700, false) }
                val italic = regular?.let { Typeface.create(it, 400, true) }
                Triple(regular, bold, italic).also { loaded ->
                    if (regular != null) {
                        cachedTypographicTypefaces = loaded
                    }
                }
            } catch (_: Exception) {
                Triple(null, null, null)
            }
        }
    }

    /**
     * Procedurally synthesizes a high-contrast minimalist typographic book cover
     * for documents without embedded cover artwork.
     */
    fun renderTypographicCover(
        title: String,
        author: String,
        formatBadge: String,
        panelWidth: Int,
        panelHeight: Int,
        marginColor: MarginColor,
        regularTypeface: Typeface? = null,
        boldTypeface: Typeface? = null,
        italicTypeface: Typeface? = null,
        standbyFallbackLabel: String = "STANDBY",
        badgeFormatPattern: String = "BOOKCOVER • %1\$s",
        untitledDocumentLabel: String = "Untitled Document",
        footerLabel: String = "NEOREADER ACTIVE DOCUMENT"
    ): Bitmap {
        val targetBitmap = createBitmap(panelWidth, panelHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(targetBitmap)

        val isWhiteBg = marginColor != MarginColor.BLACK
        val bgColor = if (isWhiteBg) Color.WHITE else Color.BLACK
        val fgColor = if (isWhiteBg) Color.BLACK else Color.WHITE
        val grayColor = if (isWhiteBg) Color.DKGRAY else Color.LTGRAY

        canvas.drawColor(bgColor)

        // Architectural borders (scaled by short edge so portrait and landscape stay balanced)
        val unit = minOf(panelWidth, panelHeight).toFloat()
        val outerMargin = unit * 0.05f
        val innerMargin = unit * TYPOGRAPHIC_INNER_MARGIN_FRACTION
        val outerStroke = (unit * 0.007f).coerceAtLeast(2f)
        val innerStroke = (unit * 0.002f).coerceAtLeast(1f)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgColor
            style = Paint.Style.STROKE
        }

        // Outer heavy border
        borderPaint.strokeWidth = outerStroke
        canvas.drawRect(
            outerMargin,
            outerMargin,
            panelWidth - outerMargin,
            panelHeight - outerMargin,
            borderPaint
        )

        // Inner thin border
        borderPaint.strokeWidth = innerStroke
        canvas.drawRect(
            innerMargin,
            innerMargin,
            panelWidth - innerMargin,
            panelHeight - innerMargin,
            borderPaint
        )

        // Usable content area inside inner frame
        val contentLeft = innerMargin + unit * 0.06f
        val contentRight = panelWidth - contentLeft
        val contentWidth = (contentRight - contentLeft).toInt().coerceAtLeast(100)

        // 1. Top Format Badge
        val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = grayColor
            textSize = unit * 0.024f
            typeface = boldTypeface ?: Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val badgeText = String.format(
            badgeFormatPattern,
            formatBadge.uppercase(Locale.ROOT).trim().ifEmpty { standbyFallbackLabel }
        )
        val badgeY = innerMargin + panelHeight * 0.08f
        canvas.drawText(badgeText, panelWidth / 2f, badgeY, badgePaint)

        // Decorative short header line
        borderPaint.strokeWidth = innerStroke
        canvas.drawLine(
            panelWidth / 2f - unit * 0.12f,
            badgeY + panelHeight * 0.02f,
            panelWidth / 2f + unit * 0.12f,
            badgeY + panelHeight * 0.02f,
            borderPaint
        )

        // 2. Title Text Layout
        val cleanTitle = title.trim().ifEmpty { untitledDocumentLabel }
        val titleTextSize = when {
            cleanTitle.length < 25 -> unit * 0.060f
            cleanTitle.length < 60 -> unit * 0.048f
            cleanTitle.length < 100 -> unit * 0.038f
            else -> unit * 0.032f
        }

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgColor
            textSize = titleTextSize
            typeface = boldTypeface ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }

        val titleLayout = createStaticLayout(cleanTitle, titlePaint, contentWidth, maxLines = 6)

        // Center title vertically in upper-middle half
        val titleTop = innerMargin + panelHeight * 0.20f
        canvas.withTranslation(contentLeft, titleTop) {
            titleLayout.draw(canvas)
        }

        val titleBottom = titleTop + titleLayout.height

        // 3. Central Divider
        val dividerY = (titleBottom + panelHeight * 0.04f).coerceAtMost(panelHeight * 0.70f)
        borderPaint.strokeWidth = (unit * 0.003f).coerceAtLeast(1f)
        canvas.drawLine(
            panelWidth / 2f - unit * 0.18f,
            dividerY,
            panelWidth / 2f + unit * 0.18f,
            dividerY,
            borderPaint
        )

        // 4. Author Text Layout
        val cleanAuthor = author.trim()
        if (cleanAuthor.isNotEmpty()) {
            val authorPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fgColor
                textSize = unit * 0.034f
                typeface = italicTypeface ?: Typeface.create(Typeface.SERIF, Typeface.ITALIC)
            }
            val authorLayout = createStaticLayout(cleanAuthor, authorPaint, contentWidth, maxLines = 3)
            val authorTop = dividerY + panelHeight * 0.04f
            canvas.withTranslation(contentLeft, authorTop) {
                authorLayout.draw(canvas)
            }
        }

        // 5. Bottom Footer Mark
        if (footerLabel.isNotBlank()) {
            val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = grayColor
                textSize = unit * 0.020f
                typeface = regularTypeface ?: Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                textAlign = Paint.Align.CENTER
            }
            val footerY = panelHeight - innerMargin - panelHeight * 0.04f
            canvas.drawText(footerLabel, panelWidth / 2f, footerY, footerPaint)
        }

        return targetBitmap
    }

    /**
     * Renders a simple, light paper-style starter cover.png so users can easily spot it
     * in Boox Wallpaper Settings while keeping the standby screen calm and editorial
     * until their first NeoReader book cover syncs.
     */
    fun renderStarterOnboardingCover(
        panelWidth: Int,
        panelHeight: Int,
        boldTypeface: Typeface? = null,
        regularTypeface: Typeface? = null,
        headerLabel: String = "BOOKCOVER",
        titleLabel: String = "Ready to Sync",
        subtitleLabel: String = "Open any book in NeoReader\nto display its cover here.",
        footerLabel: String = "INITIAL SCREENSAVER"
    ): Bitmap {
        val targetBitmap = createBitmap(panelWidth, panelHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(targetBitmap)

        val unit = minOf(panelWidth, panelHeight).toFloat()
        val inkBlack = Color.rgb(17, 17, 17)
        val inkCharcoal = Color.rgb(68, 68, 68)
        val inkMuted = Color.rgb(122, 118, 110)
        val ruleWarmGray = Color.rgb(194, 190, 182)
        val paperBg = Color.rgb(248, 246, 241)

        // Warm E-Ink paper background
        canvas.drawColor(paperBg)

        // Clean editorial flyleaf margins & subtle left spine crease
        val innerMargin = unit * FLYLEAF_INNER_MARGIN_FRACTION
        val hairlineStroke = (unit * FLYLEAF_HAIRLINE_STROKE_FRACTION).coerceAtLeast(1.5f)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.SQUARE
            strokeJoin = Paint.Join.MITER
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        val emblemTop = panelHeight * 0.28f
        drawFlyleafFrame(
            canvas = canvas,
            panelWidth = panelWidth,
            panelHeight = panelHeight,
            unit = unit,
            borderColor = inkBlack,
            hairlineColor = ruleWarmGray,
            strokePaint = strokePaint
        )
        drawStarterBookEmblem(
            canvas = canvas,
            panelWidth = panelWidth,
            unit = unit,
            emblemTop = emblemTop,
            hairlineStroke = hairlineStroke,
            strokePaint = strokePaint,
            fillPaint = fillPaint
        )

        val centerX = panelWidth / 2f

        // 1. Quiet editorial header badge + short rule
        val headerY = innerMargin + panelHeight * 0.085f
        val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkCharcoal
            textSize = unit * 0.025f
            typeface = boldTypeface ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.20f
        }
        canvas.drawText(headerLabel, centerX, headerY, headerPaint)

        strokePaint.color = ruleWarmGray
        strokePaint.strokeWidth = hairlineStroke
        val ruleHalf = unit * 0.075f
        val ruleY = headerY + panelHeight * 0.022f
        canvas.drawLine(centerX - ruleHalf, ruleY, centerX + ruleHalf, ruleY, strokePaint)

        // 3. Calm editorial title & subtitle
        val contentWidth = (panelWidth - innerMargin * 2f - unit * 0.12f).toInt().coerceAtLeast(160)
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkBlack
            textSize = unit * 0.060f
            typeface = boldTypeface ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val titleLayout = createStaticLayout(titleLabel, titlePaint, contentWidth)
        val titleTop = panelHeight * 0.47f
        canvas.withTranslation(centerX - contentWidth / 2f, titleTop) {
            titleLayout.draw(canvas)
        }

        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkCharcoal
            textSize = unit * 0.030f
            typeface = regularTypeface ?: Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val subtitleLayout = createStaticLayout(
            text = subtitleLabel,
            paint = subtitlePaint,
            width = contentWidth,
            lineSpacingMultiplier = 1.30f
        )
        val subtitleTop = titleTop + titleLayout.height + panelHeight * 0.028f
        canvas.withTranslation(centerX - contentWidth / 2f, subtitleTop) {
            subtitleLayout.draw(canvas)
        }

        // 4. Clean tactile outlined filename tag: cover.png
        val pillWidth = unit * 0.36f
        val pillHeight = unit * 0.072f
        val pillLeft = centerX - pillWidth / 2f
        val pillTop = panelHeight * 0.72f
        val pillShadow = (unit * 0.0055f).coerceAtLeast(4f)

        fillPaint.color = inkBlack
        canvas.drawRect(
            pillLeft + pillShadow,
            pillTop + pillShadow,
            pillLeft + pillWidth + pillShadow,
            pillTop + pillHeight + pillShadow,
            fillPaint
        )
        fillPaint.color = Color.WHITE
        canvas.drawRect(pillLeft, pillTop, pillLeft + pillWidth, pillTop + pillHeight, fillPaint)
        strokePaint.color = inkBlack
        strokePaint.strokeWidth = (unit * 0.0032f).coerceAtLeast(2.5f)
        canvas.drawRect(pillLeft, pillTop, pillLeft + pillWidth, pillTop + pillHeight, strokePaint)

        val pillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkBlack
            textSize = unit * 0.031f
            typeface = boldTypeface ?: Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val fontMetrics = pillPaint.fontMetrics
        val textCenterY = pillTop + pillHeight / 2f - (fontMetrics.ascent + fontMetrics.descent) / 2f
        canvas.drawText("cover.png", centerX, textCenterY, pillPaint)

        // 5. Quiet footer mark
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkMuted
            textSize = unit * 0.019f
            typeface = regularTypeface ?: Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.14f
        }
        canvas.drawText(
            footerLabel,
            centerX,
            panelHeight - innerMargin - panelHeight * 0.045f,
            footerPaint
        )

        return targetBitmap
    }

    /**
     * Renders an unbranded Pure Typographic Flyleaf Privacy Standby cover:
     * double editorial frame + subtle hairline diamond ornament + centered spaced
     * standby typography + lower hairline rule (zero app branding, illustration,
     * title, author, filename, or progress).
     */
    fun renderPrivacyStandbyCover(
        panelWidth: Int,
        panelHeight: Int,
        marginColor: MarginColor = MarginColor.WHITE,
        regularTypeface: Typeface? = null,
        footerLabel: String = "STANDBY"
    ): Bitmap {
        val targetBitmap = createBitmap(panelWidth, panelHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(targetBitmap)

        val isDark = marginColor == MarginColor.BLACK
        val bgColor = if (isDark) Color.rgb(17, 17, 17) else Color.rgb(248, 246, 241)
        val borderColor = if (isDark) Color.rgb(244, 242, 236) else Color.rgb(17, 17, 17)
        val hairlineColor = if (isDark) Color.rgb(68, 68, 68) else Color.rgb(194, 190, 182)
        val ornamentColor = if (isDark) Color.rgb(194, 190, 182) else Color.rgb(68, 68, 68)
        val labelColor = borderColor

        canvas.drawColor(bgColor)

        val unit = minOf(panelWidth, panelHeight).toFloat()
        val innerMargin = unit * FLYLEAF_INNER_MARGIN_FRACTION
        val ruleStroke = (unit * 0.0034f).coerceAtLeast(3f)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.SQUARE
            strokeJoin = Paint.Join.MITER
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        drawFlyleafFrame(
            canvas = canvas,
            panelWidth = panelWidth,
            panelHeight = panelHeight,
            unit = unit,
            borderColor = borderColor,
            hairlineColor = hairlineColor,
            strokePaint = strokePaint
        )

        val centerX = panelWidth / 2f
        val centerY = panelHeight * 0.485f

        // Upper rule with centered diamond ornament
        val topOrnamentY = centerY - unit * 0.062f
        strokePaint.color = ornamentColor
        strokePaint.strokeWidth = ruleStroke
        canvas.drawLine(centerX - unit * 0.145f, topOrnamentY, centerX - unit * 0.026f, topOrnamentY, strokePaint)
        canvas.drawLine(centerX + unit * 0.026f, topOrnamentY, centerX + unit * 0.145f, topOrnamentY, strokePaint)

        val diamondRadius = (unit * 0.0085f).coerceAtLeast(5.5f)
        val diamondPath = Path().apply {
            moveTo(centerX, topOrnamentY - diamondRadius)
            lineTo(centerX + diamondRadius, topOrnamentY)
            lineTo(centerX, topOrnamentY + diamondRadius)
            lineTo(centerX - diamondRadius, topOrnamentY)
            close()
        }
        fillPaint.color = ornamentColor
        canvas.drawPath(diamondPath, fillPaint)

        // Centered spaced standby typography
        val label = footerLabel.trim().ifEmpty { "STANDBY" }.uppercase(Locale.getDefault())
        val labelTypeface = regularTypeface?.let { Typeface.create(it, 500, false) }
            ?: Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = labelColor
            textSize = unit * 0.030f
            typeface = labelTypeface
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.34f
        }
        val maxLabelWidth = (panelWidth - innerMargin * 2f) * 0.78f
        val measuredWidth = labelPaint.measureText(label)
        if (measuredWidth > maxLabelWidth && measuredWidth > 0f) {
            labelPaint.textSize = labelPaint.textSize * (maxLabelWidth / measuredWidth)
        }
        val fm = labelPaint.fontMetrics
        val baselineY = centerY - (fm.ascent + fm.descent) / 2f
        canvas.drawText(label, centerX, baselineY, labelPaint)

        // Lower subtle rule
        val bottomRuleY = centerY + unit * 0.062f
        strokePaint.color = ornamentColor
        strokePaint.strokeWidth = ruleStroke
        canvas.drawLine(centerX - unit * 0.085f, bottomRuleY, centerX + unit * 0.085f, bottomRuleY, strokePaint)

        return targetBitmap
    }

    private fun drawFlyleafFrame(
        canvas: Canvas,
        panelWidth: Int,
        panelHeight: Int,
        unit: Float,
        borderColor: Int,
        hairlineColor: Int,
        strokePaint: Paint
    ) {
        val outerMargin = unit * FLYLEAF_OUTER_MARGIN_FRACTION
        val innerMargin = unit * FLYLEAF_INNER_MARGIN_FRACTION
        val outerStroke = (unit * FLYLEAF_OUTER_STROKE_FRACTION).coerceAtLeast(3f)
        val hairlineStroke = (unit * FLYLEAF_HAIRLINE_STROKE_FRACTION).coerceAtLeast(1.5f)

        // Outer editorial border
        strokePaint.color = borderColor
        strokePaint.strokeWidth = outerStroke
        canvas.drawRect(
            outerMargin,
            outerMargin,
            panelWidth - outerMargin,
            panelHeight - outerMargin,
            strokePaint
        )

        // Inner quiet hairline frame
        strokePaint.color = hairlineColor
        strokePaint.strokeWidth = hairlineStroke
        canvas.drawRect(
            innerMargin,
            innerMargin,
            panelWidth - innerMargin,
            panelHeight - innerMargin,
            strokePaint
        )
    }

    private fun drawStarterBookEmblem(
        canvas: Canvas,
        panelWidth: Int,
        unit: Float,
        emblemTop: Float,
        hairlineStroke: Float,
        strokePaint: Paint,
        fillPaint: Paint
    ) {
        val borderColor = Color.rgb(17, 17, 17)
        val emblemMutedColor = Color.rgb(122, 118, 110)

        // Minimalist line-art open book emblem
        val centerX = panelWidth / 2f
        val emblemW = unit * 0.24f
        val emblemH = emblemW * 0.72f
        val emblemLeft = centerX - emblemW / 2f
        val emblemRight = centerX + emblemW / 2f
        val emblemBottom = emblemTop + emblemH
        val iconStroke = (unit * 0.0055f).coerceAtLeast(3.5f)

        fillPaint.color = Color.WHITE
        canvas.drawRect(emblemLeft, emblemTop, emblemRight, emblemBottom, fillPaint)

        strokePaint.color = borderColor
        strokePaint.strokeWidth = iconStroke
        canvas.drawRect(emblemLeft, emblemTop, emblemRight, emblemBottom, strokePaint)
        canvas.drawLine(centerX, emblemTop, centerX, emblemBottom, strokePaint)

        strokePaint.color = emblemMutedColor
        strokePaint.strokeWidth = hairlineStroke * 1.4f
        val leftPad = emblemW * 0.11f
        val leftEnd = centerX - emblemW * 0.10f
        for (i in 0..2) {
            val lineY = emblemTop + emblemH * (0.30f + i * 0.19f)
            val endX = if (i == 2) leftEnd - emblemW * 0.10f else leftEnd
            canvas.drawLine(emblemLeft + leftPad, lineY, endX, lineY, strokePaint)
        }

        val rightBoxLeft = centerX + emblemW * 0.11f
        val rightBoxRight = emblemRight - emblemW * 0.11f
        val rightBoxTop = emblemTop + emblemH * 0.24f
        val rightBoxBottom = emblemBottom - emblemH * 0.24f
        strokePaint.color = borderColor
        strokePaint.strokeWidth = (iconStroke * 0.65f).coerceAtLeast(2f)
        canvas.drawRect(rightBoxLeft, rightBoxTop, rightBoxRight, rightBoxBottom, strokePaint)

        fillPaint.color = borderColor
        val tabLeft = centerX + emblemW * 0.06f
        val tabRight = tabLeft + emblemW * 0.09f
        canvas.drawRect(tabLeft, emblemTop, tabRight, emblemTop + emblemH * 0.18f, fillPaint)
    }

    private fun createStaticLayout(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        maxLines: Int = Int.MAX_VALUE,
        lineSpacingMultiplier: Float = 1.15f
    ): StaticLayout {
        val builder = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, lineSpacingMultiplier)
            .setIncludePad(false)
        if (maxLines < Int.MAX_VALUE) {
            builder.setMaxLines(maxLines)
            builder.setEllipsize(TextUtils.TruncateAt.END)
        }
        return builder.build()
    }

    /**
     * Aspect-aware sizing unit for standby overlays (reading progress & owner info).
     * Equals [minOf(width, height)] on 3:4 portrait and all landscape screens (zero change
     * on tablets or Palma landscape), while smoothly scaling up to 1.25x on tall narrow
     * mobile portrait screens (e.g. Palma 824x1648, 9:20 phones).
     */
    internal fun computeOverlayUnit(width: Float, height: Float): Float {
        val shortSide = minOf(width, height)
        if (height <= width) return shortSide
        return (0.8660254f * sqrt(width * height)).coerceIn(shortSide, shortSide * 1.25f)
    }

    /**
     * Pure calculation of the outer bounds occupied by the reading progress overlay.
     * Shared by [renderProgressOverlay] and preview collision avoidance so geometry matches 1:1.
     */
    internal fun computeProgressOverlayBounds(
        canvasWidth: Float,
        canvasHeight: Float,
        progress: ReadingProgress,
        style: ProgressOverlayStyle,
        format: ProgressFormat,
        position: ProgressOverlayPosition = ProgressOverlayPosition.defaultFor(style),
        completeLabel: String = "COMPLETE",
        measureTextSize: (label: String, textSize: Float) -> Pair<Float, Float>
    ): PlacementRect? {
        if (canvasWidth <= 0f || canvasHeight <= 0f) return null
        val shortSide = minOf(canvasWidth, canvasHeight)
        val unit = computeOverlayUnit(canvasWidth, canvasHeight)
        val shadowOffset = (unit * 0.0045f).coerceAtLeast(3f)
        val isComplete = progress.isComplete
        val label = if (isComplete) completeLabel else progress.formatted(format)

        return when (style) {
            ProgressOverlayStyle.EDGE_BAR -> {
                val barThickness = (unit * 0.018f).coerceAtLeast(16f)
                when (position) {
                    ProgressOverlayPosition.LEFT -> PlacementRect(0f, 0f, barThickness, canvasHeight)
                    ProgressOverlayPosition.RIGHT -> PlacementRect(canvasWidth - barThickness, 0f, canvasWidth, canvasHeight)
                    ProgressOverlayPosition.TOP -> PlacementRect(0f, 0f, canvasWidth, barThickness)
                    else -> PlacementRect(0f, canvasHeight - barThickness, canvasWidth, canvasHeight)
                }
            }
            ProgressOverlayStyle.CORNER_PILL -> {
                val textSize = unit * 0.038f
                val (textW, textH) = measureTextSize(label, textSize)
                val padX = unit * 0.028f
                val padY = unit * 0.016f
                val margin = shortSide * 0.035f
                val bottomMargin = maxOf(margin, canvasHeight * 0.052f)
                val boxW = textW + padX * 2f
                val boxH = textH + padY * 2f

                val isLeft = position == ProgressOverlayPosition.TOP_LEFT ||
                    position == ProgressOverlayPosition.MID_LEFT ||
                    position == ProgressOverlayPosition.BOTTOM_LEFT
                val left = if (isLeft) margin else canvasWidth - margin - boxW
                val right = left + boxW

                val top = when (position) {
                    ProgressOverlayPosition.TOP_LEFT,
                    ProgressOverlayPosition.TOP_RIGHT -> margin
                    ProgressOverlayPosition.MID_LEFT,
                    ProgressOverlayPosition.MID_RIGHT -> (canvasHeight - boxH) / 2f
                    else -> canvasHeight - bottomMargin - boxH
                }
                val bottom = top + boxH
                PlacementRect(left, top, right + shadowOffset, bottom + shadowOffset)
            }
            ProgressOverlayStyle.FOOTER -> {
                val isTop = position == ProgressOverlayPosition.TOP
                val layout = computeFooterOverlayLayout(canvasWidth, canvasHeight, isTop)
                PlacementRect(0f, layout.footerTop, canvasWidth, layout.footerBottom)
            }
            ProgressOverlayStyle.BOOKMARK -> {
                val textSize = if (isComplete) unit * 0.025f else unit * 0.033f
                val (textW, textH) = measureTextSize(label, textSize)
                val padX = unit * 0.026f
                val padTop = unit * 0.028f
                val padBottom = unit * 0.022f
                val gap = unit * 0.015f
                val miniBarH = (unit * 0.008f).coerceAtLeast(6f)
                val ribbonW = maxOf(unit * 0.108f, textW + padX * 2f)
                val ribbonH = padTop + textH + gap + miniBarH + padBottom
                val isLeft = position == ProgressOverlayPosition.TOP_LEFT
                val left = if (isLeft) shortSide * 0.055f else canvasWidth - shortSide * 0.055f - ribbonW
                val right = left + ribbonW
                PlacementRect(left, 0f, right + shadowOffset, ribbonH + shadowOffset)
            }
        }
    }

    /**
     * Draws a crisp 1-bit E-Ink reading progress overlay onto the screensaver bitmap.
     * Returns the outer bounds of the rendered overlay for downstream collision avoidance.
     */
    fun renderProgressOverlay(
        bitmap: Bitmap,
        progress: ReadingProgress,
        style: ProgressOverlayStyle,
        format: ProgressFormat,
        position: ProgressOverlayPosition = ProgressOverlayPosition.defaultFor(style),
        boldTypeface: Typeface? = null,
        completeLabel: String = "COMPLETE"
    ): PlacementRect? {
        if (!bitmap.isMutable) return null
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        if (w <= 0f || h <= 0f) return null

        val canvas = Canvas(bitmap)
        val shortSide = minOf(w, h)
        val unit = computeOverlayUnit(w, h)
        val stroke = (unit * 0.003f).coerceAtLeast(2f)
        val shadowOffset = (unit * 0.0045f).coerceAtLeast(3f)
        val isComplete = progress.isComplete
        val label = if (isComplete) completeLabel else progress.formatted(format)
        val effectiveFraction = if (isComplete) 1f else progress.fraction

        val fillWhite = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.style = Paint.Style.FILL
        }
        val fillBlack = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            this.style = Paint.Style.FILL
        }
        val borderBlack = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            this.style = Paint.Style.STROKE
            strokeWidth = stroke
        }
        val typefaceMonoBold = boldTypeface ?: Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)

        return when (style) {
            ProgressOverlayStyle.EDGE_BAR -> {
                val barThickness = (unit * 0.018f).coerceAtLeast(16f)
                if (position == ProgressOverlayPosition.LEFT || position == ProgressOverlayPosition.RIGHT) {
                    val isLeft = position == ProgressOverlayPosition.LEFT
                    val left = if (isLeft) 0f else w - barThickness
                    val right = if (isLeft) barThickness else w
                    canvas.drawRect(left, 0f, right, h, fillWhite)
                    canvas.drawRect(left, h * (1f - effectiveFraction), right, h, fillBlack)
                    val borderX = if (isLeft) right - stroke / 2f else left + stroke / 2f
                    canvas.drawLine(borderX, 0f, borderX, h, borderBlack)
                    PlacementRect(left, 0f, right, h)
                } else {
                    val isTop = position == ProgressOverlayPosition.TOP
                    val top = if (isTop) 0f else h - barThickness
                    val bottom = if (isTop) barThickness else h
                    canvas.drawRect(0f, top, w, bottom, fillWhite)
                    canvas.drawRect(0f, top, w * effectiveFraction, bottom, fillBlack)
                    val borderY = if (isTop) bottom - stroke / 2f else top + stroke / 2f
                    canvas.drawLine(0f, borderY, w, borderY, borderBlack)
                    PlacementRect(0f, top, w, bottom)
                }
            }
            ProgressOverlayStyle.CORNER_PILL -> {
                val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    textSize = unit * 0.038f
                    typeface = typefaceMonoBold
                }
                val padX = unit * 0.028f
                val padY = unit * 0.016f
                val margin = shortSide * 0.035f
                val bottomMargin = maxOf(margin, h * 0.052f)
                val textBounds = Rect()
                textPaint.getTextBounds(label, 0, label.length, textBounds)
                val boxW = textBounds.width() + padX * 2f
                val boxH = textBounds.height() + padY * 2f

                val isLeft = position == ProgressOverlayPosition.TOP_LEFT ||
                    position == ProgressOverlayPosition.MID_LEFT ||
                    position == ProgressOverlayPosition.BOTTOM_LEFT
                val left = if (isLeft) margin else w - margin - boxW
                val right = left + boxW

                val top = when (position) {
                    ProgressOverlayPosition.TOP_LEFT,
                    ProgressOverlayPosition.TOP_RIGHT -> margin
                    ProgressOverlayPosition.MID_LEFT,
                    ProgressOverlayPosition.MID_RIGHT -> (h - boxH) / 2f
                    else -> h - bottomMargin - boxH
                }
                val bottom = top + boxH

                val textX = left + (boxW - textPaint.measureText(label)) / 2f
                val textY = top + boxH / 2f - (textBounds.top + textBounds.bottom) / 2f

                canvas.drawRect(
                    left + shadowOffset,
                    top + shadowOffset,
                    right + shadowOffset,
                    bottom + shadowOffset,
                    fillBlack
                )
                canvas.drawRect(left, top, right, bottom, fillWhite)
                drawInsetBorder(canvas, left, top, right, bottom, borderBlack)
                canvas.drawText(label, textX, textY, textPaint)
                PlacementRect(left, top, right + shadowOffset, bottom + shadowOffset)
            }
            ProgressOverlayStyle.FOOTER -> {
                val isTop = position == ProgressOverlayPosition.TOP
                val layout = computeFooterOverlayLayout(w, h, isTop)
                canvas.drawRect(0f, layout.footerTop, w, layout.footerBottom, fillWhite)
                if (effectiveFraction > 0f) {
                    canvas.drawRect(0f, layout.trackTop, w * effectiveFraction, layout.trackBottom, fillBlack)
                }
                canvas.drawLine(0f, layout.outerBorderY, w, layout.outerBorderY, borderBlack)
                val dividerPaint = Paint(borderBlack).apply { strokeWidth = layout.dividerStroke }
                canvas.drawLine(0f, layout.dividerY, w, layout.dividerY, dividerPaint)

                val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    textSize = unit * 0.033f
                    typeface = typefaceMonoBold
                }
                val padX = shortSide * 0.035f
                val textBounds = Rect()
                textPaint.getTextBounds(label, 0, label.length, textBounds)
                val textWidth = textPaint.measureText(label)
                val textX = w - padX - textWidth
                val labelCenterY = (layout.labelTop + layout.labelBottom) / 2f
                val textY = labelCenterY - (textBounds.top + textBounds.bottom) / 2f
                canvas.drawText(label, textX, textY, textPaint)
                PlacementRect(0f, layout.footerTop, w, layout.footerBottom)
            }
            ProgressOverlayStyle.BOOKMARK -> {
                val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    textSize = if (isComplete) unit * 0.025f else unit * 0.033f
                    typeface = typefaceMonoBold
                }
                val textBounds = Rect()
                textPaint.getTextBounds(label, 0, label.length, textBounds)
                val padX = unit * 0.026f
                val padTop = unit * 0.028f
                val padBottom = unit * 0.022f
                val gap = unit * 0.015f
                val miniBarH = (unit * 0.008f).coerceAtLeast(6f)
                val textWidth = textPaint.measureText(label)
                val ribbonW = maxOf(unit * 0.108f, textWidth + padX * 2f)
                val ribbonH = padTop + textBounds.height() + gap + miniBarH + padBottom
                val isLeft = position == ProgressOverlayPosition.TOP_LEFT
                val left = if (isLeft) shortSide * 0.055f else w - shortSide * 0.055f - ribbonW
                val right = left + ribbonW
                val top = 0f
                val bottom = ribbonH

                canvas.drawRect(
                    left + shadowOffset,
                    top,
                    right + shadowOffset,
                    bottom + shadowOffset,
                    fillBlack
                )
                canvas.drawRect(left, top, right, bottom, fillWhite)
                // Left, bottom, right borders (flush at top edge)
                val half = stroke / 2f
                canvas.drawLine(left + half, top, left + half, bottom, borderBlack)
                canvas.drawLine(right - half, top, right - half, bottom, borderBlack)
                canvas.drawLine(left, bottom - half, right, bottom - half, borderBlack)

                val textX = left + (ribbonW - textWidth) / 2f
                val textY = top + padTop + textBounds.height() - textBounds.bottom.coerceAtLeast(0)
                canvas.drawText(label, textX, textY, textPaint)

                val barLeft = left + padX * 0.8f
                val barRight = right - padX * 0.8f
                val barTop = textY + textBounds.bottom.coerceAtLeast(0) + gap
                val barBottom = barTop + miniBarH
                val thinStroke = (stroke * 0.7f).coerceAtLeast(1.5f)
                val miniBorder = Paint(borderBlack).apply { strokeWidth = thinStroke }
                canvas.drawRect(barLeft, barTop, barRight, barBottom, fillWhite)
                canvas.drawRect(barLeft, barTop, barLeft + (barRight - barLeft) * effectiveFraction, barBottom, fillBlack)
                drawInsetBorder(canvas, barLeft, barTop, barRight, barBottom, miniBorder)
                PlacementRect(left, top, right + shadowOffset, bottom + shadowOffset)
            }
        }
    }

    internal data class OwnerInfoLayout(
        val rect: PlacementRect,
        val displayText: String,
        val textSize: Float,
        val padX: Float,
        val padY: Float,
        val stroke: Float,
        val shadowOffset: Float,
        val style: OwnerInfoStyle,
        val isTopFlushTab: Boolean = false
    )

    internal fun computeOwnerInfoPlacement(
        canvasWidth: Float,
        canvasHeight: Float,
        text: String,
        position: OwnerInfoPosition,
        style: OwnerInfoStyle = OwnerInfoStyle.PILL,
        progressStyle: ProgressOverlayStyle? = null,
        progressPosition: ProgressOverlayPosition? = null,
        progressBounds: PlacementRect? = null,
        progressCardBottomInset: Float = 0f,
        frameInsetFraction: Float = 0f,
        measureTextWidth: (String, Float) -> Float
    ): OwnerInfoLayout? {
        val sanitized = SyncPreferences.sanitizeOwnerInfoText(text)
        if (sanitized.isEmpty() || canvasWidth <= 0f || canvasHeight <= 0f) return null

        val shortSide = minOf(canvasWidth, canvasHeight)
        val unit = computeOverlayUnit(canvasWidth, canvasHeight)
        val gap = (unit * 0.018f).coerceAtLeast(10f)
        val hGutter = shortSide * 0.02f
        val stroke = (unit * 0.0020f).coerceAtLeast(1.5f)
        val shadowOffset = 0f

        val isSameEdgeBookmark = progressBounds != null &&
            progressStyle == ProgressOverlayStyle.BOOKMARK &&
            position == OwnerInfoPosition.TOP &&
            (progressPosition == ProgressOverlayPosition.TOP_LEFT ||
                progressPosition == ProgressOverlayPosition.TOP_RIGHT)

        val useBookmarkTabStyle = isSameEdgeBookmark &&
            style == OwnerInfoStyle.PILL &&
            frameInsetFraction == 0f

        val baseHorizontalInset = if (frameInsetFraction > 0f) {
            shortSide * frameInsetFraction + gap
        } else if (useBookmarkTabStyle) {
            shortSide * 0.055f
        } else {
            shortSide * 0.035f
        }
        var safeLeft = baseHorizontalInset
        var safeRight = canvasWidth - baseHorizontalInset

        if (progressStyle == ProgressOverlayStyle.EDGE_BAR) {
            val defaultBarThickness = (unit * 0.018f).coerceAtLeast(16f)
            when (progressPosition) {
                ProgressOverlayPosition.LEFT -> {
                    val barRight = progressBounds?.right ?: defaultBarThickness
                    safeLeft = maxOf(safeLeft, barRight + gap)
                }
                ProgressOverlayPosition.RIGHT -> {
                    val barLeft = progressBounds?.left ?: (canvasWidth - defaultBarThickness)
                    safeRight = minOf(safeRight, barLeft - gap)
                }
                else -> Unit
            }
        }

        val isSameEdgeCornerPill = progressBounds != null &&
            progressStyle == ProgressOverlayStyle.CORNER_PILL &&
            ((position == OwnerInfoPosition.BOTTOM &&
                (progressPosition == ProgressOverlayPosition.BOTTOM_LEFT ||
                    progressPosition == ProgressOverlayPosition.BOTTOM_RIGHT)) ||
                (position == OwnerInfoPosition.TOP &&
                    (progressPosition == ProgressOverlayPosition.TOP_LEFT ||
                        progressPosition == ProgressOverlayPosition.TOP_RIGHT)))

        var dockSide = 0
        if (progressBounds != null && (isSameEdgeCornerPill || isSameEdgeBookmark)) {
            val minDockWidth = shortSide * 0.28f
            when (progressPosition) {
                ProgressOverlayPosition.BOTTOM_RIGHT,
                ProgressOverlayPosition.TOP_RIGHT -> {
                    val candidateRight = minOf(safeRight, progressBounds.left - gap)
                    if (candidateRight - safeLeft >= minDockWidth) {
                        safeRight = candidateRight
                        dockSide = -1
                    }
                }
                ProgressOverlayPosition.BOTTOM_LEFT,
                ProgressOverlayPosition.TOP_LEFT -> {
                    val candidateLeft = maxOf(safeLeft, progressBounds.right + gap)
                    if (safeRight - candidateLeft >= minDockWidth) {
                        safeLeft = candidateLeft
                        dockSide = 1
                    }
                }
                else -> Unit
            }
        }
        val isTopFlushTab = dockSide != 0 && useBookmarkTabStyle

        if (safeRight <= safeLeft) {
            safeLeft = 0f
            safeRight = canvasWidth.coerceAtLeast(1f)
        }
        val maxBoxWidth = (safeRight - safeLeft).coerceAtLeast(1f)

        val padX = if (style == OwnerInfoStyle.PILL) unit * 0.020f else unit * 0.012f
        val padY = if (style == OwnerInfoStyle.PILL) unit * 0.011f else unit * 0.008f
        val candidateSizes = if (style == OwnerInfoStyle.PILL) {
            listOf(unit * 0.023f, unit * 0.021f, unit * 0.019f, unit * 0.017f)
        } else {
            listOf(unit * 0.020f, unit * 0.018f, unit * 0.016f)
        }

        val maxInnerTextWidth = (maxBoxWidth - padX * 2f).coerceAtLeast(1f)
        var chosenTextSize = candidateSizes.last()
        var displayText = sanitized
        var measuredTextWidth = measureTextWidth(sanitized, chosenTextSize)

        var fitFound = false
        for (size in candidateSizes) {
            val w = measureTextWidth(sanitized, size)
            if (w <= maxInnerTextWidth) {
                chosenTextSize = size
                measuredTextWidth = w
                fitFound = true
                break
            }
        }

        if (!fitFound) {
            chosenTextSize = candidateSizes.last()
            val ellipsis = "…"
            var low = 1
            var high = sanitized.length - 1
            var best = ellipsis
            var bestW = measureTextWidth(ellipsis, chosenTextSize)
            while (low <= high) {
                val mid = (low + high) / 2
                val candidate = sanitized.substring(0, mid).trimEnd() + ellipsis
                val w = measureTextWidth(candidate, chosenTextSize)
                if (w <= maxInnerTextWidth) {
                    best = candidate
                    bestW = w
                    low = mid + 1
                } else {
                    high = mid - 1
                }
            }
            displayText = best
            measuredTextWidth = bestW
        }

        val boxW = (measuredTextWidth + padX * 2f).coerceAtMost(maxBoxWidth)
        val boxH = if (isTopFlushTab) {
            chosenTextSize * 1.25f + padY * 2.25f
        } else {
            chosenTextSize * 1.25f + padY * 2f
        }

        val left = when (dockSide) {
            -1 -> safeLeft
            1 -> (safeRight - boxW).coerceAtLeast(safeLeft)
            else -> {
                val centerX = (safeLeft + safeRight) / 2f
                (centerX - boxW / 2f).coerceIn(safeLeft, (safeRight - boxW).coerceAtLeast(safeLeft))
            }
        }
        val right = left + boxW

        val baseTopMargin = if (frameInsetFraction > 0f) {
            shortSide * frameInsetFraction + gap
        } else {
            shortSide * 0.035f
        }
        val baseBottomMargin = if (frameInsetFraction > 0f) {
            shortSide * frameInsetFraction + gap
        } else {
            maxOf(shortSide * 0.035f, canvasHeight * 0.052f)
        }

        val overlapsHorizontally = progressBounds != null &&
            right > (progressBounds.left - hGutter) &&
            left < (progressBounds.right + hGutter)

        val top: Float
        val bottom: Float
        when {
            dockSide != 0 && isSameEdgeCornerPill -> {
                val cardTop = progressBounds.top
                val cardBottom = (progressBounds.bottom - progressCardBottomInset).coerceAtLeast(cardTop)
                val pillMidY = (cardTop + cardBottom) / 2f
                val effectiveBoxH = if (style == OwnerInfoStyle.PILL && frameInsetFraction == 0f) {
                    maxOf(boxH, cardBottom - cardTop)
                } else {
                    boxH
                }
                val rawTop = pillMidY - effectiveBoxH / 2f
                val minTop = if (frameInsetFraction > 0f) baseTopMargin else 0f
                val maxTop = (if (frameInsetFraction > 0f) {
                    canvasHeight - baseBottomMargin - effectiveBoxH
                } else {
                    canvasHeight - effectiveBoxH
                }).coerceAtLeast(minTop)
                top = rawTop.coerceIn(minTop, maxTop)
                bottom = (top + effectiveBoxH).coerceAtMost(canvasHeight)
            }
            dockSide != 0 && isSameEdgeBookmark -> {
                if (isTopFlushTab) {
                    top = 0f
                    bottom = boxH.coerceAtMost(canvasHeight)
                } else {
                    val maxTop = (canvasHeight - boxH).coerceAtLeast(0f)
                    top = baseTopMargin.coerceIn(0f, maxTop)
                    bottom = (top + boxH).coerceAtMost(canvasHeight)
                }
            }
            position == OwnerInfoPosition.BOTTOM -> {
                var targetBottom = canvasHeight - baseBottomMargin
                if (progressBounds != null && dockSide == 0) {
                    when {
                        progressStyle == ProgressOverlayStyle.EDGE_BAR &&
                            progressPosition == ProgressOverlayPosition.BOTTOM -> {
                            targetBottom = minOf(targetBottom, progressBounds.top - gap)
                        }
                        progressStyle == ProgressOverlayStyle.FOOTER &&
                            progressPosition == ProgressOverlayPosition.BOTTOM -> {
                            targetBottom = minOf(targetBottom, progressBounds.top - gap)
                        }
                        progressStyle == ProgressOverlayStyle.CORNER_PILL &&
                            (progressPosition == ProgressOverlayPosition.BOTTOM_LEFT ||
                                progressPosition == ProgressOverlayPosition.BOTTOM_RIGHT) -> {
                            if (overlapsHorizontally) {
                                targetBottom = minOf(targetBottom, progressBounds.top - gap)
                            }
                        }
                        progressStyle == null && overlapsHorizontally -> {
                            val candidateTop = targetBottom - boxH
                            if (candidateTop < progressBounds.bottom + gap &&
                                targetBottom > progressBounds.top - gap
                            ) {
                                targetBottom = minOf(targetBottom, progressBounds.top - gap)
                            }
                        }
                    }
                }
                val clampedBottom = targetBottom.coerceIn(boxH, canvasHeight.coerceAtLeast(boxH))
                bottom = clampedBottom
                top = (clampedBottom - boxH).coerceAtLeast(0f)
            }
            else -> {
                var targetTop = baseTopMargin
                if (progressBounds != null && dockSide == 0) {
                    when {
                        progressStyle == ProgressOverlayStyle.EDGE_BAR &&
                            progressPosition == ProgressOverlayPosition.TOP -> {
                            targetTop = maxOf(targetTop, progressBounds.bottom + gap)
                        }
                        progressStyle == ProgressOverlayStyle.FOOTER &&
                            progressPosition == ProgressOverlayPosition.TOP -> {
                            targetTop = maxOf(targetTop, progressBounds.bottom + gap)
                        }
                        (progressStyle == ProgressOverlayStyle.CORNER_PILL ||
                            progressStyle == ProgressOverlayStyle.BOOKMARK) &&
                            (progressPosition == ProgressOverlayPosition.TOP_LEFT ||
                                progressPosition == ProgressOverlayPosition.TOP_RIGHT) -> {
                            if (overlapsHorizontally) {
                                targetTop = maxOf(targetTop, progressBounds.bottom + gap)
                            }
                        }
                        progressStyle == null && overlapsHorizontally -> {
                            val candidateBottom = targetTop + boxH
                            if (targetTop < progressBounds.bottom + gap &&
                                candidateBottom > progressBounds.top - gap
                            ) {
                                targetTop = maxOf(targetTop, progressBounds.bottom + gap)
                            }
                        }
                    }
                }
                val maxTop = (canvasHeight - boxH).coerceAtLeast(0f)
                top = targetTop.coerceIn(0f, maxTop)
                bottom = (top + boxH).coerceAtMost(canvasHeight)
            }
        }

        return OwnerInfoLayout(
            rect = PlacementRect(left, top, right, bottom),
            displayText = displayText,
            textSize = chosenTextSize,
            padX = padX,
            padY = padY,
            stroke = stroke,
            shadowOffset = shadowOffset,
            style = style,
            isTopFlushTab = isTopFlushTab
        )
    }

    /**
     * Draws an adaptive single-line "If Found" Owner Info overlay onto the screensaver bitmap.
     * Uses [OwnerInfoStyle.PILL] for busy artwork and [OwnerInfoStyle.EDITORIAL_BORDERLESS]
     * inside minimal/typographic editorial frames.
     */
    fun renderOwnerInfoOverlay(
        bitmap: Bitmap,
        text: String,
        position: OwnerInfoPosition,
        style: OwnerInfoStyle = OwnerInfoStyle.PILL,
        isDarkBackground: Boolean = false,
        progressStyle: ProgressOverlayStyle? = null,
        progressPosition: ProgressOverlayPosition? = null,
        progressBounds: PlacementRect? = null,
        progressHasShadow: Boolean = false,
        frameInsetFraction: Float = 0f,
        regularTypeface: Typeface? = null
    ): PlacementRect? {
        if (!bitmap.isMutable) return null
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        if (w <= 0f || h <= 0f) return null

        val unit = computeOverlayUnit(w, h)
        val baseTypeface = regularTypeface?.let {
            Typeface.create(it, 500, false)
        } ?: Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = baseTypeface
            letterSpacing = if (style == OwnerInfoStyle.EDITORIAL_BORDERLESS) 0.08f else 0.015f
        }

        val progressCardBottomInset = if (
            progressHasShadow &&
            progressStyle == ProgressOverlayStyle.CORNER_PILL
        ) {
            (unit * 0.0045f).coerceAtLeast(3f)
        } else {
            0f
        }

        val layout = computeOwnerInfoPlacement(
            canvasWidth = w,
            canvasHeight = h,
            text = text,
            position = position,
            style = style,
            progressStyle = progressStyle,
            progressPosition = progressPosition,
            progressBounds = progressBounds,
            progressCardBottomInset = progressCardBottomInset,
            frameInsetFraction = frameInsetFraction,
            measureTextWidth = { str, size ->
                textPaint.textSize = size
                textPaint.measureText(str)
            }
        ) ?: return null

        val canvas = Canvas(bitmap)
        val rect = layout.rect
        textPaint.textSize = layout.textSize

        when (style) {
            OwnerInfoStyle.PILL -> {
                val fillWhite = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    this.style = Paint.Style.FILL
                }
                val borderBlack = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    this.style = Paint.Style.STROKE
                    strokeWidth = layout.stroke
                }
                canvas.drawRect(rect.left, rect.top, rect.right, rect.bottom, fillWhite)
                if (layout.isTopFlushTab) {
                    val half = layout.stroke / 2f
                    canvas.drawLine(rect.left + half, rect.top, rect.left + half, rect.bottom, borderBlack)
                    canvas.drawLine(rect.right - half, rect.top, rect.right - half, rect.bottom, borderBlack)
                    canvas.drawLine(rect.left, rect.bottom - half, rect.right, rect.bottom - half, borderBlack)
                } else {
                    drawInsetBorder(canvas, rect.left, rect.top, rect.right, rect.bottom, borderBlack)
                }
                textPaint.color = Color.BLACK
            }
            OwnerInfoStyle.EDITORIAL_BORDERLESS -> {
                textPaint.color = if (isDarkBackground) {
                    Color.rgb(194, 190, 182)
                } else {
                    Color.rgb(68, 68, 68)
                }
            }
        }
        val textWidth = textPaint.measureText(layout.displayText)
        val textX = rect.left + (rect.width - textWidth) / 2f

        val fm = textPaint.fontMetrics
        val textY = rect.top + rect.height / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(layout.displayText, textX, textY, textPaint)

        return rect
    }

    internal data class FooterOverlayLayout(
        val outerStroke: Float,
        val dividerStroke: Float,
        val labelBandHeight: Float,
        val trackHeight: Float,
        val totalHeight: Float,
        val footerTop: Float,
        val footerBottom: Float,
        val trackTop: Float,
        val trackBottom: Float,
        val labelTop: Float,
        val labelBottom: Float,
        val outerBorderY: Float,
        val dividerY: Float
    )

    internal fun computeFooterOverlayLayout(
        width: Float,
        height: Float,
        isTop: Boolean
    ): FooterOverlayLayout {
        val unit = computeOverlayUnit(width, height)
        val outerStroke = (unit * 0.003f).coerceAtLeast(2f)
        val dividerStroke = (outerStroke * 0.65f).coerceAtLeast(1.5f)
        val labelBandHeight = maxOf(height * 0.044f, unit * 0.058f).coerceAtLeast(42f)
        val trackHeight = (unit * 0.0115f).coerceAtLeast(12f)
        val totalHeight = trackHeight + labelBandHeight

        return if (isTop) {
            val footerTop = 0f
            val footerBottom = totalHeight
            val labelTop = 0f
            val labelBottom = labelBandHeight
            val trackTop = labelBottom
            val trackBottom = footerBottom
            FooterOverlayLayout(
                outerStroke = outerStroke,
                dividerStroke = dividerStroke,
                labelBandHeight = labelBandHeight,
                trackHeight = trackHeight,
                totalHeight = totalHeight,
                footerTop = footerTop,
                footerBottom = footerBottom,
                trackTop = trackTop,
                trackBottom = trackBottom,
                labelTop = labelTop,
                labelBottom = labelBottom,
                outerBorderY = trackBottom - outerStroke / 2f,
                dividerY = trackTop + dividerStroke / 2f
            )
        } else {
            val footerTop = height - totalHeight
            val footerBottom = height
            val trackTop = footerTop
            val trackBottom = footerTop + trackHeight
            val labelTop = trackBottom
            val labelBottom = height
            FooterOverlayLayout(
                outerStroke = outerStroke,
                dividerStroke = dividerStroke,
                labelBandHeight = labelBandHeight,
                trackHeight = trackHeight,
                totalHeight = totalHeight,
                footerTop = footerTop,
                footerBottom = footerBottom,
                trackTop = trackTop,
                trackBottom = trackBottom,
                labelTop = labelTop,
                labelBottom = labelBottom,
                outerBorderY = trackTop + outerStroke / 2f,
                dividerY = trackBottom - dividerStroke / 2f
            )
        }
    }

    private fun drawInsetBorder(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        paint: Paint
    ) {
        val half = paint.strokeWidth / 2f
        canvas.drawRect(left + half, top + half, right - half, bottom - half, paint)
    }
}
