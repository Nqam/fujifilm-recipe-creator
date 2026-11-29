package com.fujirecipe.manager.recipepreview

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import com.fujirecipe.manager.localstorage.model.ColorChromeLevel
import com.fujirecipe.manager.localstorage.model.DRangePriorityOption
import com.fujirecipe.manager.localstorage.model.DynamicRangeOption
import com.fujirecipe.manager.localstorage.model.FilmSimulation
import com.fujirecipe.manager.localstorage.model.GrainEffectOption
import com.fujirecipe.manager.localstorage.model.Recipe
import com.fujirecipe.manager.localstorage.model.RecipeCategory
import com.fujirecipe.manager.localstorage.model.RecipeSettings
import com.fujirecipe.manager.localstorage.model.WhiteBalanceMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PhotoAnalysisResult(
    val recipe: Recipe,
    val reasonRu: String
)

/**
 * Offline photo-to-recipe analyzer (works without EXIF/metadata on JPEG, PNG, WebP, HEIC/HEIF).
 * Estimates the closest Fujifilm X-M5 film simulation and settings to recreate the look.
 */
object PhotoToRecipeAnalyzer {

    suspend fun analyzeUri(context: Context, uri: Uri): PhotoAnalysisResult? = withContext(Dispatchers.IO) {
        val bmp = PreviewBitmapLoader.loadBitmapFromUri(context, uri, maxDimension = 256) ?: return@withContext null
        val name = queryDisplayName(context, uri)
        analyzeBitmap(bmp, name)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    fun analyzeBitmap(source: Bitmap, sourceName: String? = null): PhotoAnalysisResult {
        val maxDim = 256
        val scale = min(1f, maxDim.toFloat() / max(source.width, source.height).coerceAtLeast(1))
        val w = (source.width * scale).roundToInt().coerceAtLeast(16)
        val h = (source.height * scale).roundToInt().coerceAtLeast(16)
        val bmp = if (w != source.width || h != source.height) {
            Bitmap.createScaledBitmap(source, w, h, true)
        } else {
            source
        }

        val total = w * h
        val pixels = IntArray(total)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        if (bmp !== source) bmp.recycle()

        val lumaHist = IntArray(256)
        val satList = FloatArray(total)
        var satCount = 0

        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        var sumSat = 0.0
        var midCount = 0
        var midRB = 0.0
        var midGM = 0.0
        var shadowCount = 0
        var shadowRB = 0.0
        var highCount = 0
        var highRB = 0.0
        var highSatCount = 0
        var warmHueCount = 0
        var greenHueCount = 0
        var blueHueCount = 0
        var hueTotal = 0

        for (i in 0 until total) {
            val c = pixels[i]
            val r = ((c ushr 16) and 0xFF) / 255f
            val g = ((c ushr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f

            sumR += r
            sumG += g
            sumB += b

            val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val bin = (luma * 255f).roundToInt().coerceIn(0, 255)
            lumaHist[bin]++

            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val delta = maxC - minC
            val sat = if (maxC > 0.001f) delta / maxC else 0f

            if (luma > 0.05f && luma < 0.96f) {
                satList[satCount++] = sat
                sumSat += sat
                if (sat > 0.52f) highSatCount++
            }

            val rb = (r - b).toDouble()
            val gm = (g - (r + b) * 0.5f).toDouble()
            if (luma < 0.26f) {
                shadowCount++
                shadowRB += rb
            } else if (luma > 0.74f) {
                highCount++
                highRB += rb
            } else {
                midCount++
                midRB += rb
                midGM += gm
            }

            if (sat > 0.14f && delta > 0.01f) {
                var hue = when (maxC) {
                    r -> ((g - b) / delta) % 6f
                    g -> (b - r) / delta + 2f
                    else -> (r - g) / delta + 4f
                } * 60f
                if (hue < 0f) hue += 360f
                hueTotal++
                if (hue < 65f || hue > 330f) warmHueCount++
                else if (hue in 70f..165f) greenHueCount++
                else if (hue > 165f && hue <= 265f) blueHueCount++
            }
        }

        fun percentile(q: Float): Float {
            val target = total * q
            var acc = 0
            for (b in 0..255) {
                acc += lumaHist[b]
                if (acc >= target) return b / 255f
            }
            return 1f
        }

        val p05 = percentile(0.05f)
        val p25 = percentile(0.25f)
        val p75 = percentile(0.75f)
        val p95 = percentile(0.95f)
        val contrastSpan = p95 - p05

        val trimmedSat = satList.copyOf(satCount).apply { sort() }
        val avgSat = if (satCount > 0) (sumSat / satCount).toFloat() else 0f
        val p90Sat = if (satCount > 0) trimmedSat[(satCount * 0.9f).toInt().coerceAtMost(satCount - 1)] else 0f
        val highSatRatio = if (satCount > 0) highSatCount.toFloat() / satCount else 0f

        val meanR = (sumR / total).toFloat()
        val meanG = (sumG / total).toFloat()
        val meanB = (sumB / total).toFloat()
        val globalRB = meanR - meanB
        val globalGM = meanG - (meanR + meanB) * 0.5f

        val midCastRB = if (midCount > 0) (midRB / midCount).toFloat() else globalRB
        val midCastGM = if (midCount > 0) (midGM / midCount).toFloat() else globalGM
        val shadowWarmth = if (shadowCount > 0) (shadowRB / shadowCount).toFloat() else midCastRB
        val highWarmth = if (highCount > 0) (highRB / highCount).toFloat() else midCastRB
        val splitWarmHighCoolShadow = highWarmth - shadowWarmth

        var edgeSum = 0.0
        var edgeSamples = 0
        var flatNoiseSum = 0.0
        var flatSamples = 0

        fun lumaOf(px: Int): Float {
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            return 0.2126f * r + 0.7152f * g + 0.0722f * b
        }

        var y = 1
        while (y < h - 1) {
            var x = 1
            while (x < w - 1) {
                val idx = y * w + x
                val c = lumaOf(pixels[idx])
                val cr = lumaOf(pixels[idx + 1])
                val cl = lumaOf(pixels[idx - 1])
                val cd = lumaOf(pixels[idx + w])
                val cu = lumaOf(pixels[idx - w])
                val grad = abs(cr - cl) + abs(cd - cu)
                val lap = abs(4f * c - cr - cl - cd - cu) / 255f
                edgeSum += lap
                edgeSamples++
                if (grad < 18f) {
                    flatNoiseSum += lap
                    flatSamples++
                }
                x += 2
            }
            y += 2
        }
        val edgeEnergy = if (edgeSamples > 0) (edgeSum / edgeSamples).toFloat() else 0.04f
        val flatNoise = if (flatSamples > 10) (flatNoiseSum / flatSamples).toFloat() else 0.015f

        var simulation = FilmSimulation.PROVIA
        var category = RecipeCategory.UNIVERSAL.name.lowercase(Locale.US).replace('_', '-')
        var simBaselineSat = 0.34f
        val reasonParts = mutableListOf<String>()
        var isTintedMono = false

        val isMonochromeLike = p90Sat < 0.125f || avgSat < 0.065f

        if (isMonochromeLike) {
            val tintStrength = hypot(globalRB, globalGM)
            if (tintStrength < 0.025f) {
                if (contrastSpan > 0.72f || p05 < 0.08f) {
                    simulation = FilmSimulation.ACROS
                    reasonParts.add("контрастное ч/б без цветового сдвига — выбрана плёнка ACROS")
                } else {
                    simulation = FilmSimulation.MONOCHROME
                    reasonParts.add("мягкое ч/б без цветового сдвига — выбрана плёнка MONOCHROME")
                }
                category = "black-and-white"
                simBaselineSat = 0f
            } else if (globalRB > 0.03f && globalRB < 0.085f && abs(globalGM) < 0.025f) {
                simulation = FilmSimulation.SEPIA
                category = "black-and-white"
                simBaselineSat = 0f
                reasonParts.add("тёплое винтажное тонирование — выбрана плёнка SEPIA")
            } else {
                simulation = FilmSimulation.ETERNA_BLEACH_BYPASS
                category = "black-and-white"
                isTintedMono = true
                simBaselineSat = 0.08f
                reasonParts.add("цветной монохром/дуотон — выбран ETERNA BLEACH BYPASS (Color -4) с тонированием ББ")
            }
        } else {
            val warmRatio = if (hueTotal > 0) warmHueCount.toFloat() / hueTotal else 0.33f
            val blueRatio = if (hueTotal > 0) blueHueCount.toFloat() / hueTotal else 0.33f
            val greenRatio = if (hueTotal > 0) greenHueCount.toFloat() / hueTotal else 0.33f

            val scores = mapOf(
                FilmSimulation.VELVIA to ((if (avgSat > 0.36f) (avgSat - 0.32f) * 8f else -2f) + highSatRatio * 3.5f + if (contrastSpan > 0.62f) 1.2f else 0f),
                FilmSimulation.ASTIA to ((if (avgSat in 0.25f..0.44f) 2.2f else 0.5f) + (if (p05 > 0.07f) 1.4f else -0.5f) + if (contrastSpan < 0.68f) 1.0f else 0f),
                FilmSimulation.CLASSIC_CHROME to ((if (avgSat in 0.14f..0.31f) 2.6f else 0f) + (if (p05 < 0.11f) 1.3f else 0f) + if (blueRatio > 0.25f) 0.9f else 0f),
                FilmSimulation.CLASSIC_NEG to ((if (contrastSpan > 0.64f) 2.1f else 0.4f) + (if (splitWarmHighCoolShadow > 0.025f) 2.4f else 0f) + if (avgSat in 0.18f..0.36f) 1.4f else 0f),
                FilmSimulation.NOSTALGIC_NEG to ((if (highWarmth > 0.03f) 2.2f else 0f) + (if (midCastRB > 0.03f) 1.8f else 0f) + (if (warmRatio > 0.4f) 1.5f else 0f) + if (p05 < 0.12f) 0.8f else 0f),
                FilmSimulation.ETERNA to ((if (avgSat < 0.27f) 2.0f else -1f) + (if (contrastSpan < 0.58f) 2.5f else -0.5f) + if (p05 > 0.09f) 1.5f else 0f),
                FilmSimulation.ETERNA_BLEACH_BYPASS to ((if (avgSat < 0.22f) 2.4f else -1.5f) + if (contrastSpan > 0.62f) 2.6f else -0.5f),
                FilmSimulation.REALA_ACE to ((if (avgSat in 0.22f..0.39f) 1.9f else 0.5f) + (if (contrastSpan in 0.56f..0.74f) 1.5f else 0f) + if (abs(midCastRB) < 0.04f) 1.0f else 0f),
                FilmSimulation.PRO_NEG_STD to ((if (avgSat in 0.18f..0.32f) 1.6f else 0f) + (if (contrastSpan < 0.56f) 1.4f else 0f) + if (warmRatio > 0.35f) 0.9f else 0f),
                FilmSimulation.PROVIA to 1.5f
            )

            simulation = scores.maxByOrNull { it.value }?.key ?: FilmSimulation.PROVIA
            simBaselineSat = when (simulation) {
                FilmSimulation.VELVIA -> 0.48f
                FilmSimulation.ASTIA -> 0.37f
                FilmSimulation.PROVIA -> 0.34f
                FilmSimulation.REALA_ACE -> 0.32f
                FilmSimulation.PRO_NEG_STD -> 0.28f
                FilmSimulation.NOSTALGIC_NEG -> 0.33f
                FilmSimulation.CLASSIC_NEG -> 0.29f
                FilmSimulation.CLASSIC_CHROME -> 0.24f
                FilmSimulation.ETERNA -> 0.22f
                FilmSimulation.ETERNA_BLEACH_BYPASS -> 0.15f
                else -> 0.32f
            }

            category = when {
                blueRatio > 0.45f && contrastSpan > 0.6f -> "city-architecture"
                greenRatio > 0.42f -> "nature-landscape"
                warmRatio > 0.52f && highWarmth > 0.05f -> "sunsets-sunrises"
                p75 < 0.35f -> "night"
                simulation == FilmSimulation.CLASSIC_NEG || simulation == FilmSimulation.ETERNA -> "cinematic"
                simulation == FilmSimulation.NOSTALGIC_NEG -> "vintage"
                else -> "universal"
            }

            reasonParts.add("подобрана симуляция ${simulation.displayName}")
        }

        val dynamicRange = when {
            contrastSpan > 0.76f && p95 < 0.96f && p05 > 0.03f -> DynamicRangeOption.DR400.name
            contrastSpan < 0.52f -> DynamicRangeOption.DR100.name
            else -> DynamicRangeOption.DR200.name
        }

        val highlight = (((p95 - 0.84f) * 14f - (p95 - p75 - 0.22f) * 4f) * 2f).roundToInt().div(2f).coerceIn(-2f, 4f)
        val shadow = (((0.14f - p05) * 16f + (0.28f - p25) * 4f) * 2f).roundToInt().div(2f).coerceIn(-2f, 4f)

        val color = when {
            isTintedMono -> -4
            isMonochromeLike -> 0
            else -> ((avgSat - simBaselineSat) * 18f).roundToInt().coerceIn(-4, 4)
        }

        var wbColorTemp = 5500
        var wbShiftR = 0
        var wbShiftB = 0
        if (isTintedMono) {
            wbColorTemp = ((5500f + globalRB * 18000f) / 100f).roundToInt().coerceIn(25, 100) * 100
            wbShiftR = (globalRB * 45f - globalGM * 35f).roundToInt().coerceIn(-9, 9)
            wbShiftB = (-globalRB * 45f - globalGM * 25f).roundToInt().coerceIn(-9, 9)
        } else if (!isMonochromeLike) {
            wbColorTemp = ((5500f + midCastRB * 11000f) / 100f).roundToInt().coerceIn(29, 85) * 100
            wbShiftR = (midCastRB * 18f - midCastGM * 22f).roundToInt().coerceIn(-6, 6)
            wbShiftB = (-midCastRB * 18f - midCastGM * 18f).roundToInt().coerceIn(-6, 6)
        }

        val colorChromeEffect = when {
            isMonochromeLike -> ColorChromeLevel.OFF.name
            p90Sat > 0.68f -> ColorChromeLevel.STRONG.name
            p90Sat > 0.50f -> ColorChromeLevel.WEAK.name
            else -> ColorChromeLevel.OFF.name
        }
        val blueFrac = blueHueCount.toFloat() / max(1, hueTotal)
        val colorChromeFxBlue = when {
            isMonochromeLike -> ColorChromeLevel.OFF.name
            blueFrac > 0.35f && p90Sat > 0.55f -> ColorChromeLevel.STRONG.name
            blueFrac > 0.20f && p90Sat > 0.42f -> ColorChromeLevel.WEAK.name
            else -> ColorChromeLevel.OFF.name
        }

        val grainEffect = when {
            flatNoise > 0.036f -> GrainEffectOption.STRONG_LARGE.name
            flatNoise > 0.026f -> GrainEffectOption.STRONG_SMALL.name
            flatNoise > 0.017f -> GrainEffectOption.WEAK_SMALL.name
            else -> GrainEffectOption.OFF.name
        }

        val sharpness = ((edgeEnergy - 0.042f) * 65f).roundToInt().coerceIn(-3, 3)
        val clarity = ((contrastSpan - 0.62f) * 8f + (edgeEnergy - 0.045f) * 30f).roundToInt().coerceIn(-4, 4)
        val highIsoNr = if (flatNoise > 0.02f) -4 else -2

        val wbMode = if (isMonochromeLike && !isTintedMono) {
            WhiteBalanceMode.DAYLIGHT.name
        } else {
            WhiteBalanceMode.COLOR_TEMP.name
        }

        val settings = RecipeSettings(
            dynamicRange = dynamicRange,
            dRangePriority = DRangePriorityOption.OFF.name,
            whiteBalance = wbMode,
            wbColorTemp = wbColorTemp,
            wbShiftR = wbShiftR,
            wbShiftB = wbShiftB,
            highlight = highlight,
            shadow = shadow,
            color = color,
            sharpness = sharpness,
            highIsoNr = highIsoNr,
            clarity = clarity,
            grainEffect = grainEffect,
            colorChromeEffect = colorChromeEffect,
            colorChromeFxBlue = colorChromeFxBlue,
            monoWc = 0,
            monoMg = 0
        )

        if (highlight != 0f || shadow != 0f) {
            val hStr = if (highlight >= 0) "+$highlight" else "$highlight"
            val sStr = if (shadow >= 0) "+$shadow" else "$shadow"
            reasonParts.add("тона H$hStr / S$sStr")
        }
        if (wbMode == WhiteBalanceMode.COLOR_TEMP.name) {
            val rStr = if (wbShiftR >= 0) "+$wbShiftR" else "$wbShiftR"
            val bStr = if (wbShiftB >= 0) "+$wbShiftB" else "$wbShiftB"
            reasonParts.add("ББ ${wbColorTemp}K (R:$rStr, B:$bStr)")
        }

        val reasonRu = reasonParts.joinToString(", ")
        val baseName = sourceName?.substringBeforeLast('.')?.take(26)?.ifBlank { "Стиль по фото" } ?: "Стиль по фото"
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        val recipe = Recipe(
            id = "photo-${System.currentTimeMillis().toString(36)}",
            name = "По фото: $baseName",
            description = "Автоподбор по референсу: $reasonRu.",
            category = category,
            tags = listOf("по-фото", "x-m5"),
            author = "Анализ фото",
            version = 1,
            simulation = simulation.name,
            settings = settings,
            preview = "assets/recipe-previews/universal-01.jpg",
            createdAt = today,
            updatedAt = today,
            isUserCreated = true
        )

        return PhotoAnalysisResult(recipe, reasonRu)
    }
}
