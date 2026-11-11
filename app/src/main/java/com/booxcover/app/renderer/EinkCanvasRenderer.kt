package com.booxcover.app.renderer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import com.booxcover.app.preferences.MarginColor
import com.booxcover.app.preferences.ScaleMode

data class PlacementRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

object EinkCanvasRenderer {

    /**
     * Pure function to calculate cover placement geometry.
     * Easily unit-testable on JVM across all Boox screen resolutions and aspect ratios.
     *
     * @param cropOffsetX Horizontal alignment fraction in 0.0f..1.0f (0.0f=left, 0.5f=center, 1.0f=right)
     * @param cropOffsetY Vertical alignment fraction in 0.0f..1.0f (0.0f=top, 0.5f=center, 1.0f=bottom)
     */
    fun computeDestinationRect(
        srcWidth: Int,
        srcHeight: Int,
        dstWidth: Int,
        dstHeight: Int,
        scaleMode: ScaleMode,
        cropOffsetX: Float = 0.5f,
        cropOffsetY: Float = 0.5f
    ): PlacementRect {
        if (srcWidth <= 0 || srcHeight <= 0 || dstWidth <= 0 || dstHeight <= 0) {
            return PlacementRect(0f, 0f, dstWidth.toFloat(), dstHeight.toFloat())
        }

        val scale = when (scaleMode) {
            ScaleMode.FIT_CENTER -> {
                minOf(
                    dstWidth.toFloat() / srcWidth.toFloat(),
                    dstHeight.toFloat() / srcHeight.toFloat()
                )
            }
            ScaleMode.CENTER_CROP -> {
                maxOf(
                    dstWidth.toFloat() / srcWidth.toFloat(),
                    dstHeight.toFloat() / srcHeight.toFloat()
                )
            }
        }

        val renderW = srcWidth * scale
        val renderH = srcHeight * scale

        val clampedX = cropOffsetX.coerceIn(0f, 1f)
        val clampedY = cropOffsetY.coerceIn(0f, 1f)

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
     * Renders a source bitmap onto a normalized portrait canvas of panelWidth x panelHeight.
     */
    fun renderCover(
        sourceBitmap: Bitmap,
        panelWidth: Int,
        panelHeight: Int,
        scaleMode: ScaleMode,
        marginColor: MarginColor,
        cropOffsetX: Float = 0.5f,
        cropOffsetY: Float = 0.5f
    ): Bitmap {
        val targetBitmap = createBitmap(panelWidth, panelHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(targetBitmap)

        val bgColor = if (marginColor == MarginColor.WHITE) Color.WHITE else Color.BLACK
        canvas.drawColor(bgColor)

        val placement = computeDestinationRect(
            srcWidth = sourceBitmap.width,
            srcHeight = sourceBitmap.height,
            dstWidth = panelWidth,
            dstHeight = panelHeight,
            scaleMode = scaleMode,
            cropOffsetX = cropOffsetX,
            cropOffsetY = cropOffsetY
        )

        val srcRect = Rect(0, 0, sourceBitmap.width, sourceBitmap.height)
        val dstRect = RectF(placement.left, placement.top, placement.right, placement.bottom)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

        canvas.drawBitmap(sourceBitmap, srcRect, dstRect, paint)
        return targetBitmap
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
        marginColor: MarginColor
    ): Bitmap {
        val targetBitmap = createBitmap(panelWidth, panelHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(targetBitmap)

        val isWhiteBg = marginColor == MarginColor.WHITE
        val bgColor = if (isWhiteBg) Color.WHITE else Color.BLACK
        val fgColor = if (isWhiteBg) Color.BLACK else Color.WHITE
        val grayColor = if (isWhiteBg) Color.DKGRAY else Color.LTGRAY

        canvas.drawColor(bgColor)

        // Architectural borders
        val outerMargin = panelWidth * 0.05f
        val innerMargin = panelWidth * 0.07f
        val outerStroke = (panelWidth * 0.007f).coerceAtLeast(2f)
        val innerStroke = (panelWidth * 0.002f).coerceAtLeast(1f)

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
        val contentLeft = innerMargin + panelWidth * 0.06f
        val contentRight = panelWidth - contentLeft
        val contentWidth = (contentRight - contentLeft).toInt().coerceAtLeast(100)

        // 1. Top Format Badge
        val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = grayColor
            textSize = panelWidth * 0.024f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val badgeText = "BOOXCOVER • ${formatBadge.uppercase().trim().ifEmpty { "STANDBY" }}"
        val badgeY = innerMargin + panelHeight * 0.08f
        canvas.drawText(badgeText, panelWidth / 2f, badgeY, badgePaint)

        // Decorative short header line
        borderPaint.strokeWidth = innerStroke
        canvas.drawLine(
            panelWidth / 2f - panelWidth * 0.12f,
            badgeY + panelHeight * 0.02f,
            panelWidth / 2f + panelWidth * 0.12f,
            badgeY + panelHeight * 0.02f,
            borderPaint
        )

        // 2. Title Text Layout
        val cleanTitle = title.trim().ifEmpty { "Untitled Document" }
        val titleTextSize = when {
            cleanTitle.length < 25 -> panelWidth * 0.060f
            cleanTitle.length < 60 -> panelWidth * 0.048f
            cleanTitle.length < 100 -> panelWidth * 0.038f
            else -> panelWidth * 0.032f
        }

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgColor
            textSize = titleTextSize
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }

        val titleLayout = createStaticLayout(cleanTitle, titlePaint, contentWidth)

        // Center title vertically in upper-middle half
        val titleTop = innerMargin + panelHeight * 0.20f
        canvas.withTranslation(contentLeft, titleTop) {
            titleLayout.draw(canvas)
        }

        val titleBottom = titleTop + titleLayout.height

        // 3. Central Divider
        val dividerY = (titleBottom + panelHeight * 0.04f).coerceAtMost(panelHeight * 0.70f)
        borderPaint.strokeWidth = (panelWidth * 0.003f).coerceAtLeast(1f)
        canvas.drawLine(
            panelWidth / 2f - panelWidth * 0.18f,
            dividerY,
            panelWidth / 2f + panelWidth * 0.18f,
            dividerY,
            borderPaint
        )

        // 4. Author Text Layout
        val cleanAuthor = author.trim()
        if (cleanAuthor.isNotEmpty()) {
            val authorPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fgColor
                textSize = panelWidth * 0.034f
                typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
            }
            val authorLayout = createStaticLayout(cleanAuthor, authorPaint, contentWidth)
            val authorTop = dividerY + panelHeight * 0.04f
            canvas.withTranslation(contentLeft, authorTop) {
                authorLayout.draw(canvas)
            }
        }

        // 5. Bottom Footer Mark
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = grayColor
            textSize = panelWidth * 0.020f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val footerY = panelHeight - innerMargin - panelHeight * 0.04f
        canvas.drawText("NEOREADER ACTIVE DOCUMENT", panelWidth / 2f, footerY, footerPaint)

        return targetBitmap
    }

    private fun createStaticLayout(text: CharSequence, paint: TextPaint, width: Int): StaticLayout {
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.15f)
            .setIncludePad(false)
            .build()
    }
}
