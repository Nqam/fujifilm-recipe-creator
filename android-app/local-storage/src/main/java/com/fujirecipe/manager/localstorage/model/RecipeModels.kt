package com.fujirecipe.manager.localstorage.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.security.MessageDigest

/**
 * All 20 Film Simulation modes supported by Fujifilm X-M5 (X-Processor 5),
 * in exact camera PTP wire code order (1..20) confirmed on X-M5 fw 1.30.
 */
@Serializable
enum class FilmSimulation(
    val ptpCode: Int,
    val displayName: String,
    val shortName: String,
    val isMonochrome: Boolean,
    val supportsMonoToning: Boolean,
    val description: String
) {
    PROVIA(1, "PROVIA / Standard", "Provia", false, false, "Стандартная естественная цветопередача"),
    VELVIA(2, "Velvia / Vivid", "Velvia", false, false, "Насыщенные цвета и высокий контраст для пейзажей"),
    ASTIA(3, "ASTIA / Soft", "Astia", false, false, "Мягкий контраст и деликатные оттенки кожи"),
    PRO_NEG_HI(4, "PRO Neg. Hi", "PRO Neg. Hi", false, false, "Портретный профиль с повышенным контрастом"),
    PRO_NEG_STD(5, "PRO Neg. Std", "PRO Neg. Std", false, false, "Мягкие нейтральные тона для студийного портрета"),
    MONOCHROME(6, "MONOCHROME", "Monochrome", true, true, "Классический чёрно-белый режим"),
    MONOCHROME_YE(7, "MONOCHROME + Ye Filter", "Mono+Ye", true, true, "Ч/Б с жёлтым фильтром"),
    MONOCHROME_R(8, "MONOCHROME + R Filter", "Mono+R", true, true, "Ч/Б с красным фильтром (драматичное небо)"),
    MONOCHROME_G(9, "MONOCHROME + G Filter", "Mono+G", true, true, "Ч/Б с зелёным фильтром (портреты и листва)"),
    SEPIA(10, "SEPIA", "Sepia", true, false, "Тёплая винтажная сепия"),
    CLASSIC_CHROME(11, "CLASSIC CHROME", "Classic Chrome", false, false, "Приглушённые цвета и глубокие тени в стиле документального кино"),
    ACROS(12, "ACROS", "Acros", true, true, "Премиальная Ч/Б эмуляция с богатой текстурой зерна"),
    ACROS_YE(13, "ACROS + Ye Filter", "Acros+Ye", true, true, "ACROS с жёлтым фильтром"),
    ACROS_R(14, "ACROS + R Filter", "Acros+R", true, true, "ACROS с красным фильтром для высокого контраста"),
    ACROS_G(15, "ACROS + G Filter", "Acros+G", true, true, "ACROS с зелёным фильтром для мягких тонов кожи"),
    ETERNA(16, "ETERNA / Cinema", "Eterna", false, false, "Кинематографичный профиль с мягким контрастом и широкими тенями"),
    CLASSIC_NEG(17, "CLASSIC Neg.", "Classic Neg.", false, false, "Аналоговая бытовая плёнка с выразительным контрастом и цветовыми сдвигами"),
    ETERNA_BLEACH_BYPASS(18, "ETERNA BLEACH BYPASS", "Bleach Bypass", false, false, "Высокий контраст и низкая насыщенность с металлическим оттенком"),
    NOSTALGIC_NEG(19, "NOSTALGIC Neg.", "Nostalgic Neg.", false, false, "Янтарные света и глубокие насыщенные тени в стиле New Color 70-х"),
    REALA_ACE(20, "REALA ACE", "Reala Ace", false, false, "Точная цветопередача с плотным тональным контрастом (X-Processor 5)");

    companion object {
        fun fromPtpCode(code: Int): FilmSimulation =
            entries.firstOrNull { it.ptpCode == code } ?: PROVIA

        fun fromIdOrName(raw: String): FilmSimulation {
            val norm = raw.trim().uppercase().replace(" ", "_").replace(".", "").replace("+", "_")
            return entries.firstOrNull {
                it.name == norm ||
                    it.displayName.equals(raw.trim(), ignoreCase = true) ||
                    it.shortName.equals(raw.trim(), ignoreCase = true)
            } ?: CLASSIC_CHROME
        }
    }
}

/**
 * 12 Recipe categories required by Section 5.2 of the ТЗ.
 */
@Serializable
enum class RecipeCategory(
    val id: String,
    val titleRu: String,
    val titleEn: String,
    val colorTempGroup: String,
    val purposeGroup: String,
    val styleGroup: String
) {
    CITY_ARCHITECTURE("city-architecture", "Город и архитектура", "City & Architecture", "neutral", "architecture", "urban"),
    NATURE_LANDSCAPE("nature-landscape", "Природа и пейзажи", "Nature & Landscapes", "neutral", "landscape", "natural"),
    PORTRAIT("portrait", "Портреты", "Portraits", "warm", "portrait", "natural"),
    STREET("street", "Уличная фотография", "Street Photography", "neutral", "street", "cinematic"),
    TRAVEL("travel", "Путешествия", "Travel", "warm", "travel", "vibrant"),
    FOOD_DRINKS("food-drinks", "Еда и напитки", "Food & Drinks", "warm", "food", "natural"),
    SUNSETS_SUNRISES("sunsets-sunrises", "Закаты и рассветы", "Sunsets & Sunrises", "warm", "sunset", "vibrant"),
    NIGHT("night", "Ночная фотография", "Night Photography", "cool", "night", "cinematic"),
    INTERIORS("interiors", "Интерьеры", "Interiors", "warm", "interior", "natural"),
    TRANSPORT_TECH("transport-tech", "Транспорт и техника", "Transport & Tech", "neutral", "transport", "cinematic"),
    BLACK_AND_WHITE("black-and-white", "Чёрно-белая фотография", "Black & White", "neutral", "monochrome", "monochrome"),
    UNIVERSAL("universal", "Универсальные сюжеты", "Universal", "neutral", "daily", "vintage");

    companion object {
        fun fromId(id: String): RecipeCategory {
            val norm = id.trim().lowercase()
            entries.firstOrNull {
                it.id.equals(norm, ignoreCase = true) ||
                    it.name.equals(norm, ignoreCase = true) ||
                    it.titleEn.equals(norm, ignoreCase = true)
            }?.let { return it }
            return when (norm) {
                "urban" -> CITY_ARCHITECTURE
                "landscape", "natural" -> NATURE_LANDSCAPE
                "cool" -> NIGHT
                "warm" -> SUNSETS_SUNRISES
                "cinematic", "vintage", "muted" -> UNIVERSAL
                else -> UNIVERSAL
            }
        }
    }
}

@Serializable
enum class DynamicRangeOption(val jsonId: String, val displayName: String, val ptpWireValue: Int) {
    AUTO("AUTO", "Авто", 0xFFFF),
    DR100("DR100", "DR100", 100),
    DR200("DR200", "DR200", 200),
    DR400("DR400", "DR400", 400);

    companion object {
        fun fromId(id: String): DynamicRangeOption =
            entries.firstOrNull { it.jsonId.equals(id.trim(), ignoreCase = true) || it.name.equals(id.trim(), ignoreCase = true) }
                ?: DR100

        fun fromPtpWire(raw: Int): DynamicRangeOption = when (raw and 0xFFFF) {
            200 -> DR200
            400 -> DR400
            0xFFFF, 0 -> AUTO
            else -> DR100
        }
    }
}

@Serializable
enum class DRangePriorityOption(val jsonId: String, val displayName: String, val ptpWireValue: Int) {
    OFF("OFF", "Выкл", 0),
    AUTO("AUTO", "Авто", 0x8000),
    WEAK("WEAK", "Слабый", 1),
    STRONG("STRONG", "Сильный", 2);

    companion object {
        fun fromId(id: String): DRangePriorityOption =
            entries.firstOrNull { it.jsonId.equals(id.trim(), ignoreCase = true) } ?: OFF

        fun fromPtpWire(raw: Int): DRangePriorityOption = when (raw and 0xFFFF) {
            1 -> WEAK
            2 -> STRONG
            0x8000 -> AUTO
            else -> OFF
        }
    }
}

@Serializable
enum class WhiteBalanceMode(val jsonId: String, val displayName: String, val ptpWireValue: Int) {
    AUTO("AUTO", "Авто", 0x0002),
    AUTO_WHITE_PRIORITY("AUTO_WHITE_PRIORITY", "Авто (приоритет белого)", 0x8020),
    AUTO_AMBIENCE_PRIORITY("AUTO_AMBIENCE_PRIORITY", "Авто (атмосфера)", 0x8021),
    DAYLIGHT("DAYLIGHT", "Солнечно", 0x0004),
    SHADE("SHADE", "Тень", 0x8006),
    FLUORESCENT_1("FLUORESCENT_1", "Дневной свет 1", 0x8001),
    FLUORESCENT_2("FLUORESCENT_2", "Тёплый белый 2", 0x8002),
    FLUORESCENT_3("FLUORESCENT_3", "Холодный белый 3", 0x8003),
    INCANDESCENT("INCANDESCENT", "Лампа накаливания", 0x0006),
    UNDERWATER("UNDERWATER", "Под водой", 0x0008),
    COLOR_TEMP("COLOR_TEMP", "Кельвин (K)", 0x8007),
    CUSTOM_1("CUSTOM_1", "Свой 1", 0x8008),
    CUSTOM_2("CUSTOM_2", "Свой 2", 0x8009),
    CUSTOM_3("CUSTOM_3", "Свой 3", 0x800A);

    companion object {
        fun fromId(id: String): WhiteBalanceMode =
            entries.firstOrNull {
                it.jsonId.equals(id.trim(), ignoreCase = true) ||
                    it.name.equals(id.trim(), ignoreCase = true)
            } ?: AUTO

        fun fromPtpWire(raw: Int): WhiteBalanceMode {
            val u = raw and 0xFFFF
            return entries.firstOrNull { it.ptpWireValue == u } ?: AUTO
        }
    }
}

@Serializable
enum class GrainEffectOption(
    val jsonId: String,
    val displayName: String,
    val roughness: String,
    val size: String,
    val ptpWriteValue: Int
) {
    OFF("OFF", "Выкл", "OFF", "OFF", 1),
    WEAK_SMALL("WEAK_SMALL", "Слабое · Мелкое", "WEAK", "SMALL", 2),
    STRONG_SMALL("STRONG_SMALL", "Сильное · Мелкое", "STRONG", "SMALL", 3),
    WEAK_LARGE("WEAK_LARGE", "Слабое · Крупное", "WEAK", "LARGE", 4),
    STRONG_LARGE("STRONG_LARGE", "Сильное · Крупное", "STRONG", "LARGE", 5);

    companion object {
        fun fromId(id: String): GrainEffectOption =
            entries.firstOrNull { it.jsonId.equals(id.trim(), ignoreCase = true) } ?: OFF

        /**
         * On X-M5 fw 1.30, reading back Grain Off returns 6 (Off with Small remembered)
         * or 7 (Off with Large remembered), or 1.
         */
        fun fromPtpReadWire(raw: Int): GrainEffectOption = when (raw and 0xFFFF) {
            2 -> WEAK_SMALL
            3 -> STRONG_SMALL
            4 -> WEAK_LARGE
            5 -> STRONG_LARGE
            else -> OFF // 1, 6, 7 all mean Off semantically
        }
    }
}

@Serializable
enum class ColorChromeLevel(val jsonId: String, val displayName: String, val ptpWireValue: Int) {
    OFF("OFF", "Выкл", 1),
    WEAK("WEAK", "Слабый", 2),
    STRONG("STRONG", "Сильный", 3);

    companion object {
        fun fromId(id: String): ColorChromeLevel =
            entries.firstOrNull { it.jsonId.equals(id.trim(), ignoreCase = true) } ?: OFF

        fun fromPtpWire(raw: Int): ColorChromeLevel = when (raw and 0xFFFF) {
            2 -> WEAK
            3 -> STRONG
            else -> OFF
        }
    }
}

/**
 * Complete Film Simulation Recipe settings block for Fujifilm X-M5.
 * Matches Section 6.1 and Section 10 of the ТЗ.
 */
@Serializable
data class RecipeSettings(
    @SerialName("dynamic_range") val dynamicRange: String = "DR100",
    @SerialName("d_range_priority") val dRangePriority: String = "OFF",
    @SerialName("white_balance") val whiteBalance: String = "DAYLIGHT",
    @SerialName("wb_color_temp") val wbColorTemp: Int = 5500,
    @SerialName("wb_shift_r") val wbShiftR: Int = 0,
    @SerialName("wb_shift_b") val wbShiftB: Int = 0,
    @SerialName("highlight") val highlight: Float = 0f,
    @SerialName("shadow") val shadow: Float = 0f,
    @SerialName("color") val color: Int = 0,
    @SerialName("sharpness") val sharpness: Int = 0,
    @SerialName("high_iso_nr") val highIsoNr: Int = 0,
    @SerialName("clarity") val clarity: Int = 0,
    @SerialName("grain_effect") val grainEffect: String = "OFF",
    @SerialName("color_chrome_effect") val colorChromeEffect: String = "OFF",
    @SerialName("color_chrome_fx_blue") val colorChromeFxBlue: String = "OFF",
    @SerialName("mono_wc") val monoWc: Int = 0,
    @SerialName("mono_mg") val monoMg: Int = 0
) {
    fun normalizedFor(simulation: FilmSimulation): RecipeSettings {
        val clampedKelvin = ((wbColorTemp.coerceIn(2500, 10000) + 5) / 10) * 10
        val normHighlight = (Math.round(highlight.coerceIn(-2f, 4f) * 2f) / 2f)
        val normShadow = (Math.round(shadow.coerceIn(-2f, 4f) * 2f) / 2f)
        return copy(
            dynamicRange = DynamicRangeOption.fromId(dynamicRange).jsonId,
            dRangePriority = DRangePriorityOption.fromId(dRangePriority).jsonId,
            whiteBalance = WhiteBalanceMode.fromId(whiteBalance).jsonId,
            wbColorTemp = clampedKelvin,
            wbShiftR = wbShiftR.coerceIn(-9, 9),
            wbShiftB = wbShiftB.coerceIn(-9, 9),
            highlight = normHighlight,
            shadow = normShadow,
            color = if (simulation.isMonochrome) 0 else color.coerceIn(-4, 4),
            sharpness = sharpness.coerceIn(-4, 4),
            highIsoNr = highIsoNr.coerceIn(-4, 4),
            clarity = clarity.coerceIn(-5, 5),
            grainEffect = GrainEffectOption.fromId(grainEffect).jsonId,
            colorChromeEffect = ColorChromeLevel.fromId(colorChromeEffect).jsonId,
            colorChromeFxBlue = ColorChromeLevel.fromId(colorChromeFxBlue).jsonId,
            monoWc = if (simulation.supportsMonoToning) monoWc.coerceIn(-18, 18) else 0,
            monoMg = if (simulation.supportsMonoToning) monoMg.coerceIn(-18, 18) else 0
        )
    }

    fun formatSigned(v: Int): String = when {
        v > 0 -> "+$v"
        v < 0 -> "$v"
        else -> "0"
    }

    fun formatSignedFloat(v: Float): String {
        val str = if (v % 1f == 0f) v.toInt().toString() else String.format(java.util.Locale.US, "%.1f", v)
        return if (v > 0f) "+$str" else str
    }

    fun shortSummary(simulation: FilmSimulation): String {
        val wbMode = WhiteBalanceMode.fromId(whiteBalance)
        val wbStr = if (wbMode == WhiteBalanceMode.COLOR_TEMP) "${wbColorTemp}K" else wbMode.jsonId
        val toneStr = "H${formatSignedFloat(highlight)} S${formatSignedFloat(shadow)}"
        val colOrMono = if (simulation.isMonochrome) {
            "WC${formatSigned(monoWc)} MG${formatSigned(monoMg)}"
        } else {
            "Col ${formatSigned(color)}"
        }
        return "${simulation.shortName} · $dynamicRange · $wbStr (R${formatSigned(wbShiftR)} B${formatSigned(wbShiftB)}) · $toneStr · $colOrMono"
    }
}

/**
 * Canonical JSON Recipe format matching Section 10 of the ТЗ.
 */
@Serializable
data class Recipe(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String,
    @SerialName("description") val description: String,
    @SerialName("camera_models") val cameraModels: List<String> = listOf("Fujifilm X-M5"),
    @SerialName("category") val category: String = "cinematic",
    @SerialName("tags") val tags: List<String> = emptyList(),
    @SerialName("author") val author: String = "FujiRecipe",
    @SerialName("version") val version: Int = 1,
    @SerialName("simulation") val simulation: String = "CLASSIC_CHROME",
    @SerialName("settings") val settings: RecipeSettings = RecipeSettings(),
    @SerialName("preview") val preview: String = "assets/recipe-previews/classic-cinematic.jpg",
    @SerialName("created_at") val createdAt: String = "2026-11-27",
    @SerialName("updated_at") val updatedAt: String = "2026-11-27",
    @SerialName("checksum") val checksum: String = "",
    @SerialName("popularity") val popularity: Int = 100,
    @SerialName("is_favorite") val isFavorite: Boolean = false,
    @SerialName("is_user_created") val isUserCreated: Boolean = false
) {
    val filmSimulationEnum: FilmSimulation
        get() = FilmSimulation.fromIdOrName(simulation)

    val categoryEnum: RecipeCategory
        get() = RecipeCategory.fromId(category)

    val isCompatibleWithXm5: Boolean
        get() = cameraModels.any { it.contains("X-M5", ignoreCase = true) || it.contains("X-Trans V", ignoreCase = true) || it.contains("X-Processor 5", ignoreCase = true) }

    fun computeChecksum(): String {
        val canonical = buildString {
            append(id).append('|').append(name).append('|').append(version).append('|')
            append(simulation).append('|').append(settings.toString())
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    fun withUpdatedChecksum(): Recipe = copy(checksum = computeChecksum())
}

/**
 * Validation report for a Recipe on Fujifilm X-M5 (Section 9.4 & Section 10).
 */
data class RecipeValidationResult(
    val isValid: Boolean,
    val errors: List<String>,
    val warnings: List<String>
)

object RecipeValidator {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun validateForXm5(recipe: Recipe): RecipeValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (recipe.id.isBlank()) errors.add("Отсутствует обязательный идентификатор рецепта (id).")
        if (recipe.name.isBlank()) errors.add("Отсутствует название рецепта (name).")
        if (!recipe.isCompatibleWithXm5) {
            errors.add("Рецепт не отмечен как совместимый с Fujifilm X-M5.")
        }

        val sim = FilmSimulation.entries.firstOrNull {
            it.name.equals(recipe.simulation.trim(), ignoreCase = true) ||
                it.shortName.equals(recipe.simulation.trim(), ignoreCase = true)
        }
        if (sim == null) {
            errors.add("Неподдерживаемая Film Simulation для X-M5: ${recipe.simulation}")
        }

        val s = recipe.settings
        if (s.wbShiftR !in -9..9) errors.add("WB Shift R (${s.wbShiftR}) выходит за допустимый диапазон X-M5 (-9..+9).")
        if (s.wbShiftB !in -9..9) errors.add("WB Shift B (${s.wbShiftB}) выходит за допустимый диапазон X-M5 (-9..+9).")
        if (s.highlight < -2f || s.highlight > 4f || (s.highlight * 2f) % 1f != 0f) {
            errors.add("Highlight (${s.highlight}) должен быть в диапазоне -2.0..+4.0 с шагом 0.5.")
        }
        if (s.shadow < -2f || s.shadow > 4f || (s.shadow * 2f) % 1f != 0f) {
            errors.add("Shadow (${s.shadow}) должен быть в диапазоне -2.0..+4.0 с шагом 0.5.")
        }
        if (s.color !in -4..4) errors.add("Color (${s.color}) выходит за диапазон -4..+4.")
        if (s.sharpness !in -4..4) errors.add("Sharpness (${s.sharpness}) выходит за диапазон -4..+4.")
        if (s.highIsoNr !in -4..4) errors.add("High ISO NR (${s.highIsoNr}) выходит за диапазон -4..+4.")
        if (s.clarity !in -5..5) errors.add("Clarity (${s.clarity}) выходит за диапазон -5..+5.")

        if (WhiteBalanceMode.fromId(s.whiteBalance) == WhiteBalanceMode.COLOR_TEMP) {
            if (s.wbColorTemp !in 2500..10000 || s.wbColorTemp % 10 != 0) {
                errors.add("Цветовая температура (${s.wbColorTemp}K) должна быть в диапазоне 2500K–10000K с шагом 10K.")
            }
        }

        if (s.clarity != 0) {
            warnings.add("Clarity = ${s.formatSigned(s.clarity)}: на Fujifilm X-M5 сохранение каждого кадра занимает ~1–2 сек («Storing»).")
        }
        if (s.dynamicRange == "DR200") {
            warnings.add("DR200 требует в слоте камеры чувствительность ISO ≥ 320 (иначе X-M5 оставит DR100).")
        } else if (s.dynamicRange == "DR400") {
            warnings.add("DR400 требует в слоте камеры чувствительность ISO ≥ 640 (иначе X-M5 оставит DR100/DR200).")
        }
        if (sim != null && sim.isMonochrome && !sim.supportsMonoToning && (s.monoWc != 0 || s.monoMg != 0)) {
            warnings.add("Тонировка Ч/Б недоступна для ${sim.shortName}: значения WC/MG будут проигнорированы.")
        }
        if (sim != null && sim.supportsMonoToning && (s.monoWc != 0 || s.monoMg != 0)) {
            warnings.add("Тонировка Ч/Б (WC ${s.formatSigned(s.monoWc)}, MG ${s.formatSigned(s.monoMg)}): X-M5 принимает её только при активной плёнке Monochrome/ACROS. Если камера откажет, значения нужно задать в меню вручную.")
        }
        if (s.dRangePriority != "OFF") {
            warnings.add("Включён D-Range Priority (${s.dRangePriority}): камера X-M5 блокирует ручные Dynamic Range, Highlight и Shadow.")
        }

        return RecipeValidationResult(
            isValid = errors.isEmpty(),
            errors = errors,
            warnings = warnings
        )
    }

    fun encodeToJson(recipe: Recipe): String = json.encodeToString(recipe.withUpdatedChecksum())

    /**
     * Parses and migrates older JSON formats (v0/v1) into the current Recipe model.
     */
    fun decodeAndMigrateJson(rawJson: String): Result<Recipe> = runCatching {
        val cleanJson = rawJson.trimStart('\uFEFF').trim()
        val element = json.parseToJsonElement(cleanJson)
        if (element is JsonObject) {
            val ver = element["version"]?.jsonPrimitive?.intOrNull ?: 1
            val decoded = json.decodeFromString<Recipe>(cleanJson)
            val sim = decoded.filmSimulationEnum
            val migrated = decoded.copy(
                version = maxOf(1, ver),
                cameraModels = if (decoded.cameraModels.isEmpty()) listOf("Fujifilm X-M5") else decoded.cameraModels,
                simulation = sim.name,
                settings = decoded.settings.normalizedFor(sim)
            )
            migrated.withUpdatedChecksum()
        } else {
            throw IllegalArgumentException("Некорректный JSON-объект рецепта")
        }
    }
}

@Serializable
data class RecipeIndexEntry(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String,
    @SerialName("category") val category: String,
    @SerialName("simulation") val simulation: String,
    @SerialName("version") val version: Int,
    @SerialName("path") val path: String,
    @SerialName("preview") val preview: String,
    @SerialName("checksum") val checksum: String,
    @SerialName("updated_at") val updatedAt: String
)

@Serializable
data class RecipeLibraryIndex(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    @SerialName("library_version") val libraryVersion: Int = 1,
    @SerialName("updated_at") val updatedAt: String = "2026-11-27",
    @SerialName("recipes") val recipes: List<RecipeIndexEntry> = emptyList()
)
