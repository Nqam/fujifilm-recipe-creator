package com.fujirecipe.manager.recipeeditor

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fujirecipe.manager.localstorage.db.RecipeVersionEntity
import com.fujirecipe.manager.localstorage.model.ColorChromeLevel
import com.fujirecipe.manager.localstorage.model.DRangePriorityOption
import com.fujirecipe.manager.localstorage.model.DynamicRangeOption
import com.fujirecipe.manager.localstorage.model.FilmSimulation
import com.fujirecipe.manager.localstorage.model.GrainEffectOption
import com.fujirecipe.manager.localstorage.model.Recipe
import com.fujirecipe.manager.localstorage.model.RecipeCategory
import com.fujirecipe.manager.localstorage.model.RecipeSettings
import com.fujirecipe.manager.localstorage.model.WhiteBalanceMode
import com.fujirecipe.manager.recipepreview.InteractiveRecipePreviewPanel
import com.fujirecipe.manager.recipepreview.PhotoToRecipeAnalyzer
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private data class EditorSnapshot(
    val simulation: FilmSimulation,
    val settings: RecipeSettings
)

/**
 * Redesigned Recipe Constructor (Requirement 6 & 9):
 * - Pinned Preview ALWAYS visible on the top ~40% of the screen.
 * - Clean, aligned single-line action strip.
 * - Compact Russian-only parameter groups scrolling smoothly in the bottom ~60%.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeEditorScreen(
    initialRecipe: Recipe?,
    allRecipesForBaseOrCompare: List<Recipe>,
    versionHistory: List<RecipeVersionEntity>,
    customPhotoUri: Uri? = null,
    onCustomPhotoSelected: ((Uri?) -> Unit)? = null,
    onSaveRecipe: (Recipe) -> Unit,
    onTransferRecipe: (Recipe) -> Unit,
    onRestoreVersion: (RecipeVersionEntity) -> Unit,
    onLoadBaseRecipe: (Recipe) -> Unit
) {
    val baseRecipe = remember(initialRecipe) {
        initialRecipe ?: Recipe(
            id = "user-${System.currentTimeMillis().toString(36)}",
            name = "Мой рецепт X-M5",
            description = "Авторский рецепт для Fujifilm X-M5",
            category = "cinematic",
            tags = listOf("свой", "x-m5"),
            author = "Владелец X-M5",
            simulation = FilmSimulation.CLASSIC_CHROME.name,
            settings = RecipeSettings(),
            isUserCreated = true
        )
    }

    var name by remember(baseRecipe.id, baseRecipe.version) { mutableStateOf(baseRecipe.name) }
    var description by remember(baseRecipe.id, baseRecipe.version) { mutableStateOf(baseRecipe.description) }
    var author by remember(baseRecipe.id, baseRecipe.version) { mutableStateOf(baseRecipe.author) }
    var category by remember(baseRecipe.id, baseRecipe.version) { mutableStateOf(baseRecipe.categoryEnum) }
    var tagsText by remember(baseRecipe.id, baseRecipe.version) { mutableStateOf(baseRecipe.tags.joinToString(", ")) }

    var currentSim by remember(baseRecipe.id, baseRecipe.version) { mutableStateOf(baseRecipe.filmSimulationEnum) }
    var currentSettings by remember(baseRecipe.id, baseRecipe.version) {
        mutableStateOf(baseRecipe.settings.normalizedFor(baseRecipe.filmSimulationEnum))
    }

    val initialSnapshot = remember(baseRecipe.id, baseRecipe.version) {
        EditorSnapshot(baseRecipe.filmSimulationEnum, baseRecipe.settings.normalizedFor(baseRecipe.filmSimulationEnum))
    }
    val undoStack = remember(baseRecipe.id, baseRecipe.version) { mutableStateListOf<EditorSnapshot>() }
    var pendingDragSnapshot by remember(baseRecipe.id, baseRecipe.version) { mutableStateOf<EditorSnapshot?>(null) }

    fun pushUndoAndApply(newSim: FilmSimulation = currentSim, newSettings: RecipeSettings = currentSettings) {
        pendingDragSnapshot = null
        if (newSim != currentSim || newSettings != currentSettings) {
            undoStack.add(EditorSnapshot(currentSim, currentSettings))
            if (undoStack.size > 40) undoStack.removeAt(0)
            currentSim = newSim
            currentSettings = newSettings
        }
    }

    fun updateLiveSettings(newSettings: RecipeSettings) {
        if (pendingDragSnapshot == null) {
            pendingDragSnapshot = EditorSnapshot(currentSim, currentSettings)
        }
        currentSettings = newSettings
    }

    fun commitDragUndo() {
        val snap = pendingDragSnapshot ?: return
        pendingDragSnapshot = null
        if (snap.settings != currentSettings || snap.simulation != currentSim) {
            undoStack.add(snap)
            if (undoStack.size > 40) undoStack.removeAt(0)
        }
    }

    var expandFilmAndDr by remember { mutableStateOf(false) }
    var expandWhiteBalance by remember { mutableStateOf(false) }
    var expandToneAndColor by remember { mutableStateOf(false) }
    var expandGrainAndEffects by remember { mutableStateOf(false) }
    var expandMetadata by remember { mutableStateOf(false) }

    var showDiffDialog by remember { mutableStateOf(false) }
    var showBasePickerDialog by remember { mutableStateOf(false) }
    var showVersionHistoryDialog by remember { mutableStateOf(false) }
    var previewResetSignal by remember { mutableStateOf(0) }
    var photoMatchBanner by remember(baseRecipe.id, baseRecipe.version) {
        mutableStateOf(
            if (baseRecipe.id.startsWith("photo-")) baseRecipe.description else null
        )
    }
    var isAnalyzingPhoto by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photoMatchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            isAnalyzingPhoto = true
            scope.launch {
                val res = PhotoToRecipeAnalyzer.analyzeUri(context, uri)
                isAnalyzingPhoto = false
                if (res != null) {
                    name = res.recipe.name
                    description = res.recipe.description
                    category = res.recipe.categoryEnum
                    tagsText = res.recipe.tags.joinToString(", ")
                    pushUndoAndApply(res.recipe.filmSimulationEnum, res.recipe.settings)
                    photoMatchBanner = "Подобрано по фото: ${res.reasonRu}"
                } else {
                    Toast.makeText(
                        context,
                        "Не удалось декодировать фото (JPEG, PNG, WebP, HEIC/HEIF)",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    fun buildCurrentRecipe(): Recipe {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val targetId = if (!baseRecipe.isUserCreated) {
            "user-${System.currentTimeMillis().toString(36)}"
        } else {
            baseRecipe.id
        }
        return baseRecipe.copy(
            id = targetId,
            name = name.ifBlank { "Мой рецепт X-M5" },
            description = description.ifBlank { "Авторский рецепт Fujifilm X-M5" },
            category = category.id,
            tags = tagsText.split(",").map { it.trim() }.filter { it.isNotBlank() },
            author = author.ifBlank { "Владелец X-M5" },
            simulation = currentSim.name,
            settings = currentSettings.normalizedFor(currentSim),
            updatedAt = today,
            isUserCreated = true
        ).withUpdatedChecksum()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // TOP HALF (Pinned, always visible on screen ~50% height)
        InteractiveRecipePreviewPanel(
            simulation = currentSim,
            settings = currentSettings,
            comparisonCandidates = allRecipesForBaseOrCompare,
            customPhotoUri = customPhotoUri,
            onCustomPhotoSelected = onCustomPhotoSelected,
            onUpdateSettings = { newSim, newSettings ->
                pushUndoAndApply(newSim, newSettings)
            },
            resetSignal = previewResetSignal,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp)
                .weight(0.46f)
        )

        // Clean Aligned Single-Row Action Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    photoMatchLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                enabled = !isAnalyzingPhoto,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Icon(Icons.Default.AutoFixHigh, contentDescription = "Рецепт по фото", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(3.dp))
                Text(if (isAnalyzingPhoto) "Анализ..." else "По фото", fontSize = 11.sp, maxLines = 1)
            }
            OutlinedButton(
                onClick = {
                    if (undoStack.isNotEmpty()) {
                        val last = undoStack.removeAt(undoStack.lastIndex)
                        currentSim = last.simulation
                        currentSettings = last.settings
                    }
                },
                enabled = undoStack.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Отмена", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(3.dp))
                Text("Отмена", fontSize = 11.sp, maxLines = 1)
            }
            OutlinedButton(
                onClick = { showDiffDialog = true },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Icon(Icons.Default.Compare, contentDescription = "Сравнение", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(3.dp))
                Text("Правки", fontSize = 11.sp, maxLines = 1)
            }
            OutlinedButton(
                onClick = {
                    pushUndoAndApply(FilmSimulation.PROVIA, RecipeSettings())
                    previewResetSignal++
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Icon(Icons.Default.RestartAlt, contentDescription = "Сброс", modifier = Modifier.size(16.dp))
            }
            Button(
                onClick = { onSaveRecipe(buildCurrentRecipe()) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Сохранить", fontSize = 11.sp, maxLines = 1)
            }
            Button(
                onClick = {
                    onTransferRecipe(buildCurrentRecipe())
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("C1–C4", fontSize = 11.sp, maxLines = 1)
            }
        }

        if (!photoMatchBanner.isNullOrBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = photoMatchBanner!!,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        // BOTTOM HALF (Scrollable compact parameter sections)
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.54f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (versionHistory.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = { showVersionHistoryDialog = true },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Версии (${versionHistory.size})", fontSize = 12.sp)
                        }
                    }
                }
            }

            // GROUP 1: Плёнка и динамический диапазон
            item {
                CollapsibleSectionCard(
                    title = "1. Плёнка и динамический диапазон",
                    subtitle = "${currentSim.shortName} · ${currentSettings.dynamicRange}",
                    expanded = expandFilmAndDr,
                    onToggle = { expandFilmAndDr = !expandFilmAndDr }
                ) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(FilmSimulation.entries) { sim ->
                            FilterChip(
                                selected = currentSim == sim,
                                onClick = { pushUndoAndApply(newSim = sim) },
                                label = { Text(sim.shortName, fontSize = 11.sp) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Динамический диапазон", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        TextButton(
                            onClick = { pushUndoAndApply(newSettings = currentSettings.copy(dynamicRange = "DR100", dRangePriority = "OFF")) },
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.height(24.dp)
                        ) {
                            Text("Сброс", fontSize = 11.sp)
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(DynamicRangeOption.entries) { dr ->
                            FilterChip(
                                selected = currentSettings.dynamicRange == dr.jsonId,
                                onClick = { pushUndoAndApply(newSettings = currentSettings.copy(dynamicRange = dr.jsonId)) },
                                enabled = currentSettings.dRangePriority == "OFF",
                                label = { Text(dr.displayName, fontSize = 11.sp) }
                            )
                        }
                    }

                    Text("Приоритет ДД", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(DRangePriorityOption.entries) { drp ->
                            FilterChip(
                                selected = currentSettings.dRangePriority == drp.jsonId,
                                onClick = { pushUndoAndApply(newSettings = currentSettings.copy(dRangePriority = drp.jsonId)) },
                                label = { Text(drp.displayName, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }

            // GROUP 2: Баланс белого и сдвиг
            item {
                CollapsibleSectionCard(
                    title = "2. Баланс белого и сдвиг",
                    subtitle = "${WhiteBalanceMode.fromId(currentSettings.whiteBalance).displayName} · R${currentSettings.formatSigned(currentSettings.wbShiftR)} B${currentSettings.formatSigned(currentSettings.wbShiftB)}",
                    expanded = expandWhiteBalance,
                    onToggle = { expandWhiteBalance = !expandWhiteBalance }
                ) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(WhiteBalanceMode.entries) { wb ->
                            FilterChip(
                                selected = currentSettings.whiteBalance == wb.jsonId,
                                onClick = { pushUndoAndApply(newSettings = currentSettings.copy(whiteBalance = wb.jsonId)) },
                                label = { Text(wb.displayName, fontSize = 11.sp) }
                            )
                        }
                    }

                    if (WhiteBalanceMode.fromId(currentSettings.whiteBalance) == WhiteBalanceMode.COLOR_TEMP) {
                        CompactSliderControl(
                            label = "Температура (K)",
                            valueText = "${currentSettings.wbColorTemp} K",
                            value = currentSettings.wbColorTemp.toFloat(),
                            valueRange = 2500f..10000f,
                            stepSize = 100f,
                            isModified = currentSettings.wbColorTemp != initialSnapshot.settings.wbColorTemp,
                            onValueChange = { newK ->
                                val roundedK = ((newK.roundToInt() + 5) / 10) * 10
                                updateLiveSettings(currentSettings.copy(wbColorTemp = roundedK.coerceIn(2500, 10000)))
                            },
                            onValueChangeFinished = { commitDragUndo() },
                            onReset = { pushUndoAndApply(newSettings = currentSettings.copy(wbColorTemp = 5500)) }
                        )
                    }

                    CompactSliderControl(
                        label = "Сдвиг Красный / Голубой (R)",
                        valueText = currentSettings.formatSigned(currentSettings.wbShiftR),
                        value = currentSettings.wbShiftR.toFloat(),
                        valueRange = -9f..9f,
                        stepSize = 1f,
                        isModified = currentSettings.wbShiftR != initialSnapshot.settings.wbShiftR,
                        onValueChange = { updateLiveSettings(currentSettings.copy(wbShiftR = it.roundToInt().coerceIn(-9, 9))) },
                        onValueChangeFinished = { commitDragUndo() },
                        onReset = { pushUndoAndApply(newSettings = currentSettings.copy(wbShiftR = 0)) }
                    )

                    CompactSliderControl(
                        label = "Сдвиг Синий / Жёлтый (B)",
                        valueText = currentSettings.formatSigned(currentSettings.wbShiftB),
                        value = currentSettings.wbShiftB.toFloat(),
                        valueRange = -9f..9f,
                        stepSize = 1f,
                        isModified = currentSettings.wbShiftB != initialSnapshot.settings.wbShiftB,
                        onValueChange = { updateLiveSettings(currentSettings.copy(wbShiftB = it.roundToInt().coerceIn(-9, 9))) },
                        onValueChangeFinished = { commitDragUndo() },
                        onReset = { pushUndoAndApply(newSettings = currentSettings.copy(wbShiftB = 0)) }
                    )
                }
            }

            // GROUP 3: Тоновая кривая, цвет и резкость
            item {
                CollapsibleSectionCard(
                    title = "3. Тон, цвет и детализация",
                    subtitle = "Света ${currentSettings.formatSignedFloat(currentSettings.highlight)} · Тени ${currentSettings.formatSignedFloat(currentSettings.shadow)} · Резк. ${currentSettings.formatSigned(currentSettings.sharpness)}",
                    expanded = expandToneAndColor,
                    onToggle = { expandToneAndColor = !expandToneAndColor }
                ) {
                    CompactSliderControl(
                        label = "Света (Highlight)",
                        valueText = currentSettings.formatSignedFloat(currentSettings.highlight),
                        value = currentSettings.highlight,
                        valueRange = -2f..4f,
                        stepSize = 0.5f,
                        isModified = currentSettings.highlight != initialSnapshot.settings.highlight,
                        onValueChange = { updateLiveSettings(currentSettings.copy(highlight = (it * 2f).roundToInt() / 2f)) },
                        onValueChangeFinished = { commitDragUndo() },
                        onReset = { pushUndoAndApply(newSettings = currentSettings.copy(highlight = 0f)) }
                    )

                    CompactSliderControl(
                        label = "Тени (Shadow)",
                        valueText = currentSettings.formatSignedFloat(currentSettings.shadow),
                        value = currentSettings.shadow,
                        valueRange = -2f..4f,
                        stepSize = 0.5f,
                        isModified = currentSettings.shadow != initialSnapshot.settings.shadow,
                        onValueChange = { updateLiveSettings(currentSettings.copy(shadow = (it * 2f).roundToInt() / 2f)) },
                        onValueChangeFinished = { commitDragUndo() },
                        onReset = { pushUndoAndApply(newSettings = currentSettings.copy(shadow = 0f)) }
                    )

                    if (!currentSim.isMonochrome) {
                        CompactSliderControl(
                            label = "Насыщенность (Color)",
                            valueText = currentSettings.formatSigned(currentSettings.color),
                            value = currentSettings.color.toFloat(),
                            valueRange = -4f..4f,
                            stepSize = 1f,
                            isModified = currentSettings.color != initialSnapshot.settings.color,
                            onValueChange = { updateLiveSettings(currentSettings.copy(color = it.roundToInt())) },
                            onValueChangeFinished = { commitDragUndo() },
                            onReset = { pushUndoAndApply(newSettings = currentSettings.copy(color = 0)) }
                        )
                    } else if (currentSim.supportsMonoToning) {
                        CompactSliderControl(
                            label = "Тонирование Тёплый/Холодный",
                            valueText = currentSettings.formatSigned(currentSettings.monoWc),
                            value = currentSettings.monoWc.toFloat(),
                            valueRange = -18f..18f,
                            stepSize = 1f,
                            isModified = currentSettings.monoWc != initialSnapshot.settings.monoWc,
                            onValueChange = { updateLiveSettings(currentSettings.copy(monoWc = it.roundToInt())) },
                            onValueChangeFinished = { commitDragUndo() },
                            onReset = { pushUndoAndApply(newSettings = currentSettings.copy(monoWc = 0)) }
                        )
                        CompactSliderControl(
                            label = "Тонирование Пурпурный/Зелёный",
                            valueText = currentSettings.formatSigned(currentSettings.monoMg),
                            value = currentSettings.monoMg.toFloat(),
                            valueRange = -18f..18f,
                            stepSize = 1f,
                            isModified = currentSettings.monoMg != initialSnapshot.settings.monoMg,
                            onValueChange = { updateLiveSettings(currentSettings.copy(monoMg = it.roundToInt())) },
                            onValueChangeFinished = { commitDragUndo() },
                            onReset = { pushUndoAndApply(newSettings = currentSettings.copy(monoMg = 0)) }
                        )
                    }

                    CompactSliderControl(
                        label = "Резкость (Sharpness)",
                        valueText = currentSettings.formatSigned(currentSettings.sharpness),
                        value = currentSettings.sharpness.toFloat(),
                        valueRange = -4f..4f,
                        stepSize = 1f,
                        isModified = currentSettings.sharpness != initialSnapshot.settings.sharpness,
                        onValueChange = { updateLiveSettings(currentSettings.copy(sharpness = it.roundToInt())) },
                        onValueChangeFinished = { commitDragUndo() },
                        onReset = { pushUndoAndApply(newSettings = currentSettings.copy(sharpness = 0)) }
                    )

                    CompactSliderControl(
                        label = "Шумоподавление (High ISO NR)",
                        valueText = currentSettings.formatSigned(currentSettings.highIsoNr),
                        value = currentSettings.highIsoNr.toFloat(),
                        valueRange = -4f..4f,
                        stepSize = 1f,
                        isModified = currentSettings.highIsoNr != initialSnapshot.settings.highIsoNr,
                        onValueChange = { updateLiveSettings(currentSettings.copy(highIsoNr = it.roundToInt())) },
                        onValueChangeFinished = { commitDragUndo() },
                        onReset = { pushUndoAndApply(newSettings = currentSettings.copy(highIsoNr = 0)) }
                    )

                    CompactSliderControl(
                        label = "Чёткость (Clarity)",
                        valueText = currentSettings.formatSigned(currentSettings.clarity),
                        value = currentSettings.clarity.toFloat(),
                        valueRange = -5f..5f,
                        stepSize = 1f,
                        isModified = currentSettings.clarity != initialSnapshot.settings.clarity,
                        onValueChange = { updateLiveSettings(currentSettings.copy(clarity = it.roundToInt())) },
                        onValueChangeFinished = { commitDragUndo() },
                        onReset = { pushUndoAndApply(newSettings = currentSettings.copy(clarity = 0)) }
                    )
                }
            }

            // GROUP 4: Зерно и эффекты цвета
            item {
                CollapsibleSectionCard(
                    title = "4. Зерно и эффекты цвета",
                    subtitle = "Зерно: ${GrainEffectOption.fromId(currentSettings.grainEffect).displayName}",
                    expanded = expandGrainAndEffects,
                    onToggle = { expandGrainAndEffects = !expandGrainAndEffects }
                ) {
                    Text("Эффект плёночного зерна", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(GrainEffectOption.entries) { grain ->
                            FilterChip(
                                selected = currentSettings.grainEffect == grain.jsonId,
                                onClick = { pushUndoAndApply(newSettings = currentSettings.copy(grainEffect = grain.jsonId)) },
                                label = { Text(grain.displayName, fontSize = 11.sp) }
                            )
                        }
                    }

                    Text("Глубина цвета (Color Chrome)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ColorChromeLevel.entries.forEach { cc ->
                            FilterChip(
                                selected = currentSettings.colorChromeEffect == cc.jsonId,
                                onClick = { pushUndoAndApply(newSettings = currentSettings.copy(colorChromeEffect = cc.jsonId)) },
                                label = { Text(cc.displayName, fontSize = 11.sp) }
                            )
                        }
                    }

                    Text("Глубина синего (FX Blue)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ColorChromeLevel.entries.forEach { ccb ->
                            FilterChip(
                                selected = currentSettings.colorChromeFxBlue == ccb.jsonId,
                                onClick = { pushUndoAndApply(newSettings = currentSettings.copy(colorChromeFxBlue = ccb.jsonId)) },
                                label = { Text(ccb.displayName, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }

            // GROUP 5: Название, описание и категория
            item {
                CollapsibleSectionCard(
                    title = "5. Название, категория и теги",
                    subtitle = "$name · ${category.titleRu}",
                    expanded = expandMetadata,
                    onToggle = { expandMetadata = !expandMetadata }
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Название рецепта") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Описание") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = author,
                        onValueChange = { author = it },
                        label = { Text("Автор") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tagsText,
                        onValueChange = { tagsText = it },
                        label = { Text("Теги (через запятую)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(RecipeCategory.entries) { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.titleRu, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDiffDialog) {
        val diffs = remember(currentSim, currentSettings, initialSnapshot) {
            buildList {
                if (currentSim != initialSnapshot.simulation) {
                    add("Плёнка: ${initialSnapshot.simulation.shortName} → ${currentSim.shortName}")
                }
                val a = initialSnapshot.settings
                val b = currentSettings
                if (a.dynamicRange != b.dynamicRange) add("ДД: ${a.dynamicRange} → ${b.dynamicRange}")
                if (a.dRangePriority != b.dRangePriority) add("Приоритет ДД: ${a.dRangePriority} → ${b.dRangePriority}")
                if (a.whiteBalance != b.whiteBalance) add("ББ: ${a.whiteBalance} → ${b.whiteBalance}")
                if (a.wbColorTemp != b.wbColorTemp) add("Кельвин: ${a.wbColorTemp}K → ${b.wbColorTemp}K")
                if (a.wbShiftR != b.wbShiftR) add("Сдвиг R: ${a.formatSigned(a.wbShiftR)} → ${b.formatSigned(b.wbShiftR)}")
                if (a.wbShiftB != b.wbShiftB) add("Сдвиг B: ${a.formatSigned(a.wbShiftB)} → ${b.formatSigned(b.wbShiftB)}")
                if (a.highlight != b.highlight) add("Света: ${a.formatSignedFloat(a.highlight)} → ${b.formatSignedFloat(b.highlight)}")
                if (a.shadow != b.shadow) add("Тени: ${a.formatSignedFloat(a.shadow)} → ${b.formatSignedFloat(b.shadow)}")
                if (a.color != b.color) add("Цвет: ${a.formatSigned(a.color)} → ${b.formatSigned(b.color)}")
                if (a.sharpness != b.sharpness) add("Резкость: ${a.formatSigned(a.sharpness)} → ${b.formatSigned(b.sharpness)}")
                if (a.highIsoNr != b.highIsoNr) add("Шумоподавление: ${a.formatSigned(a.highIsoNr)} → ${b.formatSigned(b.highIsoNr)}")
                if (a.clarity != b.clarity) add("Чёткость: ${a.formatSigned(a.clarity)} → ${b.formatSigned(b.clarity)}")
                if (a.grainEffect != b.grainEffect) add("Зерно: ${a.grainEffect} → ${b.grainEffect}")
                if (a.colorChromeEffect != b.colorChromeEffect) add("Color Chrome: ${a.colorChromeEffect} → ${b.colorChromeEffect}")
                if (a.colorChromeFxBlue != b.colorChromeFxBlue) add("FX Blue: ${a.colorChromeFxBlue} → ${b.colorChromeFxBlue}")
                if (a.monoWc != b.monoWc) add("Моно WC: ${a.formatSigned(a.monoWc)} → ${b.formatSigned(b.monoWc)}")
                if (a.monoMg != b.monoMg) add("Моно MG: ${a.formatSigned(a.monoMg)} → ${b.formatSigned(b.monoMg)}")
            }
        }
        AlertDialog(
            onDismissRequest = { showDiffDialog = false },
            title = { Text("Изменённые параметры") },
            text = {
                if (diffs.isEmpty()) {
                    Text("Все параметры совпадают с исходным рецептом «${baseRecipe.name}».")
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    ) {
                        diffs.forEach { line -> Text(line, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDiffDialog = false }) { Text("Закрыть") } }
        )
    }

    if (showBasePickerDialog) {
        AlertDialog(
            onDismissRequest = { showBasePickerDialog = false },
            title = { Text("Взять рецепт за основу") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(allRecipesForBaseOrCompare.size) { idx ->
                        val item = allRecipesForBaseOrCompare[idx]
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showBasePickerDialog = false
                                    onLoadBaseRecipe(item)
                                },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text(item.name, fontWeight = FontWeight.Bold)
                                Text(item.filmSimulationEnum.displayName, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showBasePickerDialog = false }) { Text("Отмена") } }
        )
    }

    if (showVersionHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showVersionHistoryDialog = false },
            title = { Text("История версий") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(versionHistory.size) { idx ->
                        val ver = versionHistory[idx]
                        val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showVersionHistoryDialog = false
                                    onRestoreVersion(ver)
                                }
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text("Версия ${ver.versionNumber} · ${fmt.format(Date(ver.savedAtTimestamp))}", fontWeight = FontWeight.Bold)
                                Text(ver.note, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showVersionHistoryDialog = false }) { Text("Закрыть") } }
        )
    }
}

@Composable
private fun CollapsibleSectionCard(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = tween(durationMillis = 160))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null
                )
            }
            if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HorizontalDivider()
                    content()
                }
            }
        }
    }
}

@Composable
private fun CompactSliderControl(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    stepSize: Float,
    isModified: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
    onReset: () -> Unit
) {
    val totalSteps = (((valueRange.endInclusive - valueRange.start) / stepSize).roundToInt() - 1).coerceAtLeast(0)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (isModified) FontWeight.Bold else FontWeight.Medium
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = if (isModified) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = valueText,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                IconButton(onClick = onReset, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = "Сбросить", modifier = Modifier.size(14.dp))
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    onValueChange((value - stepSize).coerceIn(valueRange.start, valueRange.endInclusive))
                    onValueChangeFinished()
                },
                modifier = Modifier.size(30.dp)
            ) {
                Icon(Icons.Default.Remove, contentDescription = "Меньше", modifier = Modifier.size(16.dp))
            }
            Slider(
                value = value.coerceIn(valueRange.start, valueRange.endInclusive),
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                valueRange = valueRange,
                steps = totalSteps,
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
            )
            IconButton(
                onClick = {
                    onValueChange((value + stepSize).coerceIn(valueRange.start, valueRange.endInclusive))
                    onValueChangeFinished()
                },
                modifier = Modifier.size(30.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Больше", modifier = Modifier.size(16.dp))
            }
        }
    }
}
