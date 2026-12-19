package com.fujirecipe.manager.recipepreview

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.media.ExifInterface
import android.net.Uri
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.util.LruCache
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.PopupProperties
import com.fujirecipe.manager.localstorage.model.ColorChromeLevel
import com.fujirecipe.manager.localstorage.model.DynamicRangeOption
import com.fujirecipe.manager.localstorage.model.FilmSimulation
import com.fujirecipe.manager.localstorage.model.GrainEffectOption
import com.fujirecipe.manager.localstorage.model.Recipe
import com.fujirecipe.manager.localstorage.model.RecipeSettings
import com.fujirecipe.manager.localstorage.model.WhiteBalanceMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * 5 built-in test scenes required by Section 7 of the ТЗ.
 */
enum class TestSceneType(
    val id: String,
    val titleRu: String,
    val assetFile: String,
    val galleryAssets: List<String>
) {
    CITY_ARCHITECTURE(
        "city-architecture",
        "Город и архитектура",
        "assets/recipe-previews/city-architecture-01.jpg",
        (1..15).map { "assets/recipe-previews/city-architecture-%02d.jpg".format(it) }
    ),
    NATURE_LANDSCAPE(
        "nature-landscape",
        "Природа и пейзажи",
        "assets/recipe-previews/nature-landscape-01.jpg",
        (1..15).map { "assets/recipe-previews/nature-landscape-%02d.jpg".format(it) }
    ),
    PORTRAIT(
        "portrait",
        "Портреты",
        "assets/recipe-previews/portrait-01.jpg",
        (1..17).map { "assets/recipe-previews/portrait-%02d.jpg".format(it) }
    ),
    STREET(
        "street",
        "Уличная фотография",
        "assets/recipe-previews/street-01.jpg",
        (1..16).map { "assets/recipe-previews/street-%02d.jpg".format(it) }
    ),
    TRAVEL(
        "travel",
        "Путешествия",
        "assets/recipe-previews/travel-01.jpg",
        (1..15).map { "assets/recipe-previews/travel-%02d.jpg".format(it) }
    ),
    FOOD_DRINKS(
        "food-drinks",
        "Еда и напитки",
        "assets/recipe-previews/food-drinks-01.jpg",
        (1..17).map { "assets/recipe-previews/food-drinks-%02d.jpg".format(it) }
    ),
    SUNSETS_SUNRISES(
        "sunsets-sunrises",
        "Закаты и рассветы",
        "assets/recipe-previews/sunsets-sunrises-01.jpg",
        (1..16).map { "assets/recipe-previews/sunsets-sunrises-%02d.jpg".format(it) }
    ),
    NIGHT(
        "night",
        "Ночная фотография",
        "assets/recipe-previews/night-01.jpg",
        (1..15).map { "assets/recipe-previews/night-%02d.jpg".format(it) }
    ),
    INTERIORS(
        "interiors",
        "Интерьеры",
        "assets/recipe-previews/interiors-01.jpg",
        (1..16).map { "assets/recipe-previews/interiors-%02d.jpg".format(it) }
    ),
    TRANSPORT_TECH(
        "transport-tech",
        "Транспорт и техника",
        "assets/recipe-previews/transport-tech-01.jpg",
        (1..16).map { "assets/recipe-previews/transport-tech-%02d.jpg".format(it) }
    ),
    BLACK_AND_WHITE(
        "black-and-white",
        "Монохромная",
        "assets/recipe-previews/black-and-white-01.jpg",
        (1..15).map { "assets/recipe-previews/black-and-white-%02d.jpg".format(it) }
    ),
    UNIVERSAL(
        "universal",
        "Универсальные",
        "assets/recipe-previews/universal-01.jpg",
        (1..16).map { "assets/recipe-previews/universal-%02d.jpg".format(it) }
    )
}

/**
 * Loads a preview image from local synced folder, bundled APK assets, or generates a rich
 * photographic test scene bitmap so offline mode always renders crisp visuals.
 */
object PreviewBitmapLoader {
    private val maxCacheKb: Int = minOf(
        24 * 1024,
        (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt().coerceAtLeast(4096)
    )
    private val cache = object : LruCache<String, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    fun clearCache() {
        cache.evictAll()
    }

    /**
     * Fast cached CPU thumbnail renderer for recipe list cards so scrolling doesn't spawn
     * dozens of GLSurfaceView/EGL contexts.
     */
    fun getCachedStyledThumbnail(
        source: Bitmap,
        simulation: FilmSimulation,
        settings: RecipeSettings,
        cacheKeyPrefix: String,
        splitBeforeAfter: Boolean = false
    ): Bitmap? {
        val key = "thumb_v2:$cacheKeyPrefix:${source.generationId}:${simulation.name}:${settings.hashCode()}:split:$splitBeforeAfter"
        return cache.get(key)?.takeIf { !it.isRecycled }
    }

    fun renderStyledThumbnail(
        source: Bitmap,
        simulation: FilmSimulation,
        settings: RecipeSettings,
        cacheKeyPrefix: String,
        splitBeforeAfter: Boolean = false
    ): Bitmap {
        val key = "thumb_v2:$cacheKeyPrefix:${source.generationId}:${simulation.name}:${settings.hashCode()}:split:$splitBeforeAfter"
        cache.get(key)?.let { if (!it.isRecycled) return it }

        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val simParams = computeFilmSimParameters(simulation)
        val baseSat = simParams[0]
        val baseContrast = simParams[1]
        val warmTint = simParams[2]
        val magTint = simParams[3]
        val colorFactor = if (simulation.isMonochrome) 0f else (baseSat * (1f + settings.color * 0.08f)).coerceAtLeast(0f)

        val wbGains = computeWbGains(settings, warmTint, magTint)
        val gainR = wbGains[0]
        val gainG = wbGains[1]
        val gainB = wbGains[2]

        val ccLevel = when (ColorChromeLevel.fromId(settings.colorChromeEffect)) {
            ColorChromeLevel.STRONG -> 0.24f
            ColorChromeLevel.WEAK -> 0.12f
            ColorChromeLevel.OFF -> 0f
        }
        val ccBlueLevel = when (ColorChromeLevel.fromId(settings.colorChromeFxBlue)) {
            ColorChromeLevel.STRONG -> 0.28f
            ColorChromeLevel.WEAK -> 0.14f
            ColorChromeLevel.OFF -> 0f
        }
        val clarity = settings.clarity + settings.sharpness * 0.35f
        val highlight = settings.highlight
        val shadow = settings.shadow
        val isMono = simulation.isMonochrome
        val monoWeights = computeMonoFilterWeights(simulation)
        val monoShiftX = (if (simulation == FilmSimulation.SEPIA) 14f else settings.monoWc.toFloat()) * 0.0032f
        val monoShiftY = (if (simulation == FilmSimulation.SEPIA) 3f else settings.monoMg.toFloat()) * 0.0032f
        val midX = w / 2

        for (y in 0 until h) {
            val rowOffset = y * w
            val startX = if (splitBeforeAfter) midX else 0
            for (x in startX until w) {
                val idx = rowOffset + x
                val px = pixels[idx]
                val a = (px ushr 24) and 0xFF
                var r = ((px ushr 16) and 0xFF) / 255f * gainR
                var g = ((px ushr 8) and 0xFF) / 255f * gainG
                var b = (px and 0xFF) / 255f * gainB

                if (isMono) {
                    val mRaw = (monoWeights[0] * r + monoWeights[1] * g + monoWeights[2] * b).coerceIn(0f, 1f)
                    val mTone = applyToneChannel(mRaw, baseContrast, highlight, shadow, clarity)
                    val toneWeight = (kotlin.math.sin(mTone * Math.PI.toFloat()) * 1.15f).coerceIn(0f, 1f)
                    r = (mTone + (monoShiftX + monoShiftY * 0.6f) * toneWeight).coerceIn(0f, 1f)
                    g = (mTone - monoShiftY * toneWeight).coerceIn(0f, 1f)
                    b = (mTone + (-monoShiftX + monoShiftY * 0.6f) * toneWeight).coerceIn(0f, 1f)
                } else {
                    val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                    val cr = r - luma
                    val cg = g - luma
                    val cb = b - luma
                    r = luma + cr * colorFactor
                    g = luma + cg * colorFactor
                    b = luma + cb * colorFactor

                    if (ccLevel > 0f) {
                        val satMeasure = kotlin.math.sqrt(cr * cr + cg * cg + cb * cb)
                        val ccFactor = 1f - ccLevel * satMeasure * 0.45f
                        r *= ccFactor
                        g *= ccFactor
                        b *= ccFactor
                    }
                    if (ccBlueLevel > 0f) {
                        val blueDominance = (b - maxOf(r, g)).coerceIn(0f, 1f)
                        val blueFactor = 1f - ccBlueLevel * blueDominance * 0.55f
                        r *= blueFactor
                        g *= blueFactor
                        b *= blueFactor
                    }

                    r = applyToneChannel(r, baseContrast, highlight, shadow, clarity)
                    g = applyToneChannel(g, baseContrast, highlight, shadow, clarity)
                    b = applyToneChannel(b, baseContrast, highlight, shadow, clarity)
                }

                val ri = (r * 255f + 0.5f).toInt().coerceIn(0, 255)
                val gi = (g * 255f + 0.5f).toInt().coerceIn(0, 255)
                val bi = (b * 255f + 0.5f).toInt().coerceIn(0, 255)
                pixels[idx] = (a shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        if (splitBeforeAfter) {
            val canvas = Canvas(out)
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xE6FF9124.toInt()
                strokeWidth = (w * 0.015f).coerceAtLeast(2f)
            }
            val splitX = w / 2f
            canvas.drawLine(splitX, 0f, splitX, h.toFloat(), linePaint)
        }
        cache.put(key, out)
        return out
    }

    private fun applyToneChannel(c: Float, contrast: Float, hi: Float, sh: Float, clarity: Float): Float {
        var res = 0.5f + (c - 0.5f) * contrast
        val hiMask = ((res - 0.45f) / 0.55f).coerceIn(0f, 1f)
        res += hi * 0.045f * hiMask
        val shMask = ((0.55f - res) / 0.55f).coerceIn(0f, 1f)
        res -= sh * 0.045f * shMask
        val midMask = 1f - kotlin.math.abs(res - 0.5f) * 2f
        res += (res - 0.5f) * clarity * 0.04f * midMask
        return res.coerceIn(0f, 1f)
    }

    fun loadBitmap(
        context: Context,
        assetOrPath: String,
        fallbackScene: TestSceneType = TestSceneType.STREET,
        maxDimension: Int = 1024
    ): Bitmap {
        val cacheKey = "$assetOrPath#$maxDimension"
        cache.get(cacheKey)?.let { if (!it.isRecycled) return it }

        // 1. Bundled real photographs shipped inside the APK (always preferred)
        loadFromAssets(context, assetOrPath, maxDimension)?.let {
            cache.put(cacheKey, it)
            return it
        }

        // 2. Downloaded synced previews dir
        val syncedFile = File(context.filesDir, "synced_previews/${File(assetOrPath).name}")
        if (syncedFile.exists()) {
            decodeSampledFile(syncedFile.absolutePath, maxDimension)?.let {
                cache.put(cacheKey, it)
                return it
            }
        }

        // 2b. Real photo of the matching test scene
        loadFromAssets(context, fallbackScene.assetFile, maxDimension)?.let {
            cache.put(cacheKey, it)
            return it
        }

        // 3. Generate rich photographic reference scene
        val generated = generatePhotographicScene(fallbackScene, assetOrPath.hashCode())
        cache.put(cacheKey, generated)
        return generated
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        while ((width / inSampleSize) > maxDim || (height / inSampleSize) > maxDim) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun decodeSampledFile(path: String, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun loadFromAssets(context: Context, assetOrPath: String, maxDim: Int): Bitmap? {
        val cleanAsset = assetOrPath.removePrefix("/")
        val candidates = listOf(
            cleanAsset,
            cleanAsset.removePrefix("assets/"),
            "recipe-previews/${File(cleanAsset).name}",
            "assets/recipe-previews/${File(cleanAsset).name}"
        )
        for (cand in candidates) {
            val bmp = runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.assets.open(cand).use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                context.assets.open(cand).use { BitmapFactory.decodeStream(it, null, opts) }
            }.getOrNull()
            if (bmp != null) return bmp
        }
        return null
    }

    fun loadBitmapFromUri(context: Context, uri: Uri, maxDimension: Int = 1024): Bitmap? {
        val cacheKey = "uri:$uri#$maxDimension"
        cache.get(cacheKey)?.let { if (!it.isRecycled) return it }

        val decoded = runCatching {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                if (w > 0 && h > 0 && maxOf(w, h) > maxDimension) {
                    val scale = maxDimension.toFloat() / maxOf(w, h).toFloat()
                    decoder.setTargetSize(
                        (w * scale).roundToInt().coerceAtLeast(1),
                        (h * scale).roundToInt().coerceAtLeast(1)
                    )
                }
            }
        }.getOrNull() ?: runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val rawBmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return@runCatching null

            val orientation = context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            }
            if (!matrix.isIdentity) {
                val rotated = Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, matrix, true)
                if (rotated !== rawBmp) rawBmp.recycle()
                rotated
            } else {
                rawBmp
            }
        }.getOrNull() ?: return null

        cache.put(cacheKey, decoded)
        return decoded
    }

    private fun generatePhotographicScene(scene: TestSceneType, seed: Int): Bitmap {
        val w = 720
        val h = 480
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        when (scene) {
            TestSceneType.PORTRAIT -> {
                // Warm studio backdrop + skin tone + foliage + color chart accents
                paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF3E4E5E.toInt(), 0xFF1F2730.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                // Soft bokeh lights
                paint.shader = RadialGradient(w * 0.8f, h * 0.25f, 110f, 0x88FFD59E.toInt(), 0x00FFD59E, Shader.TileMode.CLAMP)
                canvas.drawCircle(w * 0.8f, h * 0.25f, 110f, paint)
                // Shoulders / jacket (terracotta)
                paint.shader = LinearGradient(w * 0.25f, h * 0.6f, w * 0.75f, h.toFloat(), 0xFF8F3F2B.toInt(), 0xFF562317.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRoundRect(RectF(w * 0.24f, h * 0.62f, w * 0.76f, h * 1.1f), 90f, 90f, paint)
                // Portrait face / natural skin tone gradient
                paint.shader = RadialGradient(w * 0.48f, h * 0.40f, 115f, 0xFFF3C6A8.toInt(), 0xFFC58A6B.toInt(), Shader.TileMode.CLAMP)
                canvas.drawOval(RectF(w * 0.37f, h * 0.20f, w * 0.63f, h * 0.65f), paint)
            }
            TestSceneType.NATURE_LANDSCAPE, TestSceneType.TRAVEL, TestSceneType.SUNSETS_SUNRISES -> {
                // Golden hour sky + alpine lake + pine mountains
                paint.shader = LinearGradient(0f, 0f, 0f, h * 0.55f, 0xFF28588E.toInt(), 0xFFE9A86B.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w.toFloat(), h * 0.55f, paint)
                // Sun glow
                paint.shader = RadialGradient(w * 0.72f, h * 0.38f, 130f, 0xFFFFE5A3.toInt(), 0x00FFE5A3, Shader.TileMode.CLAMP)
                canvas.drawCircle(w * 0.72f, h * 0.38f, 130f, paint)
                // Mountains
                paint.shader = LinearGradient(0f, h * 0.32f, 0f, h * 0.62f, 0xFF324759.toInt(), 0xFF1A2933.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, h * 0.46f, w.toFloat(), h * 0.64f, paint)
                // Emerald pine & lake reflection
                paint.shader = LinearGradient(0f, h * 0.60f, 0f, h.toFloat(), 0xFF2B6056.toInt(), 0xFF16352E.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, h * 0.60f, w.toFloat(), h.toFloat(), paint)
            }
            TestSceneType.STREET, TestSceneType.NIGHT, TestSceneType.TRANSPORT_TECH -> {
                // Dusk street + neon signage + warm shop window + wet asphalt
                paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF1E2D3D.toInt(), 0xFF14181F.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                // Building facades
                paint.shader = null
                paint.color = 0xFF2C3540.toInt()
                canvas.drawRect(0f, h * 0.1f, w * 0.38f, h * 0.72f, paint)
                paint.color = 0xFF39322C.toInt()
                canvas.drawRect(w * 0.58f, h * 0.05f, w.toFloat(), h * 0.72f, paint)
                // Warm cafe window & neon sign
                paint.shader = RadialGradient(w * 0.22f, h * 0.52f, 120f, 0xFFFFB75E.toInt(), 0x00FFB75E, Shader.TileMode.CLAMP)
                canvas.drawRect(w * 0.06f, h * 0.38f, w * 0.34f, h * 0.68f, paint)
                paint.shader = RadialGradient(w * 0.75f, h * 0.32f, 95f, 0xFFFF4D4D.toInt(), 0x00FF4D4D, Shader.TileMode.CLAMP)
                canvas.drawCircle(w * 0.75f, h * 0.32f, 95f, paint)
                paint.shader = RadialGradient(w * 0.48f, h * 0.45f, 80f, 0xFF42C5E5.toInt(), 0x0042C5E5, Shader.TileMode.CLAMP)
                canvas.drawCircle(w * 0.48f, h * 0.45f, 80f, paint)
            }
            TestSceneType.CITY_ARCHITECTURE, TestSceneType.BLACK_AND_WHITE -> {
                // Concrete / glass modern architecture + sky
                paint.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF4B6D8B.toInt(), 0xFF8AA7BE.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                paint.shader = LinearGradient(w * 0.15f, h * 0.15f, w * 0.85f, h.toFloat(), 0xFFD9D5CE.toInt(), 0xFF7B7F85.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRect(w * 0.18f, h * 0.14f, w * 0.84f, h.toFloat(), paint)
                paint.shader = null
                paint.color = 0xFF2A475E.toInt()
                for (r in 0..3) {
                    for (c in 0..3) {
                        canvas.drawRect(
                            w * (0.23f + c * 0.14f),
                            h * (0.20f + r * 0.18f),
                            w * (0.33f + c * 0.14f),
                            h * (0.32f + r * 0.18f),
                            paint
                        )
                    }
                }
            }
            TestSceneType.FOOD_DRINKS, TestSceneType.INTERIORS, TestSceneType.UNIVERSAL -> {
                // Forest foliage + sunlit moss + wildflowers
                paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF2D5E3C.toInt(), 0xFF152D1C.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                paint.shader = RadialGradient(w * 0.35f, h * 0.3f, 180f, 0xFFA5D16E.toInt(), 0x00A5D16E, Shader.TileMode.CLAMP)
                canvas.drawCircle(w * 0.35f, h * 0.3f, 180f, paint)
                paint.shader = RadialGradient(w * 0.68f, h * 0.65f, 110f, 0xFFE57A44.toInt(), 0x00E57A44, Shader.TileMode.CLAMP)
                canvas.drawCircle(w * 0.68f, h * 0.65f, 110f, paint)
            }
        }

        // Reference ColorChecker strip at bottom-right corner for accurate tonal evaluation
        val swatches = intArrayOf(
            0xFFD94A38.toInt(), // Red
            0xFFE69F3E.toInt(), // Amber
            0xFFE2C94E.toInt(), // Yellow
            0xFF479B5C.toInt(), // Green
            0xFF3B82B6.toInt(), // Blue
            0xFFD8B094.toInt()  // Skin reference
        )
        paint.shader = null
        val swW = 24f
        val swH = 18f
        val startX = w - (swatches.size * (swW + 4f)) - 14f
        val startY = h - swH - 14f
        for (i in swatches.indices) {
            paint.color = swatches[i]
            canvas.drawRoundRect(
                RectF(startX + i * (swW + 4f), startY, startX + i * (swW + 4f) + swW, startY + swH),
                4f,
                4f,
                paint
            )
        }
        return bmp
    }
}

/**
 * OpenGL ES 2.0 GPU renderer that emulates Fujifilm X-M5 Film Simulation Recipe settings in real-time:
 * - Film Simulation LUT matrix / tonal curve (all 20 X-M5 modes including Reala Ace, Nostalgic Neg, Classic Neg, Acros)
 * - White Balance Kelvin + Red/Blue Shift (-9..+9)
 * - Highlight Tone (-2..+4) & Shadow Tone (-2..+4)
 * - Color Density (-4..+4)
 * - Monochromatic Color Warm/Cool & Magenta/Green (-18..+18)
 * - Color Chrome Effect & Color Chrome FX Blue
 * - Clarity & Sharpness micro-contrast
 * - Grain Effect (Roughness + Size)
 * - Before / After split-screen or toggle mode
 */
class FujiRecipeGlRenderer : GLSurfaceView.Renderer {
    @Volatile var bitmap: Bitmap? = null
    @Volatile var bitmapDirty: Boolean = true
    @Volatile var simulation: FilmSimulation = FilmSimulation.CLASSIC_CHROME
    @Volatile var settings: RecipeSettings = RecipeSettings()
    @Volatile var showBeforeOriginal: Boolean = false
    @Volatile var splitBeforeAfter: Boolean = false
    @Volatile var splitPosition: Float = 0.5f
    @Volatile var cropToFill: Boolean = false

    private var programId = 0
    private var textureId = 0
    private var viewWidth = 1
    private var viewHeight = 1
    private lateinit var vertexBuffer: FloatBuffer
    private lateinit var texBuffer: FloatBuffer

    // Cached GL locations to avoid per-frame lookup overhead
    private var aPosLoc = -1
    private var aTexLoc = -1
    private var uTextureLoc = -1
    private var uBypassLoc = -1
    private var uSplitModeLoc = -1
    private var uSplitPosLoc = -1
    private var uIsMonoLoc = -1
    private var uSaturationLoc = -1
    private var uContrastLoc = -1
    private var uWbGainLoc = -1
    private var uHighlightLoc = -1
    private var uShadowLoc = -1
    private var uClarityLoc = -1
    private var uColorChromeLoc = -1
    private var uColorChromeBlueLoc = -1
    private var uGrainAmountLoc = -1
    private var uGrainScaleLoc = -1
    private var uMonoShiftLoc = -1
    private var uMonoWeightsLoc = -1

    private val vertices = floatArrayOf(
        -1f, -1f,
         1f, -1f,
        -1f,  1f,
         1f,  1f
    )
    private val texCoords = floatArrayOf(
        0f, 1f,
        1f, 1f,
        0f, 0f,
        1f, 0f
    )

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.04f, 0.04f, 0.05f, 1f)
        vertexBuffer = ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(vertices)
            position(0)
        }
        texBuffer = ByteBuffer.allocateDirect(texCoords.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(texCoords)
            position(0)
        }
        programId = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        aPosLoc = GLES20.glGetAttribLocation(programId, "aPosition")
        aTexLoc = GLES20.glGetAttribLocation(programId, "aTexCoord")
        uTextureLoc = GLES20.glGetUniformLocation(programId, "uTexture")
        uBypassLoc = GLES20.glGetUniformLocation(programId, "uBypass")
        uSplitModeLoc = GLES20.glGetUniformLocation(programId, "uSplitMode")
        uSplitPosLoc = GLES20.glGetUniformLocation(programId, "uSplitPos")
        uIsMonoLoc = GLES20.glGetUniformLocation(programId, "uIsMono")
        uSaturationLoc = GLES20.glGetUniformLocation(programId, "uSaturation")
        uContrastLoc = GLES20.glGetUniformLocation(programId, "uContrast")
        uWbGainLoc = GLES20.glGetUniformLocation(programId, "uWbGain")
        uHighlightLoc = GLES20.glGetUniformLocation(programId, "uHighlight")
        uShadowLoc = GLES20.glGetUniformLocation(programId, "uShadow")
        uClarityLoc = GLES20.glGetUniformLocation(programId, "uClarity")
        uColorChromeLoc = GLES20.glGetUniformLocation(programId, "uColorChrome")
        uColorChromeBlueLoc = GLES20.glGetUniformLocation(programId, "uColorChromeBlue")
        uGrainAmountLoc = GLES20.glGetUniformLocation(programId, "uGrainAmount")
        uGrainScaleLoc = GLES20.glGetUniformLocation(programId, "uGrainScale")
        uMonoShiftLoc = GLES20.glGetUniformLocation(programId, "uMonoShift")
        uMonoWeightsLoc = GLES20.glGetUniformLocation(programId, "uMonoWeights")

        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        textureId = texIds[0]
        bitmapDirty = true
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewWidth, viewHeight)
    }

    private fun updateAspectQuad(bmpWidth: Int, bmpHeight: Int) {
        val viewAspect = viewWidth.toFloat() / viewHeight.toFloat()
        val bmpAspect = bmpWidth.toFloat() / bmpHeight.coerceAtLeast(1).toFloat()
        var scaleX = 1f
        var scaleY = 1f
        if (cropToFill) {
            if (bmpAspect > viewAspect) {
                scaleX = bmpAspect / viewAspect
            } else {
                scaleY = viewAspect / bmpAspect
            }
        } else {
            if (bmpAspect > viewAspect) {
                scaleY = viewAspect / bmpAspect
            } else {
                scaleX = bmpAspect / viewAspect
            }
        }
        vertices[0] = -scaleX; vertices[1] = -scaleY
        vertices[2] =  scaleX; vertices[3] = -scaleY
        vertices[4] = -scaleX; vertices[5] =  scaleY
        vertices[6] =  scaleX; vertices[7] =  scaleY
        vertexBuffer.position(0)
        vertexBuffer.put(vertices)
        vertexBuffer.position(0)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        val bmp: Bitmap?
        val shouldUpload: Boolean
        val sim: FilmSimulation
        val s: RecipeSettings
        val bypass: Boolean
        val splitMode: Boolean
        val splitPos: Float
        val fillCrop: Boolean
        synchronized(this) {
            bmp = bitmap
            shouldUpload = bitmapDirty
            if (shouldUpload && bmp != null && !bmp.isRecycled) {
                bitmapDirty = false
            }
            sim = simulation
            s = settings
            bypass = showBeforeOriginal
            splitMode = splitBeforeAfter
            splitPos = splitPosition
            fillCrop = cropToFill
        }
        if (bmp == null || bmp.isRecycled) return

        val prevCrop = cropToFill
        cropToFill = fillCrop
        updateAspectQuad(bmp.width, bmp.height)
        cropToFill = prevCrop

        if (shouldUpload) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        }

        GLES20.glUseProgram(programId)

        GLES20.glEnableVertexAttribArray(aPosLoc)
        GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
        GLES20.glEnableVertexAttribArray(aTexLoc)
        GLES20.glVertexAttribPointer(aTexLoc, 2, GLES20.GL_FLOAT, false, 0, texBuffer)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
        GLES20.glUniform1i(uTextureLoc, 0)

        // Compute Film Simulation look parameters (saturation, contrast, warmTint, magentaTint)
        val (baseSat, baseContrast, warmTint, magTint) = computeFilmSimParameters(sim)
        val colorFactor = if (sim.isMonochrome) 0f else (baseSat * (1f + s.color * 0.08f)).coerceAtLeast(0f)

        val wbGains = computeWbGains(s, warmTint, magTint)
        val gainR = wbGains[0]
        val gainG = wbGains[1]
        val gainB = wbGains[2]

        val ccLevel = when (ColorChromeLevel.fromId(s.colorChromeEffect)) {
            ColorChromeLevel.STRONG -> 0.24f
            ColorChromeLevel.WEAK -> 0.12f
            ColorChromeLevel.OFF -> 0f
        }
        val ccBlueLevel = when (ColorChromeLevel.fromId(s.colorChromeFxBlue)) {
            ColorChromeLevel.STRONG -> 0.28f
            ColorChromeLevel.WEAK -> 0.14f
            ColorChromeLevel.OFF -> 0f
        }
        val grainOpt = GrainEffectOption.fromId(s.grainEffect)
        val grainAmount = when (grainOpt.roughness) {
            "STRONG" -> 0.075f
            "WEAK" -> 0.038f
            else -> 0f
        }
        val grainScale = if (grainOpt.size == "LARGE") 160f else 310f

        GLES20.glUniform1i(uBypassLoc, if (bypass) 1 else 0)
        GLES20.glUniform1i(uSplitModeLoc, if (splitMode) 1 else 0)
        GLES20.glUniform1f(uSplitPosLoc, splitPos.coerceIn(0.05f, 0.95f))
        GLES20.glUniform1i(uIsMonoLoc, if (sim.isMonochrome) 1 else 0)
        GLES20.glUniform1f(uSaturationLoc, colorFactor)
        GLES20.glUniform1f(uContrastLoc, baseContrast)
        GLES20.glUniform3f(uWbGainLoc, gainR, gainG, gainB)
        GLES20.glUniform1f(uHighlightLoc, s.highlight)
        GLES20.glUniform1f(uShadowLoc, s.shadow)
        GLES20.glUniform1f(uClarityLoc, s.clarity + s.sharpness * 0.35f)
        GLES20.glUniform1f(uColorChromeLoc, ccLevel)
        GLES20.glUniform1f(uColorChromeBlueLoc, ccBlueLevel)
        GLES20.glUniform1f(uGrainAmountLoc, grainAmount)
        GLES20.glUniform1f(uGrainScaleLoc, grainScale)
        val monoWc = if (sim == FilmSimulation.SEPIA) 14f else s.monoWc.toFloat()
        val monoMg = if (sim == FilmSimulation.SEPIA) 3f else s.monoMg.toFloat()
        GLES20.glUniform2f(uMonoShiftLoc, monoWc * 0.0032f, monoMg * 0.0032f)
        val monoWeights = computeMonoFilterWeights(sim)
        GLES20.glUniform3f(uMonoWeightsLoc, monoWeights[0], monoWeights[1], monoWeights[2])

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPosLoc)
        GLES20.glDisableVertexAttribArray(aTexLoc)
    }

    private fun createProgram(vertexSource: String, fragmentSource: String): Int {
        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vShader)
        GLES20.glAttachShader(program, fShader)
        GLES20.glLinkProgram(program)
        GLES20.glDeleteShader(vShader)
        GLES20.glDeleteShader(fShader)
        return program
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = aTexCoord;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vTexCoord;
            uniform sampler2D uTexture;
            uniform int uBypass;
            uniform int uSplitMode;
            uniform float uSplitPos;
            uniform int uIsMono;
            uniform float uSaturation;
            uniform float uContrast;
            uniform vec3 uWbGain;
            uniform float uHighlight;
            uniform float uShadow;
            uniform float uClarity;
            uniform float uColorChrome;
            uniform float uColorChromeBlue;
            uniform float uGrainAmount;
            uniform float uGrainScale;
            uniform vec2 uMonoShift;
            uniform vec3 uMonoWeights;

            float rand(vec2 co) {
                return fract(sin(dot(co.xy, vec2(12.9898, 78.233))) * 43758.5453);
            }

            vec3 applyToneCurve(vec3 c, float contrast, float hi, float sh, float clarity) {
                vec3 res = vec3(0.5) + (c - vec3(0.5)) * contrast;
                // Highlight tone (-2..+4)
                vec3 hiMask = clamp((res - 0.45) / 0.55, 0.0, 1.0);
                res += hi * 0.045 * hiMask;
                // Shadow tone (-2..+4): positive deepens shadows, negative lifts shadows
                vec3 shMask = clamp((0.55 - res) / 0.55, 0.0, 1.0);
                res -= sh * 0.045 * shMask;
                // Midtone clarity micro-contrast
                vec3 midMask = 1.0 - abs(res - 0.5) * 2.0;
                res += (res - 0.5) * clarity * 0.04 * midMask;
                return clamp(res, 0.0, 1.0);
            }

            void main() {
                vec4 src = texture2D(uTexture, vTexCoord);
                if (uBypass == 1 || (uSplitMode == 1 && vTexCoord.x < uSplitPos)) {
                    gl_FragColor = src;
                    return;
                }

                vec3 col = src.rgb * uWbGain;

                if (uIsMono == 1) {
                    float m = clamp(dot(col, uMonoWeights), 0.0, 1.0);
                    vec3 mono = applyToneCurve(vec3(m), uContrast, uHighlight, uShadow, uClarity);
                    float toneWeight = clamp(sin(mono.r * 3.14159) * 1.15, 0.0, 1.0);
                    col = vec3(
                        mono.r + (uMonoShift.x + uMonoShift.y * 0.6) * toneWeight,
                        mono.g - uMonoShift.y * toneWeight,
                        mono.b + (-uMonoShift.x + uMonoShift.y * 0.6) * toneWeight
                    );
                } else {
                    float luma = dot(col, vec3(0.2126, 0.7152, 0.0722));
                    vec3 chroma = col - vec3(luma);
                    col = vec3(luma) + chroma * uSaturation;

                    // Color Chrome Effect: deepens richly saturated colors
                    float satMeasure = length(chroma);
                    col *= (1.0 - uColorChrome * satMeasure * 0.45);

                    // Color Chrome FX Blue: deepens blue sky/water tones
                    float blueDominance = clamp(col.b - max(col.r, col.g), 0.0, 1.0);
                    col.rgb *= (1.0 - uColorChromeBlue * blueDominance * 0.55);

                    col = applyToneCurve(col, uContrast, uHighlight, uShadow, uClarity);
                }

                if (uGrainAmount > 0.001) {
                    float n = rand(floor(vTexCoord * uGrainScale)) - 0.5;
                    col += vec3(n * uGrainAmount);
                }

                gl_FragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
            }
        """
    }
}

internal fun computeMonoFilterWeights(sim: FilmSimulation): FloatArray = when (sim) {
    FilmSimulation.ACROS_YE, FilmSimulation.MONOCHROME_YE -> floatArrayOf(0.42f, 0.52f, 0.06f)
    FilmSimulation.ACROS_R, FilmSimulation.MONOCHROME_R -> floatArrayOf(0.65f, 0.30f, 0.05f)
    FilmSimulation.ACROS_G, FilmSimulation.MONOCHROME_G -> floatArrayOf(0.18f, 0.72f, 0.10f)
    else -> floatArrayOf(0.2126f, 0.7152f, 0.0722f)
}

internal fun computeFilmSimParameters(sim: FilmSimulation): FloatArray = when (sim) {
    FilmSimulation.PROVIA -> floatArrayOf(1.0f, 1.0f, 0.0f, 0.0f)
    FilmSimulation.VELVIA -> floatArrayOf(1.38f, 1.15f, 0.02f, 0.02f)
    FilmSimulation.ASTIA -> floatArrayOf(1.05f, 0.94f, 0.02f, 0.01f)
    FilmSimulation.PRO_NEG_HI -> floatArrayOf(0.90f, 1.06f, 0.0f, 0.0f)
    FilmSimulation.PRO_NEG_STD -> floatArrayOf(0.80f, 0.88f, 0.0f, 0.0f)
    FilmSimulation.CLASSIC_CHROME -> floatArrayOf(0.72f, 1.12f, 0.03f, -0.02f)
    FilmSimulation.REALA_ACE -> floatArrayOf(0.98f, 1.06f, 0.01f, 0.0f)
    FilmSimulation.CLASSIC_NEG -> floatArrayOf(0.88f, 1.18f, 0.05f, -0.03f)
    FilmSimulation.NOSTALGIC_NEG -> floatArrayOf(0.95f, 0.96f, 0.08f, 0.03f)
    FilmSimulation.ETERNA -> floatArrayOf(0.62f, 0.82f, -0.01f, 0.0f)
    FilmSimulation.ETERNA_BLEACH_BYPASS -> floatArrayOf(0.36f, 1.28f, -0.02f, 0.0f)
    FilmSimulation.ACROS, FilmSimulation.ACROS_YE, FilmSimulation.ACROS_R, FilmSimulation.ACROS_G ->
        floatArrayOf(0.0f, 1.16f, 0.0f, 0.0f)
    FilmSimulation.MONOCHROME, FilmSimulation.MONOCHROME_YE, FilmSimulation.MONOCHROME_R, FilmSimulation.MONOCHROME_G ->
        floatArrayOf(0.0f, 1.04f, 0.0f, 0.0f)
    FilmSimulation.SEPIA -> floatArrayOf(0.0f, 1.02f, 0.08f, 0.02f)
}

internal fun computeWbGains(s: RecipeSettings, warmTint: Float, magTint: Float): FloatArray {
    val wbMode = WhiteBalanceMode.fromId(s.whiteBalance)
    val kelvinDelta = when (wbMode) {
        WhiteBalanceMode.COLOR_TEMP -> (s.wbColorTemp - 5500) / 4500f
        WhiteBalanceMode.SHADE -> 0.16f
        WhiteBalanceMode.INCANDESCENT -> -0.22f
        WhiteBalanceMode.AUTO_AMBIENCE_PRIORITY -> 0.08f
        WhiteBalanceMode.AUTO_WHITE_PRIORITY -> -0.05f
        else -> 0f
    }
    val gainR = 1f + s.wbShiftR * 0.025f + warmTint + kelvinDelta * 0.18f
    val gainB = 1f + s.wbShiftB * 0.028f - warmTint - kelvinDelta * 0.18f
    val gainG = 1f - magTint * 0.5f
    return floatArrayOf(gainR, gainG, gainB)
}

/**
 * Reusable OpenGL ES 2.0 Composable view for rendering a recipe on a bitmap.
 */
@Composable
fun FujiGlShaderView(
    bitmap: Bitmap,
    simulation: FilmSimulation,
    settings: RecipeSettings,
    showBeforeOriginal: Boolean = false,
    splitBeforeAfter: Boolean = false,
    splitPosition: Float = 0.5f,
    cropToFill: Boolean = false,
    zOrderMediaOverlay: Boolean = false,
    modifier: Modifier = Modifier
) {
    val renderer = remember { FujiRecipeGlRenderer() }
    var glViewRef by remember { mutableStateOf<GLSurfaceView?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(bitmap, simulation, settings, showBeforeOriginal, splitBeforeAfter, splitPosition, cropToFill) {
        synchronized(renderer) {
            if (renderer.bitmap !== bitmap) {
                renderer.bitmap = bitmap
                renderer.bitmapDirty = true
            }
            renderer.simulation = simulation
            renderer.settings = settings
            renderer.showBeforeOriginal = showBeforeOriginal
            renderer.splitBeforeAfter = splitBeforeAfter
            renderer.splitPosition = splitPosition
            renderer.cropToFill = cropToFill
        }
        glViewRef?.requestRender()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> glViewRef?.onPause()
                Lifecycle.Event.ON_RESUME -> {
                    glViewRef?.onResume()
                    glViewRef?.requestRender()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glViewRef?.onPause()
            glViewRef = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            GLSurfaceView(ctx).apply {
                setEGLContextClientVersion(2)
                if (zOrderMediaOverlay) {
                    setZOrderMediaOverlay(true)
                }
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                glViewRef = this
            }
        },
        update = { view ->
            glViewRef = view
        }
    )
}

/**
 * Interactive Visual Preview Panel for the Constructor (Section 7):
 * - 5 built-in test scenes (Портрет, Пейзаж, Улица, Город, Природа)
 * - Before / After split & hold toggle
 * - Side-by-side 2-recipe comparison
 * - Fullscreen view
 * - Mandatory approximation disclaimer
 */
@Composable
fun InteractiveRecipePreviewPanel(
    simulation: FilmSimulation,
    settings: RecipeSettings,
    comparisonCandidates: List<Recipe> = emptyList(),
    customPhotoUri: Uri? = null,
    onCustomPhotoSelected: ((Uri?) -> Unit)? = null,
    onUpdateSettings: ((FilmSimulation, RecipeSettings) -> Unit)? = null,
    resetSignal: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedScene by remember { mutableStateOf<TestSceneType?>(null) }
    val mixedLibraryAssets = remember {
        TestSceneType.entries
            .mapNotNull { it.galleryAssets.shuffled().firstOrNull() }
            .plus(TestSceneType.entries.flatMap { it.galleryAssets }.shuffled())
            .distinct()
            .take(12)
    }
    var localCustomPhotoUri by remember { mutableStateOf<Uri?>(null) }
    val effectiveCustomUri = customPhotoUri ?: localCustomPhotoUri
    var useCustomPhoto by remember(effectiveCustomUri) { mutableStateOf(effectiveCustomUri != null) }
    LaunchedEffect(customPhotoUri) {
        useCustomPhoto = customPhotoUri != null
    }
    var customPhotoBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showBeforeOnly by remember { mutableStateOf(false) }
    var splitMode by remember { mutableStateOf(false) }
    var splitPosition by remember { mutableFloatStateOf(0.5f) }
    LaunchedEffect(resetSignal) {
        if (resetSignal > 0) splitPosition = 0.5f
    }
    var isFullscreen by remember { mutableStateOf(false) }
    var compareRecipe by remember { mutableStateOf<Recipe?>(null) }
    var showComparePicker by remember { mutableStateOf(false) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            if (onCustomPhotoSelected != null) {
                onCustomPhotoSelected(uri)
            } else {
                localCustomPhotoUri = uri
            }
            useCustomPhoto = true
        }
    }

    LaunchedEffect(effectiveCustomUri) {
        val uri = effectiveCustomUri
        customPhotoBitmap = if (uri != null) {
            withContext(Dispatchers.IO) {
                PreviewBitmapLoader.loadBitmapFromUri(context, uri, maxDimension = 1024)
            }
        } else {
            null
        }
    }

    val sceneAssets = remember(selectedScene, mixedLibraryAssets) {
        (selectedScene?.galleryAssets ?: mixedLibraryAssets).distinct()
    }
    val scenePagerState = rememberPagerState(pageCount = { sceneAssets.size })
    LaunchedEffect(selectedScene) {
        scenePagerState.scrollToPage(0)
    }
    val fallbackScene = selectedScene ?: TestSceneType.UNIVERSAL
    val currentSceneAsset = sceneAssets[scenePagerState.currentPage.coerceIn(0, sceneAssets.lastIndex)]
    val sceneBitmap = remember(currentSceneAsset, fallbackScene) {
        PreviewBitmapLoader.loadBitmap(context, currentSceneAsset, fallbackScene)
    }
    val activeBitmap = if (useCustomPhoto && customPhotoBitmap != null) customPhotoBitmap!! else sceneBitmap

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Compact Top Viewport (fills available space inside the pinned top half)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
            ) {
                if (!isFullscreen && compareRecipe == null) {
                    if (!useCustomPhoto && !splitMode) {
                        HorizontalPager(
                            state = scenePagerState,
                            modifier = Modifier.fillMaxSize()
                        ) { page ->
                            val pageAsset = sceneAssets[page]
                            val pageBmp = remember(pageAsset, fallbackScene) {
                                PreviewBitmapLoader.loadBitmap(context, pageAsset, fallbackScene)
                            }
                            FujiGlShaderView(
                                bitmap = pageBmp,
                                simulation = simulation,
                                settings = settings,
                                showBeforeOriginal = showBeforeOnly,
                                splitBeforeAfter = false,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            repeat(sceneAssets.size) { idx ->
                                Box(
                                    modifier = Modifier
                                        .size(if (scenePagerState.currentPage == idx) 7.dp else 5.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (scenePagerState.currentPage == idx) MaterialTheme.colorScheme.primary
                                            else Color.White.copy(alpha = 0.55f)
                                        )
                                )
                            }
                        }
                    } else {
                        FujiGlShaderView(
                            bitmap = activeBitmap,
                            simulation = simulation,
                            settings = settings,
                            showBeforeOriginal = showBeforeOnly,
                            splitBeforeAfter = splitMode,
                            splitPosition = splitPosition,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (splitMode) {
                        DraggableSplitOverlay(
                            splitPosition = splitPosition,
                            bitmap = activeBitmap,
                            onPositionChange = { splitPosition = it },
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(6.dp)
                        ) {
                            BadgePill("До")
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp)
                        ) {
                            BadgePill("После")
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                        ) {
                            BadgePill(simulation.shortName)
                        }
                    }
                } else if (!isFullscreen && compareRecipe != null) {
                    BackHandler { compareRecipe = null }
                    val other = compareRecipe!!
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(8.dp))
                        ) {
                            FujiGlShaderView(
                                bitmap = activeBitmap,
                                simulation = simulation,
                                settings = settings,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(Modifier.padding(4.dp)) { BadgePill("Текущий") }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(8.dp))
                        ) {
                            FujiGlShaderView(
                                bitmap = activeBitmap,
                                simulation = other.filmSimulationEnum,
                                settings = other.settings,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(Modifier.padding(4.dp)) { BadgePill(other.name.take(14)) }
                        }
                    }
                }

                // Floating fullscreen & compare buttons on top-right of preview
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (comparisonCandidates.isNotEmpty()) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.clickable {
                                if (compareRecipe != null) compareRecipe = null
                                else showComparePicker = true
                            }
                        ) {
                            Icon(
                                Icons.Default.CompareArrows,
                                contentDescription = "Сравнить",
                                tint = if (compareRecipe != null) Color(0xFFE59849) else Color.White,
                                modifier = Modifier.padding(6.dp).size(18.dp)
                            )
                        }
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable { isFullscreen = true }
                    ) {
                        Icon(
                            Icons.Default.Fullscreen,
                            contentDescription = "На весь экран",
                            tint = Color.White,
                            modifier = Modifier.padding(6.dp).size(18.dp)
                        )
                    }
                }
            }

            // Single compact control strip: До/После + Моё фото (if loaded) + Из галереи + 5 scenes
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (compareRecipe == null) {
                    item {
                        FilterChip(
                            selected = splitMode,
                            onClick = { splitMode = !splitMode },
                            label = { Text("До/После", fontSize = 11.sp) }
                        )
                    }
                }
                if (customPhotoBitmap != null) {
                    item {
                        FilterChip(
                            selected = useCustomPhoto,
                            onClick = { useCustomPhoto = true },
                            label = { Text("Моё фото", fontSize = 11.sp) }
                        )
                    }
                }
                item {
                    FilterChip(
                        selected = false,
                        onClick = {
                            galleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Default.PhotoLibrary,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        label = { Text(if (customPhotoBitmap != null) "Другое фото" else "Из галереи", fontSize = 11.sp) }
                    )
                }
                item {
                    FilterChip(
                        selected = !useCustomPhoto && selectedScene == null,
                        onClick = {
                            useCustomPhoto = false
                            selectedScene = null
                        },
                        label = { Text("Случайно", fontSize = 11.sp) }
                    )
                }
                items(TestSceneType.entries) { scene ->
                    FilterChip(
                        selected = !useCustomPhoto && selectedScene == scene,
                        onClick = {
                            useCustomPhoto = false
                            selectedScene = scene
                        },
                        label = { Text(scene.titleRu, fontSize = 11.sp) }
                    )
                }
            }

            Text(
                text = "Приближённый предпросмотр · Итоговый JPEG создаётся камерой X-M5",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
    }

    if (showComparePicker) {
        AlertDialog(
            onDismissRequest = { showComparePicker = false },
            title = { Text("Выберите рецепт для сравнения") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    comparisonCandidates.take(6).forEach { cand ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    compareRecipe = cand
                                    splitMode = false
                                    showComparePicker = false
                                },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text(cand.name, fontWeight = FontWeight.Bold)
                                Text(cand.settings.shortSummary(cand.filmSimulationEnum), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showComparePicker = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (isFullscreen) {
        var showSidePanel by remember { mutableStateOf(false) }
        val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        val hostContext = LocalContext.current
        DisposableEffect(Unit) {
            var c: Context? = hostContext
            while (c is ContextWrapper && c !is Activity) {
                c = c.baseContext
            }
            val hostActivity = c as? Activity
            hostActivity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
            onDispose {
                hostActivity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
        Dialog(
            onDismissRequest = { isFullscreen = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            val view = LocalView.current
            LaunchedEffect(isLandscape) {
                (view.parent as? DialogWindowProvider)?.window?.let { w ->
                    w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    w.setBackgroundDrawable(ColorDrawable(android.graphics.Color.BLACK))
                    w.setDimAmount(1f)
                    w.statusBarColor = android.graphics.Color.BLACK
                    w.navigationBarColor = android.graphics.Color.BLACK
                    w.attributes = w.attributes.apply {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                    WindowCompat.setDecorFitsSystemWindows(w, false)
                    val controller = WindowInsetsControllerCompat(w, view)
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            }
            DisposableEffect(Unit) {
                onDispose {
                    (view.parent as? DialogWindowProvider)?.window?.let { w ->
                        WindowInsetsControllerCompat(w, view).show(WindowInsetsCompat.Type.systemBars())
                    }
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .displayCutoutPadding()
            ) {
                val safeWidth = maxWidth
                val safeHeight = maxHeight

                if (isLandscape) {
                    // Landscape: settings panel docked on the LEFT with comfortable screen margins
                    val panelWidth = minOf(255.dp, safeWidth * 0.38f)
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (showSidePanel) {
                            Surface(
                                modifier = Modifier
                                    .width(panelWidth)
                                    .fillMaxHeight()
                                    .padding(bottom = 12.dp),
                                color = Color(0xFF14161B),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                FullscreenSidePanelBody(
                                    simulation = simulation,
                                    settings = settings,
                                    onUpdateSettings = onUpdateSettings
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            FullscreenPreviewViewport(
                                useCustomPhoto = useCustomPhoto,
                                splitMode = splitMode,
                                scenePagerState = scenePagerState,
                                sceneAssets = sceneAssets,
                                selectedScene = selectedScene,
                                activeBitmap = activeBitmap,
                                simulation = simulation,
                                settings = settings,
                                splitPosition = splitPosition,
                                onSplitPositionChange = { splitPosition = it },
                                modifier = Modifier.fillMaxSize()
                            )

                            FullscreenActionButtons(
                                showSidePanel = showSidePanel,
                                selectedScene = selectedScene,
                                useCustomPhoto = useCustomPhoto,
                                onSelectScene = { scene ->
                                    useCustomPhoto = false
                                    selectedScene = scene
                                },
                                onTogglePanel = { showSidePanel = !showSidePanel },
                                onClose = { isFullscreen = false },
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .padding(8.dp)
                            )
                        }
                    }
                } else {
                    // Portrait: top action bar + non-overlapping photo area + optional bottom settings panel with margins
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FullscreenActionButtons(
                            showSidePanel = showSidePanel,
                            selectedScene = selectedScene,
                            useCustomPhoto = useCustomPhoto,
                            onSelectScene = { scene ->
                                useCustomPhoto = false
                                selectedScene = scene
                            },
                            onTogglePanel = { showSidePanel = !showSidePanel },
                            onClose = { isFullscreen = false },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(if (showSidePanel) 0.54f else 1f)
                        ) {
                            FullscreenPreviewViewport(
                                useCustomPhoto = useCustomPhoto,
                                splitMode = splitMode,
                                scenePagerState = scenePagerState,
                                sceneAssets = sceneAssets,
                                selectedScene = selectedScene,
                                activeBitmap = activeBitmap,
                                simulation = simulation,
                                settings = settings,
                                splitPosition = splitPosition,
                                onSplitPositionChange = { splitPosition = it },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        if (showSidePanel) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(0.46f)
                                    .padding(bottom = 12.dp),
                                color = Color(0xFF14161B),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                FullscreenSidePanelBody(
                                    simulation = simulation,
                                    settings = settings,
                                    onUpdateSettings = onUpdateSettings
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
private fun FullscreenPreviewViewport(
    useCustomPhoto: Boolean,
    splitMode: Boolean,
    scenePagerState: androidx.compose.foundation.pager.PagerState,
    sceneAssets: List<String>,
    selectedScene: TestSceneType?,
    activeBitmap: Bitmap,
    simulation: FilmSimulation,
    settings: RecipeSettings,
    splitPosition: Float,
    onSplitPositionChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val fallbackScene = selectedScene ?: TestSceneType.UNIVERSAL
    Box(modifier = modifier) {
        if (!useCustomPhoto && !splitMode) {
            HorizontalPager(
                state = scenePagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val pageAsset = sceneAssets[page]
                val pageBmp = remember(pageAsset, fallbackScene) {
                    PreviewBitmapLoader.loadBitmap(context, pageAsset, fallbackScene)
                }
                FujiGlShaderView(
                    bitmap = pageBmp,
                    simulation = simulation,
                    settings = settings,
                    showBeforeOriginal = false,
                    splitBeforeAfter = false,
                    cropToFill = false,
                    zOrderMediaOverlay = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                repeat(sceneAssets.size) { idx ->
                    Box(
                        modifier = Modifier
                            .size(if (scenePagerState.currentPage == idx) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (scenePagerState.currentPage == idx) Color.White
                                else Color.White.copy(alpha = 0.45f)
                            )
                    )
                }
            }
        } else {
            FujiGlShaderView(
                bitmap = activeBitmap,
                simulation = simulation,
                settings = settings,
                showBeforeOriginal = false,
                splitBeforeAfter = splitMode,
                splitPosition = splitPosition,
                cropToFill = false,
                zOrderMediaOverlay = true,
                modifier = Modifier.fillMaxSize()
            )
            if (splitMode) {
                DraggableSplitOverlay(
                    splitPosition = splitPosition,
                    bitmap = activeBitmap,
                    onPositionChange = onSplitPositionChange,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun FullscreenActionButtons(
    showSidePanel: Boolean,
    selectedScene: TestSceneType?,
    useCustomPhoto: Boolean,
    onSelectScene: (TestSceneType?) -> Unit,
    onTogglePanel: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCategoryMenu by remember { mutableStateOf(false) }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = Color(0xCC14161B),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.clickable { onClose() }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Close, contentDescription = "Закрыть", tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Закрыть", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }

        Box {
            Surface(
                color = Color(0xCC14161B),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.clickable { showCategoryMenu = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (useCustomPhoto) "Своё фото" else (selectedScene?.titleRu ?: "Случайно"),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Spacer(Modifier.width(2.dp))
                    Icon(
                        Icons.Default.ArrowDropDown,
                        contentDescription = "Выбрать категорию фото",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            DropdownMenu(
                expanded = showCategoryMenu,
                onDismissRequest = { showCategoryMenu = false }
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Случайно",
                            fontWeight = if (!useCustomPhoto && selectedScene == null) FontWeight.Bold else FontWeight.Normal,
                            color = if (!useCustomPhoto && selectedScene == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    onClick = {
                        showCategoryMenu = false
                        onSelectScene(null)
                    }
                )
                TestSceneType.entries.forEach { scene ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = scene.titleRu,
                                fontWeight = if (!useCustomPhoto && selectedScene == scene) FontWeight.Bold else FontWeight.Normal,
                                color = if (!useCustomPhoto && selectedScene == scene) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        onClick = {
                            showCategoryMenu = false
                            onSelectScene(scene)
                        }
                    )
                }
            }
        }

        Surface(
            color = if (showSidePanel) MaterialTheme.colorScheme.primary else Color(0xCC14161B),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.clickable { onTogglePanel() }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Tune,
                    contentDescription = "Настройки",
                    tint = if (showSidePanel) MaterialTheme.colorScheme.onPrimary else Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    "Настройки",
                    color = if (showSidePanel) MaterialTheme.colorScheme.onPrimary else Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun DraggableSplitOverlay(
    splitPosition: Float,
    bitmap: Bitmap,
    onPositionChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestSplitPos by rememberUpdatedState(splitPosition)
    val latestOnChange by rememberUpdatedState(onPositionChange)
    BoxWithConstraints(
        modifier = modifier.pointerInput(bitmap) {
            detectHorizontalDragGestures { change, dragAmount ->
                change.consume()
                val boxW = size.width.toFloat().coerceAtLeast(1f)
                val boxH = size.height.toFloat().coerceAtLeast(1f)
                val viewAspect = boxW / boxH
                val bmpAspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()
                val imgW = if (bmpAspect > viewAspect) boxW else boxH * bmpAspect
                val next = (latestSplitPos + dragAmount / imgW).coerceIn(0.05f, 0.95f)
                latestOnChange(next)
            }
        }
    ) {
        val density = LocalDensity.current
        val boxW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val boxH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val viewAspect = boxW / boxH
        val bmpAspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()
        val imgW = if (bmpAspect > viewAspect) boxW else boxH * bmpAspect
        val imgH = if (bmpAspect > viewAspect) boxW / bmpAspect else boxH
        val imgLeft = (boxW - imgW) * 0.5f
        val imgTop = (boxH - imgH) * 0.5f

        val handleX = imgLeft + imgW * splitPosition.coerceIn(0.05f, 0.95f)
        val handleHalfPx = with(density) { 18.dp.toPx() }
        val lineHalfPx = with(density) { 1.dp.toPx() }
        val centerYPx = boxH * 0.5f
        val imgHDp = with(density) { imgH.toDp() }

        // Single crisp divider line locked to handleX
        Box(
            modifier = Modifier
                .offset { IntOffset((handleX - lineHalfPx).roundToInt(), imgTop.roundToInt()) }
                .width(2.dp)
                .height(imgHDp)
                .background(Color(0xE6FF9124))
        )

        // Centered grab handle with left-right arrows
        Box(
            modifier = Modifier
                .offset { IntOffset((handleX - handleHalfPx).roundToInt(), (centerYPx - handleHalfPx).roundToInt()) }
                .size(36.dp)
                .clip(CircleShape)
                .background(Color(0xFFFF9124)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.CompareArrows,
                contentDescription = "Двигать границу До/После",
                tint = Color.Black,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun FullscreenSidePanelBody(
    simulation: FilmSimulation,
    settings: RecipeSettings,
    onUpdateSettings: ((FilmSimulation, RecipeSettings) -> Unit)?
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val editable = onUpdateSettings != null
        val sims = FilmSimulation.entries
        CompactFullscreenRow(
            label = "Плёнка",
            value = simulation.shortName,
            canStep = editable,
            onPrev = {
                val idx = (sims.indexOf(simulation) - 1 + sims.size) % sims.size
                onUpdateSettings?.invoke(sims[idx], settings)
            },
            onNext = {
                val idx = (sims.indexOf(simulation) + 1) % sims.size
                onUpdateSettings?.invoke(sims[idx], settings)
            }
        )
        val drs = DynamicRangeOption.entries
        val curDr = DynamicRangeOption.fromId(settings.dynamicRange)
        CompactFullscreenRow(
            label = "DR",
            value = curDr.jsonId,
            canStep = editable,
            onPrev = {
                val idx = (drs.indexOf(curDr) - 1 + drs.size) % drs.size
                onUpdateSettings?.invoke(simulation, settings.copy(dynamicRange = drs[idx].jsonId))
            },
            onNext = {
                val idx = (drs.indexOf(curDr) + 1) % drs.size
                onUpdateSettings?.invoke(simulation, settings.copy(dynamicRange = drs[idx].jsonId))
            }
        )
        val wbs = WhiteBalanceMode.entries
        val curWb = WhiteBalanceMode.fromId(settings.whiteBalance)
        CompactFullscreenRow(
            label = "ББ",
            value = if (curWb == WhiteBalanceMode.COLOR_TEMP) "${settings.wbColorTemp}K" else curWb.displayName.take(10),
            canStep = editable,
            onPrev = {
                val idx = (wbs.indexOf(curWb) - 1 + wbs.size) % wbs.size
                onUpdateSettings?.invoke(simulation, settings.copy(whiteBalance = wbs[idx].jsonId))
            },
            onNext = {
                val idx = (wbs.indexOf(curWb) + 1) % wbs.size
                onUpdateSettings?.invoke(simulation, settings.copy(whiteBalance = wbs[idx].jsonId))
            }
        )

        if (curWb == WhiteBalanceMode.COLOR_TEMP) {
            CompactFullscreenRow(
                label = "Кельвин",
                value = "${settings.wbColorTemp}K",
                canStep = editable,
                onPrev = {
                    val nextK = (settings.wbColorTemp - 200).coerceIn(2500, 10000)
                    onUpdateSettings?.invoke(simulation, settings.copy(wbColorTemp = nextK))
                },
                onNext = {
                    val nextK = (settings.wbColorTemp + 200).coerceIn(2500, 10000)
                    onUpdateSettings?.invoke(simulation, settings.copy(wbColorTemp = nextK))
                }
            )
        }

        FullscreenIntSliderRow(
            label = "ББ сдвиг R",
            value = settings.wbShiftR,
            range = -9..9,
            enabled = editable
        ) { onUpdateSettings?.invoke(simulation, settings.copy(wbShiftR = it)) }

        FullscreenIntSliderRow(
            label = "ББ сдвиг B",
            value = settings.wbShiftB,
            range = -9..9,
            enabled = editable
        ) { onUpdateSettings?.invoke(simulation, settings.copy(wbShiftB = it)) }

        FullscreenHalfStepSliderRow(
            label = "Света (Highlights)",
            value = settings.highlight,
            enabled = editable
        ) { onUpdateSettings?.invoke(simulation, settings.copy(highlight = it)) }

        FullscreenHalfStepSliderRow(
            label = "Тени (Shadows)",
            value = settings.shadow,
            enabled = editable
        ) { onUpdateSettings?.invoke(simulation, settings.copy(shadow = it)) }

        if (simulation.isMonochrome) {
            if (simulation.supportsMonoToning) {
                FullscreenIntSliderRow(
                    label = "Тон Т/Х",
                    value = settings.monoWc,
                    range = -18..18,
                    enabled = editable
                ) { onUpdateSettings?.invoke(simulation, settings.copy(monoWc = it)) }

                FullscreenIntSliderRow(
                    label = "Тон П/З",
                    value = settings.monoMg,
                    range = -18..18,
                    enabled = editable
                ) { onUpdateSettings?.invoke(simulation, settings.copy(monoMg = it)) }
            }
        } else {
            FullscreenIntSliderRow(
                label = "Цвет",
                value = settings.color,
                range = -4..4,
                enabled = editable
            ) { onUpdateSettings?.invoke(simulation, settings.copy(color = it)) }
        }

        FullscreenIntSliderRow(
            label = "Резкость",
            value = settings.sharpness,
            range = -4..4,
            enabled = editable
        ) { onUpdateSettings?.invoke(simulation, settings.copy(sharpness = it)) }

        FullscreenIntSliderRow(
            label = "Чёткость",
            value = settings.clarity,
            range = -5..5,
            enabled = editable
        ) { onUpdateSettings?.invoke(simulation, settings.copy(clarity = it)) }

        FullscreenIntSliderRow(
            label = "Шумодав",
            value = settings.highIsoNr,
            range = -4..4,
            enabled = editable
        ) { onUpdateSettings?.invoke(simulation, settings.copy(highIsoNr = it)) }

        val grains = GrainEffectOption.entries
        val curGrain = GrainEffectOption.fromId(settings.grainEffect)
        CompactFullscreenRow(
            label = "Зерно",
            value = curGrain.displayName.take(10),
            canStep = editable,
            onPrev = {
                val idx = (grains.indexOf(curGrain) - 1 + grains.size) % grains.size
                onUpdateSettings?.invoke(simulation, settings.copy(grainEffect = grains[idx].jsonId))
            },
            onNext = {
                val idx = (grains.indexOf(curGrain) + 1) % grains.size
                onUpdateSettings?.invoke(simulation, settings.copy(grainEffect = grains[idx].jsonId))
            }
        )
        val ccs = ColorChromeLevel.entries
        val curCc = ColorChromeLevel.fromId(settings.colorChromeEffect)
        CompactFullscreenRow(
            label = "CC Effect",
            value = curCc.displayName,
            canStep = editable,
            onPrev = {
                val idx = (ccs.indexOf(curCc) - 1 + ccs.size) % ccs.size
                onUpdateSettings?.invoke(simulation, settings.copy(colorChromeEffect = ccs[idx].jsonId))
            },
            onNext = {
                val idx = (ccs.indexOf(curCc) + 1) % ccs.size
                onUpdateSettings?.invoke(simulation, settings.copy(colorChromeEffect = ccs[idx].jsonId))
            }
        )
        val curCcb = ColorChromeLevel.fromId(settings.colorChromeFxBlue)
        CompactFullscreenRow(
            label = "FX Blue",
            value = curCcb.displayName,
            canStep = editable,
            onPrev = {
                val idx = (ccs.indexOf(curCcb) - 1 + ccs.size) % ccs.size
                onUpdateSettings?.invoke(simulation, settings.copy(colorChromeFxBlue = ccs[idx].jsonId))
            },
            onNext = {
                val idx = (ccs.indexOf(curCcb) + 1) % ccs.size
                onUpdateSettings?.invoke(simulation, settings.copy(colorChromeFxBlue = ccs[idx].jsonId))
            }
        )
    }
}

@Composable
private fun FullscreenIntSliderRow(
    label: String,
    value: Int,
    range: IntRange,
    enabled: Boolean,
    onChange: (Int) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = Color(0xFFB8BEC8), fontSize = 11.sp)
            Text(
                text = if (value > 0) "+$value" else value.toString(),
                color = MaterialTheme.colorScheme.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { if (enabled) onChange(it.roundToInt().coerceIn(range.first, range.last)) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceAtLeast(0),
            enabled = enabled,
            modifier = Modifier.height(28.dp)
        )
    }
}

@Composable
private fun FullscreenHalfStepSliderRow(
    label: String,
    value: Float,
    enabled: Boolean,
    onChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = Color(0xFFB8BEC8), fontSize = 11.sp)
            val txt = if (value % 1f == 0f) value.toInt().toString() else String.format(java.util.Locale.US, "%.1f", value)
            Text(
                text = if (value > 0f) "+$txt" else txt,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value,
            onValueChange = { raw ->
                if (enabled) {
                    val snapped = ((raw * 2f).roundToInt() / 2f).coerceIn(-2f, 4f)
                    onChange(snapped)
                }
            },
            valueRange = -2f..4f,
            steps = 11,
            enabled = enabled,
            modifier = Modifier.height(28.dp)
        )
    }
}

@Composable
private fun CompactFullscreenRow(
    label: String,
    value: String,
    canStep: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color(0xFFB8BEC8),
            fontSize = 11.sp,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(4.dp))
        if (canStep) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Surface(
                    color = Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(5.dp),
                    modifier = Modifier.clickable { onPrev() }
                ) {
                    Text("‹", color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                }
                Text(
                    text = value,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(64.dp)
                )
                Surface(
                    color = Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(5.dp),
                    modifier = Modifier.clickable { onNext() }
                ) {
                    Text("›", color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                }
            }
        } else {
            Text(
                text = value,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BadgePill(text: String) {
    Surface(
        color = Color.Black.copy(alpha = 0.65f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
