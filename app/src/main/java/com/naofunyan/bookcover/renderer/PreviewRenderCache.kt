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
 * Thread-safe, bounded LRU 2-stage in-memory cache for prepared cover previews.
 *
 * - Stage 1 caches the enhanced `displayBitmap` + `EinkEnhancementPlan` per source bitmap,
 *   so toggling margin color (`Auto | White | Black`) or scale mode (`Fit | Fill | Framed`)
 *   reuses the enhanced artwork without re-running tone/clarity processing.
 * - Stage 2 caches the full `PreparedPreviewBitmaps` (including smart margin & blurred backdrop),
 *   so cold-launch pre-warming, tab switches, fullscreen preview, and rapid toggles between
 *   book covers and custom fallback images render in a single frame with zero second E-Ink refresh.
 */
object PreviewRenderCache {

    private const val MAX_ENTRIES = 12

    private data class Stage1Entry(
        val sourceRef: WeakReference<Bitmap>,
        val isColorEink: Boolean,
        val applyEnhancement: Boolean,
        val plan: EinkEnhancementPlan?,
        val displayBitmap: Bitmap
    )

    private data class Stage2Entry(
        val sourceRef: WeakReference<Bitmap>,
        val isColorEink: Boolean,
        val applyEnhancement: Boolean,
        val marginColor: MarginColor,
        val scaleMode: ScaleMode,
        val samplingEdges: MarginSamplingEdges,
        val result: PreparedPreviewBitmaps
    )

    private val stage1Entries = ArrayList<Stage1Entry>()
    private val stage2Entries = ArrayList<Stage2Entry>()

    private fun pruneStage1Locked() {
        stage1Entries.removeAll { entry ->
            val src = entry.sourceRef.get()
            src == null || src.isRecycled || entry.displayBitmap.isRecycled
        }
    }

    private fun pruneStage2Locked() {
        stage2Entries.removeAll { entry ->
            val src = entry.sourceRef.get()
            src == null ||
                src.isRecycled ||
                entry.result.displayBitmap.isRecycled ||
                entry.result.blurredBackdrop?.isRecycled == true
        }
    }

    @Synchronized
    fun peekStage1Display(
        sourceBitmap: Bitmap,
        isColorEink: Boolean,
        applyEnhancement: Boolean
    ): Bitmap? {
        pruneStage1Locked()
        val entry = stage1Entries.firstOrNull { candidate ->
            candidate.sourceRef.get() === sourceBitmap &&
                candidate.isColorEink == isColorEink &&
                candidate.applyEnhancement == applyEnhancement
        }
        return entry?.displayBitmap
    }

    @Synchronized
    fun peek(
        sourceBitmap: Bitmap,
        isColorEink: Boolean,
        applyEnhancement: Boolean,
        marginColor: MarginColor,
        scaleMode: ScaleMode,
        samplingEdges: MarginSamplingEdges = MarginSamplingEdges.ALL
    ): PreparedPreviewBitmaps? {
        pruneStage2Locked()
        val idx = stage2Entries.indexOfFirst { entry ->
            entry.sourceRef.get() === sourceBitmap &&
                entry.isColorEink == isColorEink &&
                entry.applyEnhancement == applyEnhancement &&
                entry.marginColor == marginColor &&
                entry.scaleMode == scaleMode &&
                entry.samplingEdges == samplingEdges
        }
        if (idx < 0) return null
        val entry = stage2Entries.removeAt(idx)
        stage2Entries.add(entry)
        return entry.result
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

        pruneStage1Locked()
        val stage1Idx = stage1Entries.indexOfFirst { entry ->
            entry.sourceRef.get() === sourceBitmap &&
                entry.isColorEink == isColorEink &&
                entry.applyEnhancement == applyEnhancement
        }
        val plan: EinkEnhancementPlan?
        val displayBitmap: Bitmap
        if (stage1Idx >= 0) {
            val hit = stage1Entries.removeAt(stage1Idx)
            stage1Entries.add(hit)
            plan = hit.plan
            displayBitmap = hit.displayBitmap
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
            stage1Entries.add(
                Stage1Entry(
                    sourceRef = WeakReference(sourceBitmap),
                    isColorEink = isColorEink,
                    applyEnhancement = applyEnhancement,
                    plan = plan,
                    displayBitmap = displayBitmap
                )
            )
            while (stage1Entries.size > MAX_ENTRIES) {
                stage1Entries.removeAt(0)
            }
        }

        val smartSpec = if (marginColor == MarginColor.AUTO) {
            EinkImageOptimizer.sampleSmartMargin(
                sourceBitmap = sourceBitmap,
                plan = plan,
                scaleMode = scaleMode,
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
        stage2Entries.add(
            Stage2Entry(
                sourceRef = WeakReference(sourceBitmap),
                isColorEink = isColorEink,
                applyEnhancement = applyEnhancement,
                marginColor = marginColor,
                scaleMode = scaleMode,
                samplingEdges = samplingEdges,
                result = prepared
            )
        )
        while (stage2Entries.size > MAX_ENTRIES) {
            stage2Entries.removeAt(0)
        }
        return prepared
    }

    @Synchronized
    fun clear() {
        stage1Entries.clear()
        stage2Entries.clear()
    }
}
