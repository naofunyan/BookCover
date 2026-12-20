package com.naofunyan.bookcover.renderer

import android.graphics.Bitmap
import android.graphics.Rect
import com.naofunyan.bookcover.preferences.MarginColor
import com.naofunyan.bookcover.preferences.ScaleMode
import java.lang.ref.WeakReference

data class PreparedPreviewBitmaps(
    val displayBitmap: Bitmap,
    val smartMarginSpec: SmartMarginSpec?,
    val blurredBackdrop: Bitmap?
)

/**
 * Thread-safe, single-entry 2-stage in-memory cache for prepared cover previews.
 *
 * - Stage 1 caches the enhanced `displayBitmap` + `EinkEnhancementPlan` for a source bitmap,
 *   so toggling margin color (`Auto | White | Black`) or scale mode (`Fit | Fill | Framed`)
 *   reuses the enhanced artwork without re-running tone/clarity processing.
 * - Stage 2 caches the full `PreparedPreviewBitmaps` (including smart margin & blurred backdrop),
 *   so cold-launch pre-warming, tab switches, and fullscreen preview open render in a single frame
 *   with zero second E-Ink refresh.
 */
object PreviewRenderCache {

    private var stage1SourceRef: WeakReference<Bitmap>? = null
    private var stage1IsColorEink: Boolean = false
    private var stage1ApplyEnhancement: Boolean = false
    private var stage1Plan: EinkEnhancementPlan? = null
    private var stage1DisplayBitmap: Bitmap? = null

    private var stage2SourceRef: WeakReference<Bitmap>? = null
    private var stage2IsColorEink: Boolean = false
    private var stage2ApplyEnhancement: Boolean = false
    private var stage2MarginColor: MarginColor? = null
    private var stage2ScaleMode: ScaleMode? = null
    private var stage2SamplingEdges: MarginSamplingEdges? = null
    private var stage2Result: PreparedPreviewBitmaps? = null

    @Synchronized
    fun peek(
        sourceBitmap: Bitmap,
        isColorEink: Boolean,
        applyEnhancement: Boolean,
        marginColor: MarginColor,
        scaleMode: ScaleMode,
        samplingEdges: MarginSamplingEdges = MarginSamplingEdges.ALL
    ): PreparedPreviewBitmaps? {
        val result = stage2Result ?: return null
        if (stage2SourceRef?.get() !== sourceBitmap) return null
        if (stage2IsColorEink != isColorEink ||
            stage2ApplyEnhancement != applyEnhancement ||
            stage2MarginColor != marginColor ||
            stage2ScaleMode != scaleMode ||
            stage2SamplingEdges != samplingEdges
        ) {
            return null
        }
        if (result.displayBitmap.isRecycled) return null
        if (result.blurredBackdrop?.isRecycled == true) return null
        return result
    }

    @Synchronized
    fun getOrPrepare(
        sourceBitmap: Bitmap,
        isColorEink: Boolean,
        applyEnhancement: Boolean,
        marginColor: MarginColor,
        scaleMode: ScaleMode,
        samplingEdges: MarginSamplingEdges = MarginSamplingEdges.ALL
    ): PreparedPreviewBitmaps {
        peek(sourceBitmap, isColorEink, applyEnhancement, marginColor, scaleMode, samplingEdges)?.let {
            return it
        }

        val plan: EinkEnhancementPlan?
        val displayBitmap: Bitmap
        val cachedStage1Display = stage1DisplayBitmap
        val stage1Hit = stage1SourceRef?.get() === sourceBitmap &&
            stage1IsColorEink == isColorEink &&
            stage1ApplyEnhancement == applyEnhancement &&
            cachedStage1Display != null &&
            !cachedStage1Display.isRecycled

        if (stage1Hit) {
            plan = stage1Plan
            displayBitmap = cachedStage1Display
        } else {
            plan = if (applyEnhancement) {
                val analysis = EinkImageOptimizer.analyzeCover(sourceBitmap)
                EinkImageOptimizer.planEnhancement(analysis, isColorEink).takeUnless { it.isNoOp }
            } else {
                null
            }
            displayBitmap = if (plan != null) {
                val copy = sourceBitmap.copy(Bitmap.Config.ARGB_8888, true)
                EinkImageOptimizer.applyPlanToRegionInPlace(
                    targetBitmap = copy,
                    region = Rect(0, 0, copy.width, copy.height),
                    plan = plan
                )
                copy
            } else {
                sourceBitmap
            }
            stage1SourceRef = WeakReference(sourceBitmap)
            stage1IsColorEink = isColorEink
            stage1ApplyEnhancement = applyEnhancement
            stage1Plan = plan
            stage1DisplayBitmap = displayBitmap
        }

        val smartSpec = if (marginColor == MarginColor.AUTO) {
            EinkImageOptimizer.sampleSmartMargin(
                sourceBitmap = sourceBitmap,
                plan = plan,
                scaleMode = scaleMode,
                isColorEink = isColorEink,
                samplingEdges = samplingEdges
            )
        } else {
            null
        }

        val blurredBackdrop = if (smartSpec is SmartMarginSpec.BlurredBackdrop) {
            EinkImageOptimizer.renderBlurredBackdropBitmap(
                sourceBitmap = sourceBitmap,
                plan = plan,
                isColorEink = isColorEink
            )
        } else {
            null
        }

        val prepared = PreparedPreviewBitmaps(
            displayBitmap = displayBitmap,
            smartMarginSpec = smartSpec,
            blurredBackdrop = blurredBackdrop
        )
        stage2SourceRef = WeakReference(sourceBitmap)
        stage2IsColorEink = isColorEink
        stage2ApplyEnhancement = applyEnhancement
        stage2MarginColor = marginColor
        stage2ScaleMode = scaleMode
        stage2SamplingEdges = samplingEdges
        stage2Result = prepared
        return prepared
    }

    @Synchronized
    fun clear() {
        stage1SourceRef = null
        stage1Plan = null
        stage1DisplayBitmap = null
        stage2SourceRef = null
        stage2MarginColor = null
        stage2ScaleMode = null
        stage2SamplingEdges = null
        stage2Result = null
    }
}
