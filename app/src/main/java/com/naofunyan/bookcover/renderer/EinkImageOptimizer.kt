package com.naofunyan.bookcover.renderer

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import androidx.core.graphics.scale
import com.naofunyan.bookcover.preferences.ScaleMode
import java.util.Arrays
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class MarginSamplingEdges {
    ALL,
    LEFT_RIGHT,
    TOP_BOTTOM
}

data class CoverToneAnalysis(
    val p5Luma: Float,
    val p50Luma: Float,
    val p95Luma: Float,
    val nearExtremeRatio: Float,
    val meanSaturation: Float,
    val p90Saturation: Float,
    val hasTrueTransparency: Boolean = false
)

data class EinkEnhancementPlan(
    val isNoOp: Boolean,
    val contrastGain: Float,
    val gamma: Float,
    val vibranceBoost: Float,
    val convertToGrayscale: Boolean,
    val contrastPivot: Float = 128.0f,
    val shadowLift: Float = 0.0f,
    val clarityAmount: Float = 0.0f
)

sealed interface SmartMarginSpec {
    data class SolidColor(val argb: Int) : SmartMarginSpec
    data class BlurredBackdrop(
        val fallbackArgb: Int,
        val scrimArgb: Int,
        val hairlineArgb: Int
    ) : SmartMarginSpec
}

/**
 * Pure-Kotlin, zero-dependency, content-aware E-Ink cover optimizer and smart margin sampler.
 *
 * Uses a fast 64x64 strided sample to classify luminance/saturation, applies post-scale
 * enhancement in 64-row strips (avoiding full-frame bitmap copies), and skips software
 * Floyd-Steinberg dithering so Boox's native EPD controller handles hardware dithering cleanly.
 */
object EinkImageOptimizer {

    private const val ANALYSIS_GRID = 64
    private const val STRIP_HEIGHT = 64
    private const val BLUR_BACKDROP_LONG_EDGE_PX = 48
    private const val BLUR_RADIUS = 2
    private const val BLUR_PASSES = 2
    private const val LOCKED_PREVIEW_BLUR_LONG_EDGE_PX = 120
    private const val LOCKED_PREVIEW_BLUR_PASSES = 3

    private const val BASE_CONTRAST_GAIN_COLOR = 1.08f
    private const val MAX_CONTRAST_GAIN_COLOR = 1.24f
    private const val BASE_CONTRAST_GAIN_BW = 1.10f
    private const val MAX_CONTRAST_GAIN_BW = 1.26f
    private const val MIN_GAMMA_DARK = 0.80f
    private const val MAX_GAMMA_BRIGHT = 1.06f
    private const val MAX_VIBRANCE_BOOST = 0.46f
    private const val BLUR_BACKDROP_EXTRA_VIBRANCE = 0.35f
    private const val CLARITY_AMOUNT_COLOR = 0.55f
    private const val CLARITY_AMOUNT_BW = 0.50f
    private const val CLARITY_NOISE_FLOOR = 3
    private const val MAX_CLARITY_DELTA = 28
    private const val CLARITY_PAD_ROWS = 2
    private const val SAT_DEAD_ZONE_LOW = 0.08f
    private const val SAT_DEAD_ZONE_HIGH = 0.20f
    private const val MINIMALIST_MAX_P90_SATURATION = 0.18f

    private const val SOLID_BORDER_VARIANCE_THRESHOLD = 24.0f
    private const val DOMINANT_EDGE_COLOR_TOLERANCE = 26
    private const val DOMINANT_EDGE_MATCH_THRESHOLD = 0.65f
    private const val BORDER_BAND_START_FRAC = 0.01f
    private const val BORDER_BAND_END_FRAC = 0.035f
    private const val MIN_BORDER_SAMPLES_PER_EDGE = 24

    // Precomputed integer fixed-point LUTs to avoid per-pixel float division & rounding on ART.
    private val INV_MAX_Q12 = IntArray(256).apply {
        for (m in 1..255) {
            this[m] = (255 * 4096 + m / 2) / m
        }
    }

    private val SAT_WEIGHT_Q10 = IntArray(256).apply {
        for (satIdx in 0..255) {
            val sat = satIdx / 255f
            if (sat <= SAT_DEAD_ZONE_LOW) {
                this[satIdx] = 0
            } else {
                val t = ((sat - SAT_DEAD_ZONE_LOW) / (SAT_DEAD_ZONE_HIGH - SAT_DEAD_ZONE_LOW)).coerceIn(0f, 1f)
                val smooth = t * t * (3f - 2f * t)
                this[satIdx] = (smooth * (1f - 0.45f * sat) * 1024f).roundToInt().coerceIn(0, 1024)
            }
        }
    }

    fun analyzeCover(bitmap: Bitmap): CoverToneAnalysis {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) {
            return CoverToneAnalysis(
                p5Luma = 0f,
                p50Luma = 128f,
                p95Luma = 255f,
                nearExtremeRatio = 0f,
                meanSaturation = 0f,
                p90Saturation = 0f,
                hasTrueTransparency = false
            )
        }

        val sampleCols = minOf(w, ANALYSIS_GRID)
        val sampleRows = minOf(h, ANALYSIS_GRID)
        val rowBuffer = IntArray(w)
        val lumaHist = IntArray(256)
        val satHist = IntArray(101)

        var totalSamples = 0
        var nearExtremeCount = 0
        var satSum = 0.0
        var hasTrueTransparency = false

        for (sy in 0 until sampleRows) {
            val y = ((sy.toLong() * (h - 1)) / (sampleRows - 1).coerceAtLeast(1)).toInt()
            bitmap.getPixels(rowBuffer, 0, w, 0, y, w, 1)
            for (sx in 0 until sampleCols) {
                val x = ((sx.toLong() * (w - 1)) / (sampleCols - 1).coerceAtLeast(1)).toInt()
                val argb = rowBuffer[x]
                val a = (argb ushr 24) and 0xFF
                if (a < 250) {
                    hasTrueTransparency = true
                }
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF

                val luma = ((54 * r + 183 * g + 19 * b + 128) shr 8).coerceIn(0, 255)
                lumaHist[luma]++
                if (luma < 18 || luma > 238) {
                    nearExtremeCount++
                }

                val maxC = maxOf(r, g, b)
                val minC = minOf(r, g, b)
                val satIdx = if (maxC > 0) (((maxC - minC) * INV_MAX_Q12[maxC] + 2048) ushr 12).coerceIn(0, 255) else 0
                val satBin = ((satIdx * 100 + 127) / 255).coerceIn(0, 100)
                satHist[satBin]++
                satSum += satIdx
                totalSamples++
            }
        }

        if (totalSamples == 0) {
            return CoverToneAnalysis(0f, 128f, 255f, 0f, 0f, 0f, hasTrueTransparency)
        }

        return CoverToneAnalysis(
            p5Luma = percentileFromHistogram(lumaHist, totalSamples, 0.05f),
            p50Luma = percentileFromHistogram(lumaHist, totalSamples, 0.50f),
            p95Luma = percentileFromHistogram(lumaHist, totalSamples, 0.95f),
            nearExtremeRatio = nearExtremeCount.toFloat() / totalSamples.toFloat(),
            meanSaturation = (satSum / (totalSamples.toDouble() * 255.0)).toFloat().coerceIn(0f, 1f),
            p90Saturation = percentileFromHistogram(satHist, totalSamples, 0.90f) / 100f,
            hasTrueTransparency = hasTrueTransparency
        )
    }

    fun planEnhancement(analysis: CoverToneAnalysis, isColorEink: Boolean): EinkEnhancementPlan {
        val dynamicRange = (analysis.p95Luma - analysis.p5Luma).coerceAtLeast(0f)

        // Minimalist / high-contrast guard: keep crisp monochrome white/black covers untouched,
        // while allowing bright white-background color illustrations to be enhanced on Kaleido 3.
        if (analysis.nearExtremeRatio >= 0.70f &&
            dynamicRange >= 200f &&
            (!isColorEink || analysis.p90Saturation < MINIMALIST_MAX_P90_SATURATION)
        ) {
            return EinkEnhancementPlan(
                isNoOp = true,
                contrastGain = 1.0f,
                gamma = 1.0f,
                vibranceBoost = 0.0f,
                convertToGrayscale = false
            )
        }

        // Shadow-safe gamma lift for dark covers, gentle midtone ink deepening for bright/pastel covers.
        val gamma = when {
            analysis.p50Luma < 130f -> {
                val t = ((130f - analysis.p50Luma) / 95f).coerceIn(0f, 1f)
                (1.0f - (1.0f - MIN_GAMMA_DARK) * t).coerceIn(MIN_GAMMA_DARK, 1.0f)
            }
            analysis.p50Luma > 175f -> {
                val t = ((analysis.p50Luma - 175f) / 65f).coerceIn(0f, 1f)
                (1.0f + (MAX_GAMMA_BRIGHT - 1.0f) * t).coerceIn(1.0f, MAX_GAMMA_BRIGHT)
            }
            else -> 1.0f
        }

        // Shadow-opening lift so dark engravings/armor stay legible on E-Ink without lifting bright covers.
        val shadowLift = if (analysis.p50Luma < 155f || analysis.p5Luma < 50f) {
            val darkFactor = ((155f - analysis.p50Luma) / 105f).coerceIn(0f, 1f)
            val baseShadowFloor = if (analysis.p50Luma < 155f) 0.10f else 0.04f
            (baseShadowFloor + 0.14f * darkFactor).coerceIn(0f, 0.24f)
        } else {
            0.0f
        }

        // Baseline + flatness-scaled contrast curve so E-Ink panels get crisp separation.
        val baseGain = if (isColorEink) BASE_CONTRAST_GAIN_COLOR else BASE_CONTRAST_GAIN_BW
        val maxGain = if (isColorEink) MAX_CONTRAST_GAIN_COLOR else MAX_CONTRAST_GAIN_BW
        val flatness = ((230f - dynamicRange) / 160f).coerceIn(0f, 1f)
        val contrastGain = (baseGain + (maxGain - baseGain) * flatness).coerceIn(baseGain, maxGain)

        // Adaptive vibrance for Kaleido 3 color panels; dead-zone in transformPixel protects neutrals.
        val vibranceBoost = if (isColorEink && analysis.p90Saturation >= SAT_DEAD_ZONE_LOW) {
            val mutedFactor = ((0.60f - analysis.meanSaturation) / 0.45f).coerceIn(0.35f, 1.0f)
            (MAX_VIBRANCE_BOOST * mutedFactor).coerceIn(0f, MAX_VIBRANCE_BOOST)
        } else {
            0.0f
        }

        val clarityAmount = if (isColorEink) CLARITY_AMOUNT_COLOR else CLARITY_AMOUNT_BW
        val convertToGrayscale = false

        val liftedPivot = (255.0 * (analysis.p50Luma.coerceIn(1f, 254f).toDouble() / 255.0).pow(gamma.toDouble()))
            .toFloat()
            .coerceIn(48f, 176f)

        return EinkEnhancementPlan(
            isNoOp = false,
            contrastGain = contrastGain,
            gamma = gamma,
            vibranceBoost = vibranceBoost,
            convertToGrayscale = convertToGrayscale,
            contrastPivot = liftedPivot,
            shadowLift = shadowLift,
            clarityAmount = clarityAmount
        )
    }

    internal fun buildToneLut(plan: EinkEnhancementPlan): IntArray {
        val lut = IntArray(256)
        val gamma = plan.gamma.toDouble()
        val gain = plan.contrastGain.toDouble()
        val pivot = plan.contrastPivot.toDouble()
        val shadowLift = plan.shadowLift.toDouble()
        lut[0] = 0
        lut[255] = 255
        for (i in 1..254) {
            val x = i.toDouble() / 255.0
            val gammaOut = 255.0 * x.pow(gamma)
            val contrasted = (gammaOut - pivot) * gain + pivot
            val shadowOpen = 255.0 * shadowLift * x * (1.0 - x) * (1.0 - x) * 2.5
            val combined = if (shadowLift > 0.0 && i < 140) {
                maxOf(contrasted + shadowOpen, i.toDouble() + shadowOpen * 0.45)
            } else {
                contrasted + shadowOpen
            }
            lut[i] = combined.roundToInt().coerceIn(0, 255)
        }
        return lut
    }

    private fun transformPixelFast(
        argb: Int,
        lut: IntArray,
        convertToGrayscale: Boolean,
        vibranceBoostQ10: Int
    ): Int {
        val a = (argb ushr 24) and 0xFF
        val r = lut[(argb ushr 16) and 0xFF]
        val g = lut[(argb ushr 8) and 0xFF]
        val b = lut[argb and 0xFF]

        if (convertToGrayscale) {
            val y = ((54 * r + 183 * g + 19 * b + 128) shr 8).coerceIn(0, 255)
            return (a shl 24) or (y shl 16) or (y shl 8) or y
        }

        if (vibranceBoostQ10 <= 0) {
            return (a shl 24) or (r shl 16) or (g shl 8) or b
        }

        val maxC = maxOf(r, g, b)
        val minC = minOf(r, g, b)
        val diff = maxC - minC
        if (diff * 100 <= maxC * 8) {
            return (a shl 24) or (r shl 16) or (g shl 8) or b
        }

        val satIdx = ((diff * INV_MAX_Q12[maxC] + 2048) ushr 12).coerceIn(0, 255)
        val weightQ10 = SAT_WEIGHT_Q10[satIdx]
        if (weightQ10 <= 0) {
            return (a shl 24) or (r shl 16) or (g shl 8) or b
        }

        val boostQ10 = 1024 + ((vibranceBoostQ10 * weightQ10) ushr 10)
        val luma = (54 * r + 183 * g + 19 * b + 128) shr 8
        val nr = (luma + (((r - luma) * boostQ10 + 512) shr 10)).coerceIn(0, 255)
        val ng = (luma + (((g - luma) * boostQ10 + 512) shr 10)).coerceIn(0, 255)
        val nb = (luma + (((b - luma) * boostQ10 + 512) shr 10)).coerceIn(0, 255)
        return (a shl 24) or (nr shl 16) or (ng shl 8) or nb
    }

    internal fun transformPixel(argb: Int, plan: EinkEnhancementPlan?, lut: IntArray? = null): Int {
        if (plan == null || plan.isNoOp) return argb
        val activeLut = lut ?: buildToneLut(plan)
        val vibranceBoostQ10 = if (plan.vibranceBoost > 0f) {
            (plan.vibranceBoost * 1024f).roundToInt()
        } else {
            0
        }
        return transformPixelFast(argb, activeLut, plan.convertToGrayscale, vibranceBoostQ10)
    }

    /**
     * Applies [plan] in place strictly inside [region] (clamped to [targetBitmap] bounds),
     * processing 64 rows at a time to avoid allocating a full-frame pixel buffer.
     */
    fun applyPlanToRegionInPlace(
        targetBitmap: Bitmap,
        region: Rect,
        plan: EinkEnhancementPlan
    ) {
        if (plan.isNoOp || !targetBitmap.isMutable) return
        val bw = targetBitmap.width
        val bh = targetBitmap.height
        if (bw <= 0 || bh <= 0) return

        val left = region.left.coerceIn(0, bw)
        val top = region.top.coerceIn(0, bh)
        val right = region.right.coerceIn(0, bw)
        val bottom = region.bottom.coerceIn(0, bh)
        val regionW = right - left
        val regionH = bottom - top
        if (regionW <= 0 || regionH <= 0) return

        val lut = buildToneLut(plan)
        val convertToGrayscale = plan.convertToGrayscale
        val vibranceBoostQ10 = if (plan.vibranceBoost > 0f) {
            (plan.vibranceBoost * 1024f).roundToInt()
        } else {
            0
        }
        val stripRows = minOf(STRIP_HEIGHT, regionH)

        if (plan.clarityAmount <= 0.001f || regionW < 3 || regionH < 3) {
            val buffer = IntArray(regionW * stripRows)
            var y = top
            while (y < bottom) {
                val h = minOf(STRIP_HEIGHT, bottom - y)
                targetBitmap.getPixels(buffer, 0, regionW, left, y, regionW, h)
                val count = regionW * h
                for (i in 0 until count) {
                    buffer[i] = transformPixelFast(buffer[i], lut, convertToGrayscale, vibranceBoostQ10)
                }
                targetBitmap.setPixels(buffer, 0, regionW, left, y, regionW, h)
                y += h
            }
            return
        }

        // Zero-seam 64-row strip transform + luminance-only 5x5 unsharp/clarity pass
        val clarityQ10 = (plan.clarityAmount * 1024f).roundToInt()
        val pad = CLARITY_PAD_ROWS
        val maxWorkRows = stripRows + pad * 2
        val workPixels = IntArray(regionW * maxWorkRows)
        val carryTopPixels = IntArray(regionW * pad)
        val carryLuma = IntArray(regionW * maxWorkRows)
        val blurTemp = IntArray(regionW * maxWorkRows)
        val blurLuma = IntArray(regionW * maxWorkRows)
        val outPixels = IntArray(regionW * stripRows)
        val readRowBuf = IntArray(regionW * (stripRows + pad))

        var y = top
        while (y < bottom) {
            val h = minOf(STRIP_HEIGHT, bottom - y)
            val bottomLookahead = minOf(pad, bottom - (y + h))
            val readH = h + bottomLookahead
            val readCount = regionW * readH

            targetBitmap.getPixels(readRowBuf, 0, regionW, left, y, regionW, readH)
            for (i in 0 until readCount) {
                readRowBuf[i] = transformPixelFast(readRowBuf[i], lut, convertToGrayscale, vibranceBoostQ10)
            }

            // Fill top padding rows
            if (y == top) {
                for (k in 0 until pad) {
                    System.arraycopy(readRowBuf, 0, workPixels, k * regionW, regionW)
                }
            } else {
                System.arraycopy(carryTopPixels, 0, workPixels, 0, pad * regionW)
            }

            // Fill current strip rows
            System.arraycopy(readRowBuf, 0, workPixels, pad * regionW, h * regionW)

            // Fill bottom padding rows
            for (k in 0 until pad) {
                val srcRowIdx = if (bottomLookahead > 0) {
                    h + minOf(k, bottomLookahead - 1)
                } else {
                    h - 1
                }
                System.arraycopy(
                    readRowBuf,
                    srcRowIdx * regionW,
                    workPixels,
                    (pad + h + k) * regionW,
                    regionW
                )
            }

            // Save last `pad` transformed rows of the current strip for next strip's top overlap
            val carryStartRow = pad + h - pad
            System.arraycopy(workPixels, carryStartRow * regionW, carryTopPixels, 0, pad * regionW)

            val workH = pad + h + pad
            val workCount = regionW * workH
            for (i in 0 until workCount) {
                val p = workPixels[i]
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                carryLuma[i] = (54 * r + 183 * g + 19 * b) shr 8
            }

            // 2-pass separable [1, 2, 1] >> 2 Gaussian blur on luminance only (5x5 effective support)
            gaussianBlur121Horizontal(carryLuma, blurTemp, regionW, workH)
            gaussianBlur121Vertical(blurTemp, blurLuma, regionW, workH)
            gaussianBlur121Horizontal(blurLuma, blurTemp, regionW, workH)
            gaussianBlur121Vertical(blurTemp, blurLuma, regionW, workH)

            for (r in 0 until h) {
                val workRowOffset = (pad + r) * regionW
                val outRowOffset = r * regionW
                for (x in 0 until regionW) {
                    val idx = workRowOffset + x
                    val p = workPixels[idx]
                    val diff = carryLuma[idx] - blurLuma[idx]
                    if (abs(diff) >= CLARITY_NOISE_FLOOR) {
                        val delta = ((diff * clarityQ10 + 512) shr 10).coerceIn(-MAX_CLARITY_DELTA, MAX_CLARITY_DELTA)
                        val a = (p ushr 24) and 0xFF
                        val cr = (((p ushr 16) and 0xFF) + delta).coerceIn(0, 255)
                        val cg = (((p ushr 8) and 0xFF) + delta).coerceIn(0, 255)
                        val cb = ((p and 0xFF) + delta).coerceIn(0, 255)
                        outPixels[outRowOffset + x] = (a shl 24) or (cr shl 16) or (cg shl 8) or cb
                    } else {
                        outPixels[outRowOffset + x] = p
                    }
                }
            }

            targetBitmap.setPixels(outPixels, 0, regionW, left, y, regionW, h)
            y += h
        }
    }

    private fun gaussianBlur121Horizontal(src: IntArray, dst: IntArray, w: Int, h: Int) {
        val maxX = w - 1
        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                val xl = if (x > 0) x - 1 else 0
                val xr = if (x < maxX) x + 1 else maxX
                dst[rowOffset + x] = (src[rowOffset + xl] + (src[rowOffset + x] shl 1) + src[rowOffset + xr]) shr 2
            }
        }
    }

    private fun gaussianBlur121Vertical(src: IntArray, dst: IntArray, w: Int, h: Int) {
        val maxY = h - 1
        for (y in 0 until h) {
            val yt = (if (y > 0) y - 1 else 0) * w
            val yc = y * w
            val yb = (if (y < maxY) y + 1 else maxY) * w
            for (x in 0 until w) {
                dst[yc + x] = (src[yt + x] + (src[yc + x] shl 1) + src[yb + x]) shr 2
            }
        }
    }

    /**
     * Resolves which source bitmap edges actually touch visible margins after placement and rotation.
     */
    fun resolveTouchingSourceEdges(
        placement: PlacementRect,
        canvasWidth: Int,
        canvasHeight: Int,
        scaleMode: ScaleMode,
        rotationDegrees: Int
    ): MarginSamplingEdges {
        if (scaleMode == ScaleMode.FRAMED) return MarginSamplingEdges.ALL
        val hasHorizontalMargins = placement.left > 1f || placement.right < canvasWidth - 1f
        val hasVerticalMargins = placement.top > 1f || placement.bottom < canvasHeight - 1f
        val isSideways = EinkCanvasRenderer.normalizeRotationDegrees(rotationDegrees).let {
            it == 90 || it == 270
        }
        return when {
            hasHorizontalMargins && !hasVerticalMargins -> {
                if (isSideways) MarginSamplingEdges.TOP_BOTTOM else MarginSamplingEdges.LEFT_RIGHT
            }
            hasVerticalMargins && !hasHorizontalMargins -> {
                if (isSideways) MarginSamplingEdges.LEFT_RIGHT else MarginSamplingEdges.TOP_BOTTOM
            }
            else -> MarginSamplingEdges.ALL
        }
    }

    /**
     * Samples a percentage-based inward perimeter band (`1%..3.5%`, clamped >= 2px) from
     * [sourceBitmap] and maps pixels through [plan] so solid `AUTO` margins match enhanced
     * cover edges with zero visible seam while ignoring thin outer scanner trim lines.
     */
    fun sampleSmartMargin(
        sourceBitmap: Bitmap,
        plan: EinkEnhancementPlan?,
        scaleMode: ScaleMode,
        samplingEdges: MarginSamplingEdges = MarginSamplingEdges.ALL
    ): SmartMarginSpec {
        val w = sourceBitmap.width
        val h = sourceBitmap.height
        if (w <= 0 || h <= 0) {
            return SmartMarginSpec.SolidColor(Color.WHITE)
        }

        val activePlan = plan?.takeUnless { it.isNoOp }
        val lut = activePlan?.let(::buildToneLut)

        val insetXStart = maxOf(2, (w * BORDER_BAND_START_FRAC).roundToInt())
            .coerceAtMost(((w - 1) / 2).coerceAtLeast(0))
        val insetXEnd = maxOf(insetXStart, (w * BORDER_BAND_END_FRAC).roundToInt())
            .coerceAtMost(((w - 1) / 2).coerceAtLeast(0))
        val insetYStart = maxOf(2, (h * BORDER_BAND_START_FRAC).roundToInt())
            .coerceAtMost(((h - 1) / 2).coerceAtLeast(0))
        val insetYEnd = maxOf(insetYStart, (h * BORDER_BAND_END_FRAC).roundToInt())
            .coerceAtMost(((h - 1) / 2).coerceAtLeast(0))

        // Sample the midpoint of the inward band on all 4 sides, avoiding outer 1% trim lines.
        val sampleBandX = ((insetXStart + insetXEnd) / 2).coerceIn(0, (w - 1) / 2)
        val sampleBandY = ((insetYStart + insetYEnd) / 2).coerceIn(0, (h - 1) / 2)

        val xMin = sampleBandX
        val xMax = (w - 1 - sampleBandX).coerceAtLeast(xMin)
        val yMin = sampleBandY
        val yMax = (h - 1 - sampleBandY).coerceAtLeast(yMin)

        val hSteps = minOf(maxOf(MIN_BORDER_SAMPLES_PER_EDGE, xMax - xMin + 1), (xMax - xMin + 1).coerceAtLeast(1))
        val vSteps = minOf(maxOf(MIN_BORDER_SAMPLES_PER_EDGE, yMax - yMin + 1), (yMax - yMin + 1).coerceAtLeast(1))

        val maxSamples = hSteps * 2 + vSteps * 2
        val rValues = IntArray(maxSamples)
        val gValues = IntArray(maxSamples)
        val bValues = IntArray(maxSamples)
        var sampleCount = 0

        val vibranceBoostQ10 = if (activePlan != null && activePlan.vibranceBoost > 0f) {
            (activePlan.vibranceBoost * 1024f).roundToInt()
        } else {
            0
        }
        val convertGray = activePlan?.convertToGrayscale ?: false

        fun collectPixel(rawArgb: Int) {
            val a = (rawArgb ushr 24) and 0xFF
            if (a < 128) return
            val enhanced = if (activePlan != null && lut != null) {
                transformPixelFast(rawArgb, lut, convertGray, vibranceBoostQ10)
            } else {
                rawArgb
            }
            val r = (enhanced ushr 16) and 0xFF
            val g = (enhanced ushr 8) and 0xFF
            val b = enhanced and 0xFF
            rValues[sampleCount] = r
            gValues[sampleCount] = g
            bValues[sampleCount] = b
            sampleCount++
        }

        val sampleHorizontal = samplingEdges == MarginSamplingEdges.ALL || samplingEdges == MarginSamplingEdges.TOP_BOTTOM
        val sampleVertical = samplingEdges == MarginSamplingEdges.ALL || samplingEdges == MarginSamplingEdges.LEFT_RIGHT

        if (sampleHorizontal) {
            val rowBuffer = IntArray(w)
            // Top band row
            sourceBitmap.getPixels(rowBuffer, 0, w, 0, yMin, w, 1)
            for (i in 0 until hSteps) {
                val x = xMin + ((i.toLong() * (xMax - xMin)) / (hSteps - 1).coerceAtLeast(1)).toInt()
                collectPixel(rowBuffer[x])
            }
            // Bottom band row
            if (yMax != yMin) {
                sourceBitmap.getPixels(rowBuffer, 0, w, 0, yMax, w, 1)
                for (i in 0 until hSteps) {
                    val x = xMin + ((i.toLong() * (xMax - xMin)) / (hSteps - 1).coerceAtLeast(1)).toInt()
                    collectPixel(rowBuffer[x])
                }
            }
        }
        if (sampleVertical) {
            // Left & Right band columns
            val colBuffer = IntArray(h)
            sourceBitmap.getPixels(colBuffer, 0, 1, xMin, 0, 1, h)
            for (i in 0 until vSteps) {
                val y = yMin + ((i.toLong() * (yMax - yMin)) / (vSteps - 1).coerceAtLeast(1)).toInt()
                collectPixel(colBuffer[y])
            }
            if (xMax != xMin) {
                sourceBitmap.getPixels(colBuffer, 0, 1, xMax, 0, 1, h)
                for (i in 0 until vSteps) {
                    val y = yMin + ((i.toLong() * (yMax - yMin)) / (vSteps - 1).coerceAtLeast(1)).toInt()
                    collectPixel(colBuffer[y])
                }
            }
        }

        if (sampleCount == 0) {
            return SmartMarginSpec.SolidColor(Color.WHITE)
        }

        val medianR = medianInt(rValues, sampleCount)
        val medianG = medianInt(gValues, sampleCount)
        val medianB = medianInt(bValues, sampleCount)
        val medianArgb = Color.rgb(medianR, medianG, medianB)

        val inlierR = IntArray(sampleCount)
        val inlierG = IntArray(sampleCount)
        val inlierB = IntArray(sampleCount)
        var inlierCount = 0
        for (i in 0 until sampleCount) {
            val r = rValues[i]
            val g = gValues[i]
            val b = bValues[i]
            val maxDiff = maxOf(abs(r - medianR), abs(g - medianG), abs(b - medianB))
            if (maxDiff <= DOMINANT_EDGE_COLOR_TOLERANCE) {
                inlierR[inlierCount] = r
                inlierG[inlierCount] = g
                inlierB[inlierCount] = b
                inlierCount++
            }
        }
        val dominantMatchRatio = inlierCount.toFloat() / sampleCount.toFloat()
        val solidArgb = if (inlierCount > 0) {
            Color.rgb(medianInt(inlierR, inlierCount), medianInt(inlierG, inlierCount), medianInt(inlierB, inlierCount))
        } else {
            medianArgb
        }

        if (scaleMode == ScaleMode.FRAMED) {
            return SmartMarginSpec.SolidColor(solidArgb)
        }

        val stdDev = combinedRgbStdDev(rValues, gValues, bValues, sampleCount)
        if (stdDev <= SOLID_BORDER_VARIANCE_THRESHOLD || dominantMatchRatio >= DOMINANT_EDGE_MATCH_THRESHOLD) {
            return SmartMarginSpec.SolidColor(solidArgb)
        }

        val luma = relativeLuma(medianArgb)
        val scrimArgb = if (luma >= 140f) {
            Color.argb(0x28, 0xFF, 0xFF, 0xFF)
        } else {
            Color.argb(0x34, 0x08, 0x08, 0x08)
        }
        val hairlineArgb = if (luma >= 128f) {
            Color.argb(0x70, 0x18, 0x18, 0x18)
        } else {
            Color.argb(0x88, 0xF5, 0xF5, 0xF5)
        }
        return SmartMarginSpec.BlurredBackdrop(
            fallbackArgb = medianArgb,
            scrimArgb = scrimArgb,
            hairlineArgb = hairlineArgb
        )
    }

    /**
     * Generates a tiny 48px long-edge blurred backdrop bitmap transformed through [plan]
     * for busy full-bleed covers in `FIT_CENTER`, preserving RGB color across all devices.
     */
    fun renderBlurredBackdropBitmap(
        sourceBitmap: Bitmap,
        plan: EinkEnhancementPlan?,
        isColorEink: Boolean
    ): Bitmap {
        val w = sourceBitmap.width.coerceAtLeast(1)
        val h = sourceBitmap.height.coerceAtLeast(1)
        val maxDim = maxOf(w, h)
        val scale = BLUR_BACKDROP_LONG_EDGE_PX.toFloat() / maxDim.toFloat()
        val dstW = (w * scale).roundToInt().coerceIn(1, BLUR_BACKDROP_LONG_EDGE_PX)
        val dstH = (h * scale).roundToInt().coerceIn(1, BLUR_BACKDROP_LONG_EDGE_PX)

        val scaled = if (w == dstW && h == dstH) {
            sourceBitmap.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            val rawScaled = sourceBitmap.scale(dstW, dstH, true)
            if (rawScaled.isMutable && rawScaled.config == Bitmap.Config.ARGB_8888) {
                rawScaled
            } else {
                rawScaled.copy(Bitmap.Config.ARGB_8888, true).also {
                    if (rawScaled !== sourceBitmap) rawScaled.recycle()
                }
            }
        }

        val count = dstW * dstH
        val pixels = IntArray(count)
        scaled.getPixels(pixels, 0, dstW, 0, 0, dstW, dstH)

        val activePlan = plan?.takeUnless { it.isNoOp }
        val backdropPlan = if (isColorEink) {
            EinkEnhancementPlan(
                isNoOp = false,
                contrastGain = activePlan?.contrastGain ?: 1.0f,
                gamma = activePlan?.gamma ?: 1.0f,
                vibranceBoost = ((activePlan?.vibranceBoost ?: 0f) + BLUR_BACKDROP_EXTRA_VIBRANCE).coerceAtMost(1.0f),
                convertToGrayscale = false,
                contrastPivot = activePlan?.contrastPivot ?: 128.0f
            )
        } else {
            activePlan
        }
        val lut = backdropPlan?.let(::buildToneLut)
        for (i in 0 until count) {
            val transformed = transformPixel(pixels[i], backdropPlan, lut)
            pixels[i] = Color.rgb(
                (transformed ushr 16) and 0xFF,
                (transformed ushr 8) and 0xFF,
                transformed and 0xFF
            )
        }

        val temp = IntArray(count)
        repeat(BLUR_PASSES) {
            boxBlurHorizontal(pixels, temp, dstW, dstH)
            boxBlurVertical(temp, pixels, dstW, dstH)
        }

        scaled.setPixels(pixels, 0, dstW, 0, 0, dstW, dstH)
        return scaled
    }

    /**
     * Produces a softly blurred ~120px long-edge copy of [sourceBitmap] for the
     * locked-out COVER ART preview overlay when per-book Fallback override is active.
     * Works identically on Android 10–16 (API 29–36) without API 31+ Modifier.blur.
     */
    fun renderLockedPreviewBlurBitmap(sourceBitmap: Bitmap): Bitmap {
        val w = sourceBitmap.width.coerceAtLeast(1)
        val h = sourceBitmap.height.coerceAtLeast(1)
        val maxDim = maxOf(w, h)
        val scale = minOf(1f, LOCKED_PREVIEW_BLUR_LONG_EDGE_PX.toFloat() / maxDim.toFloat())
        val dstW = (w * scale).roundToInt().coerceIn(1, LOCKED_PREVIEW_BLUR_LONG_EDGE_PX)
        val dstH = (h * scale).roundToInt().coerceIn(1, LOCKED_PREVIEW_BLUR_LONG_EDGE_PX)

        val scaled = if (w == dstW && h == dstH) {
            sourceBitmap.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            val rawScaled = sourceBitmap.scale(dstW, dstH, true)
            if (rawScaled.isMutable && rawScaled.config == Bitmap.Config.ARGB_8888) {
                rawScaled
            } else {
                rawScaled.copy(Bitmap.Config.ARGB_8888, true).also {
                    if (rawScaled !== sourceBitmap) rawScaled.recycle()
                }
            }
        }

        val count = dstW * dstH
        val pixels = IntArray(count)
        scaled.getPixels(pixels, 0, dstW, 0, 0, dstW, dstH)

        val temp = IntArray(count)
        repeat(LOCKED_PREVIEW_BLUR_PASSES) {
            boxBlurHorizontal(pixels, temp, dstW, dstH)
            boxBlurVertical(temp, pixels, dstW, dstH)
        }

        scaled.setPixels(pixels, 0, dstW, 0, 0, dstW, dstH)
        return scaled
    }

    fun contrastStrokeColor(bgArgb: Int): Int =
        if (relativeLuma(bgArgb) >= 128f) Color.BLACK else Color.WHITE

    internal fun relativeLuma(argb: Int): Float {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    private fun percentileFromHistogram(hist: IntArray, total: Int, percentile: Float): Float {
        val target = (total * percentile).coerceIn(1f, total.toFloat())
        var cumulative = 0
        for (i in hist.indices) {
            cumulative += hist[i]
            if (cumulative >= target) {
                return i.toFloat()
            }
        }
        return (hist.size - 1).toFloat()
    }

    private fun medianInt(values: IntArray, count: Int): Int {
        val copy = values.copyOf(count)
        Arrays.sort(copy, 0, count)
        return copy[count / 2]
    }

    private fun combinedRgbStdDev(rValues: IntArray, gValues: IntArray, bValues: IntArray, count: Int): Float {
        if (count <= 1) return 0f
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        for (i in 0 until count) {
            sumR += rValues[i]
            sumG += gValues[i]
            sumB += bValues[i]
        }
        val meanR = sumR / count
        val meanG = sumG / count
        val meanB = sumB / count
        var varSum = 0.0
        for (i in 0 until count) {
            val dr = rValues[i] - meanR
            val dg = gValues[i] - meanG
            val db = bValues[i] - meanB
            varSum += (dr * dr + dg * dg + db * db) / 3.0
        }
        return sqrt(varSum / count).toFloat()
    }

    private fun boxBlurHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int) {
        val diameter = BLUR_RADIUS * 2 + 1
        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                var sumR = 0
                var sumG = 0
                var sumB = 0
                for (dx in -BLUR_RADIUS..BLUR_RADIUS) {
                    val sx = (x + dx).coerceIn(0, w - 1)
                    val p = src[rowOffset + sx]
                    sumR += (p ushr 16) and 0xFF
                    sumG += (p ushr 8) and 0xFF
                    sumB += p and 0xFF
                }
                dst[rowOffset + x] = Color.rgb(sumR / diameter, sumG / diameter, sumB / diameter)
            }
        }
    }

    private fun boxBlurVertical(src: IntArray, dst: IntArray, w: Int, h: Int) {
        val diameter = BLUR_RADIUS * 2 + 1
        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                var sumR = 0
                var sumG = 0
                var sumB = 0
                for (dy in -BLUR_RADIUS..BLUR_RADIUS) {
                    val sy = (y + dy).coerceIn(0, h - 1)
                    val p = src[sy * w + x]
                    sumR += (p ushr 16) and 0xFF
                    sumG += (p ushr 8) and 0xFF
                    sumB += p and 0xFF
                }
                dst[rowOffset + x] = Color.rgb(sumR / diameter, sumG / diameter, sumB / diameter)
            }
        }
    }
}
