package com.fujirecipe.manager.recipelibrary

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.fujirecipe.manager.recipepreview.PreviewBitmapLoader
import com.google.zxing.DecodeHintType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fujirecipe.manager.localstorage.model.Recipe
import com.fujirecipe.manager.localstorage.model.RecipeCategory
import com.fujirecipe.manager.localstorage.model.RecipeSettings
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.URLDecoder

object QrRecipeCodec {
    private const val SHARE_BASE = "https://nqam.github.io/fujifilm-recipe-creator/?r="
    private val json = Json { ignoreUnknownKeys = true }

    fun encodeToShareUrl(recipe: Recipe): String {
        val s = recipe.settings
        val settingsObj = buildJsonObject {
            put("dynamic_range", s.dynamicRange)
            put("d_range_priority", s.dRangePriority)
            put("white_balance", s.whiteBalance)
            put("wb_color_temp", s.wbColorTemp)
            put("wb_shift_r", s.wbShiftR)
            put("wb_shift_b", s.wbShiftB)
            put("highlight", s.highlight)
            put("shadow", s.shadow)
            put("color", s.color)
            put("sharpness", s.sharpness)
            put("high_iso_nr", s.highIsoNr)
            put("clarity", s.clarity)
            put("grain_effect", s.grainEffect)
            put("color_chrome_effect", s.colorChromeEffect)
            put("color_chrome_fx_blue", s.colorChromeFxBlue)
            put("mono_wc", s.monoWc)
            put("mono_mg", s.monoMg)
        }
        val compact = buildJsonObject {
            put("v", 1)
            put("n", recipe.name.take(60))
            put("c", recipe.category)
            put("s", recipe.simulation)
            put("d", recipe.description.take(180))
            put("p", settingsObj)
        }
        val b64 = Base64.encodeToString(
            compact.toString().toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        return "$SHARE_BASE$b64"
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val rowOffset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[rowOffset + x] = if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE
            }
        }
        return Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
    }

    fun decodeFromBitmap(context: Context, uri: Uri): String? {
        return try {
            val bmp = PreviewBitmapLoader.loadBitmapFromUri(context, uri, maxDimension = 1024) ?: return null
            val w = bmp.width
            val h = bmp.height
            val pixels = IntArray(w * h)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val binary = BinaryBitmap(HybridBinarizer(source))
            val hints = mapOf(
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)
            )
            MultiFormatReader().decode(binary, hints).text
        } catch (_: Exception) {
            null
        }
    }

    fun decodeRecipe(raw: String): Recipe? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return try {
            val jsonStr = when {
                trimmed.startsWith("http://") || trimmed.startsWith("https://") -> {
                    val rParam = Uri.parse(trimmed).getQueryParameter("r") ?: return null
                    String(Base64.decode(rParam, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING), Charsets.UTF_8)
                }
                trimmed.startsWith("FR1:") -> {
                    String(Base64.decode(trimmed.removePrefix("FR1:"), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING), Charsets.UTF_8)
                }
                trimmed.startsWith("{") -> trimmed
                else -> return null
            }
            val obj = json.parseToJsonElement(jsonStr).jsonObject
            parseCompactOrFull(obj)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseCompactOrFull(obj: JsonObject): Recipe? {
        val name = obj["n"]?.jsonPrimitive?.content ?: obj["name"]?.jsonPrimitive?.content ?: return null
        val sim = obj["s"]?.jsonPrimitive?.content ?: obj["simulation"]?.jsonPrimitive?.content ?: return null
        val rawCat = obj["c"]?.jsonPrimitive?.content ?: obj["category"]?.jsonPrimitive?.content ?: "universal"
        val cat = RecipeCategory.fromId(rawCat).id
        val desc = obj["d"]?.jsonPrimitive?.content ?: obj["description"]?.jsonPrimitive?.content ?: ""
        val pObj = (obj["p"] ?: obj["settings"])?.jsonObject ?: return null

        val settings = RecipeSettings(
            dynamicRange = pObj["dynamic_range"]?.jsonPrimitive?.content ?: "DR100",
            dRangePriority = pObj["d_range_priority"]?.jsonPrimitive?.content ?: "OFF",
            whiteBalance = pObj["white_balance"]?.jsonPrimitive?.content ?: "DAYLIGHT",
            wbColorTemp = pObj["wb_color_temp"]?.jsonPrimitive?.intOrNull ?: 5500,
            wbShiftR = pObj["wb_shift_r"]?.jsonPrimitive?.intOrNull ?: 0,
            wbShiftB = pObj["wb_shift_b"]?.jsonPrimitive?.intOrNull ?: 0,
            highlight = pObj["highlight"]?.jsonPrimitive?.floatOrNull ?: 0f,
            shadow = pObj["shadow"]?.jsonPrimitive?.floatOrNull ?: 0f,
            color = pObj["color"]?.jsonPrimitive?.intOrNull ?: 0,
            sharpness = pObj["sharpness"]?.jsonPrimitive?.intOrNull ?: 0,
            highIsoNr = pObj["high_iso_nr"]?.jsonPrimitive?.intOrNull ?: 0,
            clarity = pObj["clarity"]?.jsonPrimitive?.intOrNull ?: 0,
            grainEffect = pObj["grain_effect"]?.jsonPrimitive?.content ?: "OFF",
            colorChromeEffect = pObj["color_chrome_effect"]?.jsonPrimitive?.content ?: "OFF",
            colorChromeFxBlue = pObj["color_chrome_fx_blue"]?.jsonPrimitive?.content ?: "OFF",
            monoWc = pObj["mono_wc"]?.jsonPrimitive?.intOrNull ?: 0,
            monoMg = pObj["mono_mg"]?.jsonPrimitive?.intOrNull ?: 0
        )

        return Recipe(
            id = "qr_${System.currentTimeMillis()}",
            name = name,
            description = desc,
            category = cat,
            simulation = sim,
            settings = settings,
            preview = "assets/recipe-previews/$cat-01.jpg",
            isUserCreated = true
        )
    }
}

@Composable
fun QrExportDialog(
    recipe: Recipe,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val shareUrl = remember(recipe) { QrRecipeCodec.encodeToShareUrl(recipe) }
    val qrBitmap by produceState<Bitmap?>(initialValue = null, key1 = shareUrl) {
        value = withContext(Dispatchers.Default) {
            QrRecipeCodec.generateQrBitmap(shareUrl, 512)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("QR-код рецепта", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Отсканируйте QR-код на iPhone или ПК для открытия в веб-версии или другом устройстве.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap!!.asImageBitmap(),
                        contentDescription = recipe.name,
                        modifier = Modifier
                            .size(220.dp)
                            .background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(12.dp))
                            .padding(8.dp)
                    )
                } else {
                    Text("Генерация QR…", style = MaterialTheme.typography.bodySmall)
                }
                Text(recipe.name, fontWeight = FontWeight.SemiBold)
            }
        },
        confirmButton = {
            Button(onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("FujiRecipe", shareUrl))
                Toast.makeText(context, "Ссылка скопирована", Toast.LENGTH_SHORT).show()
            }) {
                Text("Копировать ссылку")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        }
    )
}

@Composable
fun QrImportDialog(
    onImport: (Recipe) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var textInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val decodedText = withContext(Dispatchers.IO) {
                    QrRecipeCodec.decodeFromBitmap(context, uri)
                }
                val recipe = decodedText?.let { QrRecipeCodec.decodeRecipe(it) }
                if (recipe != null) {
                    onImport(recipe)
                    onDismiss()
                } else {
                    errorMsg = "Не удалось распознать рецепт в QR-коде на изображении."
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Импорт из QR-кода", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        errorMsg = null
                        val opts = GmsBarcodeScannerOptions.Builder()
                            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                            .enableAutoZoom()
                            .build()
                        GmsBarcodeScanning.getClient(context, opts)
                            .startScan()
                            .addOnSuccessListener { barcode ->
                                val raw = barcode.rawValue
                                val recipe = raw?.let { QrRecipeCodec.decodeRecipe(it) }
                                if (recipe != null) {
                                    onImport(recipe)
                                    onDismiss()
                                } else {
                                    errorMsg = "QR-код не содержит корректный рецепт FujiRecipe."
                                }
                            }
                            .addOnFailureListener {
                                errorMsg = "Не удалось запустить сканер камеры. Выберите фото QR из галереи ниже."
                            }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Сканировать камерой")
                }
                OutlinedButton(
                    onClick = {
                        errorMsg = null
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Выбрать фото QR-кода из галереи")
                }
                Text(
                    "Или вставьте ссылку из QR / JSON:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it; errorMsg = null },
                    placeholder = { Text("https://nqam.github.io/fujifilm-recipe-creator/?r=...") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg != null) {
                    Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val recipe = QrRecipeCodec.decodeRecipe(textInput)
                    if (recipe != null) {
                        onImport(recipe)
                        onDismiss()
                    } else {
                        errorMsg = "Некорректная ссылка или JSON рецепта."
                    }
                },
                enabled = textInput.isNotBlank()
            ) {
                Text("Импортировать")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
