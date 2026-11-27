package com.fujirecipe.manager.recipeeditor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private data class EditorSnapshot(
    val simulation: FilmSimulation,
    val settings: RecipeSettings
)

/**
 * Full Recipe Constructor for Fujifilm X-M5 (Section 6 of the ТЗ).
 * Supports all 14 X-M5 parameter groups, sliders with + and - fine buttons,
 * per-field reset, full reset, Undo stack, collapsible logical groups,
 * comparison of initial vs modified values, version history restoration, and direct transfer to C1–C4.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeEditorScreen(
    initialRecipe: Recipe?,
    allRecipesForBaseOrCompare: List<Recipe>,
    versionHistory: List<RecipeVersionEntity>,
    onSaveRecipe: (Recipe) -> Unit,
    onTransferRecipe: (Recipe) -> Unit,
    onRestoreVersion: (RecipeVersionEntity) -> Unit,
    onLoadBaseRecipe: (Recipe) -> Unit
) {
    val baseRecipe = remember(initialRecipe) {
        initialRecipe ?: Recipe(
            id = "user-${System.currentTimeMillis().toString(36)}",
            name = "My X-M5 Recipe",
            description = "Авторский рецепт цветопередачи для Fujifilm X-M5",
            category = "cinematic",
            tags = listOf("custom", "x-m5"),
            author = "Владелец X-M5",
            simulation = FilmSimulation.CLASSIC_CHROME.name,
            settings = RecipeSettings(),
            isUserCreated = true
        )
    }

    var name by remember(baseRecipe.id) { mutableStateOf(baseRecipe.name) }
    var description by remember(baseRecipe.id) { mutableStateOf(baseRecipe.description) }
    var author by remember(baseRecipe.id) { mutableStateOf(baseRecipe.author) }
    var category by remember(baseRecipe.id) { mutableStateOf(baseRecipe.categoryEnum) }
    var tagsText by remember(baseRecipe.id) { mutableStateOf(baseRecipe.tags.joinToString(", ")) }

    var currentSim by remember(baseRecipe.id, baseRecipe.version) { mutableStateOf(baseRecipe.filmSimulationEnum) }
    var currentSettings by remember(baseRecipe.id, baseRecipe.version) {
        mutableStateOf(baseRecipe.settings.normalizedFor(baseRecipe.filmSimulationEnum))
    }

    val initialSnapshot = remember(baseRecipe.id, baseRecipe.version) {
        EditorSnapshot(baseRecipe.filmSimulationEnum, baseRecipe.settings.normalizedFor(baseRecipe.filmSimulationEnum))
    }
    val undoStack = remember(baseRecipe.id) { mutableStateListOf<EditorSnapshot>() }

    fun pushUndoAndApply(newSim: FilmSimulation = currentSim, newSettings: RecipeSettings = currentSettings) {
        if (newSim != currentSim || newSettings != currentSettings) {
            undoStack.add(EditorSnapshot(currentSim, currentSettings))
            if (undoStack.size > 40) undoStack.removeAt(0)
            currentSim = newSim
            currentSettings = newSettings.normalizedFor(newSim)
        }
    }

    // Collapsible group states (Section 6.3)
    var expandFilmAndDr by remember { mutableStateOf(true) }
    var expandWhiteBalance by remember { mutableStateOf(true) }
    var expandToneAndColor by remember { mutableStateOf(true) }
    var expandGrainAndEffects by remember { mutableStateOf(true) }
    var expandMetadata by remember { mutableStateOf(false) }

    var showDiffDialog by remember { mutableStateOf(false) }
    var showBasePickerDialog by remember { mutableStateOf(false) }
    var showVersionHistoryDialog by remember { mutableStateOf(false) }

    fun buildCurrentRecipe(asNewCopy: Boolean = false): Recipe {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val targetId = if (asNewCopy || !baseRecipe.isUserCreated) {
            "user-${System.currentTimeMillis().toString(36)}"
        } else {
            baseRecipe.id
        }
        return baseRecipe.copy(
            id = targetId,
            name = name.ifBlank { "Custom X-M5 Recipe" },
            description = description.ifBlank { "Пользовательский рецепт Fujifilm X-M5" },
            category = category.id,
            tags = tagsText.split(",").map { it.trim() }.filter { it.isNotBlank() },
            author = author.ifBlank { "Владелец X-M5" },
            simulation = currentSim.name,
            settings = currentSettings.normalizedFor(currentSim),
            updatedAt = today,
            isUserCreated = true
        ).withUpdatedChecksum()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Live GPU Visual Preview (Section 7)
        item {
            InteractiveRecipePreviewPanel(
                simulation = currentSim,
                settings = currentSettings,
                comparisonCandidates = allRecipesForBaseOrCompare
            )
        }

        // 2. Quick Toolbar: Undo, Reset All, Compare Diff, Base Recipe, Version History
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (undoStack.isNotEmpty()) {
                            val last = undoStack.removeAt(undoStack.lastIndex)
                            currentSim = last.simulation
                            currentSettings = last.settings
                        }
                    },
                    enabled = undoStack.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Отмена (${undoStack.size})", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = { showDiffDialog = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Compare, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Изменения", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = {
                        pushUndoAndApply(FilmSimulation.PROVIA, RecipeSettings())
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Сброс", fontSize = 11.sp)
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(onClick = { showBasePickerDialog = true }) {
                    Text("На основе существующего...")
                }
                if (versionHistory.isNotEmpty()) {
                    TextButton(onClick = { showVersionHistoryDialog = true }) {
                        Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("История версий (${versionHistory.size})")
                    }
                }
            }
        }

        // GROUP 1: Film Simulation & Dynamic Range (Params 1, 2)
        item {
            CollapsibleSectionCard(
                title = "1. FILM SIMULATION & DYNAMIC RANGE",
                subtitle = "${currentSim.shortName} · ${currentSettings.dynamicRange}",
                expanded = expandFilmAndDr,
                onToggle = { expandFilmAndDr = !expandFilmAndDr }
            ) {
                Text(
                    text = "1. Film Simulation (0xD192)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = currentSim.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilmSimulation.entries.forEach { sim ->
                        FilterChip(
                            selected = currentSim == sim,
                            onClick = { pushUndoAndApply(newSim = sim) },
                            label = { Text(sim.shortName, fontSize = 12.sp) }
                        )
                    }
                }

                Divider(Modifier.padding(vertical = 6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("2. Dynamic Range (0xD190)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { pushUndoAndApply(newSettings = currentSettings.copy(dynamicRange = "DR100", dRangePriority = "OFF")) }) {
                        Text("Сброс DR", fontSize = 11.sp)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DynamicRangeOption.entries.forEach { dr ->
                        FilterChip(
                            selected = currentSettings.dynamicRange == dr.jsonId,
                            onClick = {
                                pushUndoAndApply(newSettings = currentSettings.copy(dynamicRange = dr.jsonId))
                            },
                            enabled = currentSettings.dRangePriority == "OFF",
                            label = { Text(dr.displayName) }
                        )
                    }
                }

                Text("D-Range Priority (0xD191)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DRangePriorityOption.entries.forEach { drp ->
                        FilterChip(
                            selected = currentSettings.dRangePriority == drp.jsonId,
                            onClick = {
                                pushUndoAndApply(newSettings = currentSettings.copy(dRangePriority = drp.jsonId))
                            },
                            label = { Text(drp.displayName) }
                        )
                    }
                }
            }
        }

        // GROUP 2: White Balance & WB Shift (Params 3, 4)
        item {
            CollapsibleSectionCard(
                title = "2. WHITE BALANCE & WB SHIFT",
                subtitle = "${currentSettings.whiteBalance} · R${currentSettings.formatSigned(currentSettings.wbShiftR)} B${currentSettings.formatSigned(currentSettings.wbShiftB)}",
                expanded = expandWhiteBalance,
                onToggle = { expandWhiteBalance = !expandWhiteBalance }
            ) {
                Text("3. White Balance Mode (0xD199)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WhiteBalanceMode.entries.forEach { wb ->
                        FilterChip(
                            selected = currentSettings.whiteBalance == wb.jsonId,
                            onClick = {
                                pushUndoAndApply(newSettings = currentSettings.copy(whiteBalance = wb.jsonId))
                            },
                            label = { Text(wb.displayName, fontSize = 11.sp) }
                        )
                    }
                }

                if (WhiteBalanceMode.fromId(currentSettings.whiteBalance) == WhiteBalanceMode.COLOR_TEMP) {
                    ParameterSliderControl(
                        label = "Color Temperature (0xD19C)",
                        valueText = "${currentSettings.wbColorTemp} K",
                        value = currentSettings.wbColorTemp.toFloat(),
                        valueRange = 2500f..10000f,
                        stepSize = 100f,
                        isModified = currentSettings.wbColorTemp != initialSnapshot.settings.wbColorTemp,
                        onValueChange = { newK ->
                            val roundedK = ((newK.roundToInt() + 5) / 10) * 10
                            pushUndoAndApply(newSettings = currentSettings.copy(wbColorTemp = roundedK.coerceIn(2500, 10000)))
                        },
                        onReset = {
                            pushUndoAndApply(newSettings = currentSettings.copy(wbColorTemp = 5500))
                        }
                    )
                }

                Divider(Modifier.padding(vertical = 4.dp))

                ParameterSliderControl(
                    label = "4a. WB Shift Red / Cyan (0xD19A)",
                    valueText = "R: ${currentSettings.formatSigned(currentSettings.wbShiftR)}",
                    value = currentSettings.wbShiftR.toFloat(),
                    valueRange = -9f..9f,
                    stepSize = 1f,
                    isModified = currentSettings.wbShiftR != initialSnapshot.settings.wbShiftR,
                    onValueChange = {
                        pushUndoAndApply(newSettings = currentSettings.copy(wbShiftR = it.roundToInt().coerceIn(-9, 9)))
                    },
                    onReset = {
                        pushUndoAndApply(newSettings = currentSettings.copy(wbShiftR = 0))
                    }
                )

                ParameterSliderControl(
                    label = "4b. WB Shift Blue / Yellow (0xD19B)",
                    valueText = "B: ${currentSettings.formatSigned(currentSettings.wbShiftB)}",
                    value = currentSettings.wbShiftB.toFloat(),
                    valueRange = -9f..9f,
                    stepSize = 1f,
                    isModified = currentSettings.wbShiftB != initialSnapshot.settings.wbShiftB,
                    onValueChange = {
                        pushUndoAndApply(newSettings = currentSettings.copy(wbShiftB = it.roundToInt().coerceIn(-9, 9)))
                    },
                    onReset = {
                        pushUndoAndApply(newSettings = currentSettings.copy(wbShiftB = 0))
                    }
                )
            }
        }

        // GROUP 3: Tone Curve, Color, Sharpness, NR, Clarity (Params 5..10 & 14)
        item {
            CollapsibleSectionCard(
                title = "3. TONE CURVE, COLOR & DETAIL",
                subtitle = "H${currentSettings.formatSignedFloat(currentSettings.highlight)} S${currentSettings.formatSignedFloat(currentSettings.shadow)} · Col ${currentSettings.formatSigned(currentSettings.color)} · Sh ${currentSettings.formatSigned(currentSettings.sharpness)}",
                expanded = expandToneAndColor,
                onToggle = { expandToneAndColor = !expandToneAndColor }
            ) {
                ParameterSliderControl(
                    label = "5. Highlight Tone (0xD19D, шаг 0.5)",
                    valueText = currentSettings.formatSignedFloat(currentSettings.highlight),
                    value = currentSettings.highlight,
                    valueRange = -2f..4f,
                    stepSize = 0.5f,
                    isModified = currentSettings.highlight != initialSnapshot.settings.highlight,
                    onValueChange = {
                        val snapped = (it * 2f).roundToInt() / 2f
                        pushUndoAndApply(newSettings = currentSettings.copy(highlight = snapped))
                    },
                    onReset = {
                        pushUndoAndApply(newSettings = currentSettings.copy(highlight = 0f))
                    }
                )

                ParameterSliderControl(
                    label = "6. Shadow Tone (0xD19E, шаг 0.5)",
                    valueText = currentSettings.formatSignedFloat(currentSettings.shadow),
                    value = currentSettings.shadow,
                    valueRange = -2f..4f,
                    stepSize = 0.5f,
                    isModified = currentSettings.shadow != initialSnapshot.settings.shadow,
                    onValueChange = {
                        val snapped = (it * 2f).roundToInt() / 2f
                        pushUndoAndApply(newSettings = currentSettings.copy(shadow = snapped))
                    },
                    onReset = {
                        pushUndoAndApply(newSettings = currentSettings.copy(shadow = 0f))
                    }
                )

                if (!currentSim.isMonochrome) {
                    ParameterSliderControl(
                        label = "7. Color (Насыщенность, 0xD19F)",
                        valueText = currentSettings.formatSigned(currentSettings.color),
                        value = currentSettings.color.toFloat(),
                        valueRange = -4f..4f,
                        stepSize = 1f,
                        isModified = currentSettings.color != initialSnapshot.settings.color,
                        onValueChange = {
                            pushUndoAndApply(newSettings = currentSettings.copy(color = it.roundToInt()))
                        },
                        onReset = {
                            pushUndoAndApply(newSettings = currentSettings.copy(color = 0))
                        }
                    )
                } else if (currentSim.supportsMonoToning) {
                    ParameterSliderControl(
                        label = "14a. Monochromatic Color Warm/Cool (0xD193)",
                        valueText = "WC: ${currentSettings.formatSigned(currentSettings.monoWc)}",
                        value = currentSettings.monoWc.toFloat(),
                        valueRange = -18f..18f,
                        stepSize = 1f,
                        isModified = currentSettings.monoWc != initialSnapshot.settings.monoWc,
                        onValueChange = {
                            pushUndoAndApply(newSettings = currentSettings.copy(monoWc = it.roundToInt()))
                        },
                        onReset = {
                            pushUndoAndApply(newSettings = currentSettings.copy(monoWc = 0))
                        }
                    )
                    ParameterSliderControl(
                        label = "14b. Monochromatic Color Magenta/Green (0xD194)",
                        valueText = "MG: ${currentSettings.formatSigned(currentSettings.monoMg)}",
                        value = currentSettings.monoMg.toFloat(),
                        valueRange = -18f..18f,
                        stepSize = 1f,
                        isModified = currentSettings.monoMg != initialSnapshot.settings.monoMg,
                        onValueChange = {
                            pushUndoAndApply(newSettings = currentSettings.copy(monoMg = it.roundToInt()))
                        },
                        onReset = {
                            pushUndoAndApply(newSettings = currentSettings.copy(monoMg = 0))
                        }
                    )
                }

                ParameterSliderControl(
                    label = "8. Sharpness (Резкость, 0xD1A0)",
                    valueText = currentSettings.formatSigned(currentSettings.sharpness),
                    value = currentSettings.sharpness.toFloat(),
                    valueRange = -4f..4f,
                    stepSize = 1f,
                    isModified = currentSettings.sharpness != initialSnapshot.settings.sharpness,
                    onValueChange = {
                        pushUndoAndApply(newSettings = currentSettings.copy(sharpness = it.roundToInt()))
                    },
                    onReset = {
                        pushUndoAndApply(newSettings = currentSettings.copy(sharpness = 0))
                    }
                )

                ParameterSliderControl(
                    label = "9. High ISO NR (Шумоподавление, 0xD1A1)",
                    valueText = currentSettings.formatSigned(currentSettings.highIsoNr),
                    value = currentSettings.highIsoNr.toFloat(),
                    valueRange = -4f..4f,
                    stepSize = 1f,
                    isModified = currentSettings.highIsoNr != initialSnapshot.settings.highIsoNr,
                    onValueChange = {
                        pushUndoAndApply(newSettings = currentSettings.copy(highIsoNr = it.roundToInt()))
                    },
                    onReset = {
                        pushUndoAndApply(newSettings = currentSettings.copy(highIsoNr = 0))
                    }
                )

                ParameterSliderControl(
                    label = "10. Clarity (Чёткость микроконтраста, 0xD1A2)",
                    valueText = currentSettings.formatSigned(currentSettings.clarity),
                    value = currentSettings.clarity.toFloat(),
                    valueRange = -5f..5f,
                    stepSize = 1f,
                    isModified = currentSettings.clarity != initialSnapshot.settings.clarity,
                    onValueChange = {
                        pushUndoAndApply(newSettings = currentSettings.copy(clarity = it.roundToInt()))
                    },
                    onReset = {
                        pushUndoAndApply(newSettings = currentSettings.copy(clarity = 0))
                    }
                )
            }
        }

        // GROUP 4: Grain Effect & Color Chrome (Params 11, 12, 13)
        item {
            CollapsibleSectionCard(
                title = "4. GRAIN EFFECT & COLOR CHROME",
                subtitle = "Grain: ${currentSettings.grainEffect} · CC: ${currentSettings.colorChromeEffect} · FXB: ${currentSettings.colorChromeFxBlue}",
                expanded = expandGrainAndEffects,
                onToggle = { expandGrainAndEffects = !expandGrainAndEffects }
            ) {
                Text("11. Grain Effect (Плёночное зерно, 0xD195)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GrainEffectOption.entries.forEach { grain ->
                        FilterChip(
                            selected = currentSettings.grainEffect == grain.jsonId,
                            onClick = {
                                pushUndoAndApply(newSettings = currentSettings.copy(grainEffect = grain.jsonId))
                            },
                            label = { Text(grain.displayName, fontSize = 11.sp) }
                        )
                    }
                }

                Divider(Modifier.padding(vertical = 4.dp))

                Text("12. Color Chrome Effect (0xD196)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ColorChromeLevel.entries.forEach { cc ->
                        FilterChip(
                            selected = currentSettings.colorChromeEffect == cc.jsonId,
                            onClick = {
                                pushUndoAndApply(newSettings = currentSettings.copy(colorChromeEffect = cc.jsonId))
                            },
                            label = { Text(cc.displayName) }
                        )
                    }
                }

                Text("13. Color Chrome FX Blue (0xD197)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ColorChromeLevel.entries.forEach { ccb ->
                        FilterChip(
                            selected = currentSettings.colorChromeFxBlue == ccb.jsonId,
                            onClick = {
                                pushUndoAndApply(newSettings = currentSettings.copy(colorChromeFxBlue = ccb.jsonId))
                            },
                            label = { Text(ccb.displayName) }
                        )
                    }
                }
            }
        }

        // GROUP 5: Recipe Name, Category, Tags, Author (Section 8)
        item {
            CollapsibleSectionCard(
                title = "5. ОПИСАНИЕ, КАТЕГОРИЯ И ТЕГИ РЕЦЕПТА",
                subtitle = "$name · ${category.titleEn}",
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
                Text("Категория:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RecipeCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.titleEn, fontSize = 11.sp) }
                        )
                    }
                }
            }
        }

        // Bottom Save & Transfer Actions
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onSaveRecipe(buildCurrentRecipe(asNewCopy = false)) },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Сохранить в Мои рецепты", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            val saved = buildCurrentRecipe(asNewCopy = false)
                            onSaveRecipe(saved)
                            onTransferRecipe(saved)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Upload, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("В слот C1–C4", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // Comparison of Original vs Modified Values Dialog (Section 6.3)
    if (showDiffDialog) {
        val diffs = remember(currentSim, currentSettings, initialSnapshot) {
            buildList {
                if (currentSim != initialSnapshot.simulation) {
                    add("Film Simulation: ${initialSnapshot.simulation.shortName} → ${currentSim.shortName}")
                }
                val a = initialSnapshot.settings
                val b = currentSettings
                if (a.dynamicRange != b.dynamicRange) add("Dynamic Range: ${a.dynamicRange} → ${b.dynamicRange}")
                if (a.dRangePriority != b.dRangePriority) add("D-Range Priority: ${a.dRangePriority} → ${b.dRangePriority}")
                if (a.whiteBalance != b.whiteBalance) add("White Balance: ${a.whiteBalance} → ${b.whiteBalance}")
                if (a.wbColorTemp != b.wbColorTemp) add("Kelvin: ${a.wbColorTemp}K → ${b.wbColorTemp}K")
                if (a.wbShiftR != b.wbShiftR) add("WB Shift R: ${a.formatSigned(a.wbShiftR)} → ${b.formatSigned(b.wbShiftR)}")
                if (a.wbShiftB != b.wbShiftB) add("WB Shift B: ${a.formatSigned(a.wbShiftB)} → ${b.formatSigned(b.wbShiftB)}")
                if (a.highlight != b.highlight) add("Highlight: ${a.formatSignedFloat(a.highlight)} → ${b.formatSignedFloat(b.highlight)}")
                if (a.shadow != b.shadow) add("Shadow: ${a.formatSignedFloat(a.shadow)} → ${b.formatSignedFloat(b.shadow)}")
                if (a.color != b.color) add("Color: ${a.formatSigned(a.color)} → ${b.formatSigned(b.color)}")
                if (a.sharpness != b.sharpness) add("Sharpness: ${a.formatSigned(a.sharpness)} → ${b.formatSigned(b.sharpness)}")
                if (a.highIsoNr != b.highIsoNr) add("High ISO NR: ${a.formatSigned(a.highIsoNr)} → ${b.formatSigned(b.highIsoNr)}")
                if (a.clarity != b.clarity) add("Clarity: ${a.formatSigned(a.clarity)} → ${b.formatSigned(b.clarity)}")
                if (a.grainEffect != b.grainEffect) add("Grain: ${a.grainEffect} → ${b.grainEffect}")
                if (a.colorChromeEffect != b.colorChromeEffect) add("Color Chrome: ${a.colorChromeEffect} → ${b.colorChromeEffect}")
                if (a.colorChromeFxBlue != b.colorChromeFxBlue) add("Color Chrome FX Blue: ${a.colorChromeFxBlue} → ${b.colorChromeFxBlue}")
                if (a.monoWc != b.monoWc) add("Mono WC: ${a.formatSigned(a.monoWc)} → ${b.formatSigned(b.monoWc)}")
                if (a.monoMg != b.monoMg) add("Mono MG: ${a.formatSigned(a.monoMg)} → ${b.formatSigned(b.monoMg)}")
            }
        }
        AlertDialog(
            onDismissRequest = { showDiffDialog = false },
            title = { Text("Сравнение первоначальных и изменённых значений") },
            text = {
                if (diffs.isEmpty()) {
                    Text("Все параметры совпадают с исходным рецептом «${baseRecipe.name}».")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        diffs.forEach { line ->
                            Text(line, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDiffDialog = false }) {
                    Text("Закрыть")
                }
            }
        )
    }

    // Create Recipe Based on Existing Dialog (Section 6.3)
    if (showBasePickerDialog) {
        AlertDialog(
            onDismissRequest = { showBasePickerDialog = false },
            title = { Text("Создать на основе существующего рецепта") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(300.dp),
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
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text(item.name, fontWeight = FontWeight.Bold)
                                Text(item.settings.shortSummary(item.filmSimulationEnum), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBasePickerDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    // Restore Previous Version Dialog (Section 8)
    if (showVersionHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showVersionHistoryDialog = false },
            title = { Text("История версий рецепта") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(versionHistory.size) { idx ->
                        val ver = versionHistory[idx]
                        val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()) }
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showVersionHistoryDialog = false
                                    onRestoreVersion(ver)
                                }
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text("Версия v${ver.versionNumber} · ${fmt.format(Date(ver.savedAtTimestamp))}", fontWeight = FontWeight.Bold)
                                Text(ver.note, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVersionHistoryDialog = false }) {
                    Text("Закрыть")
                }
            }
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
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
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
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    content()
                }
            }
        }
    }
}

/**
 * Large one-handed ergonomic slider control with + / - buttons, numeric indicator,
 * and individual parameter reset button (Section 4 & Section 6.2).
 */
@Composable
private fun ParameterSliderControl(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    stepSize: Float,
    isModified: Boolean,
    onValueChange: (Float) -> Unit,
    onReset: () -> Unit
) {
    val totalSteps = (((valueRange.endInclusive - valueRange.start) / stepSize).roundToInt() - 1).coerceAtLeast(0)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isModified) FontWeight.Bold else FontWeight.Medium
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = if (isModified) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = valueText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                IconButton(onClick = onReset, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "Сбросить параметр",
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(
                onClick = {
                    val next = (value - stepSize).coerceIn(valueRange.start, valueRange.endInclusive)
                    onValueChange(next)
                },
                modifier = Modifier.size(38.dp)
            ) {
                Icon(Icons.Default.Remove, contentDescription = "Уменьшить")
            }
            Slider(
                value = value.coerceIn(valueRange.start, valueRange.endInclusive),
                onValueChange = onValueChange,
                valueRange = valueRange,
                steps = totalSteps,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    val next = (value + stepSize).coerceIn(valueRange.start, valueRange.endInclusive)
                    onValueChange(next)
                },
                modifier = Modifier.size(38.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Увеличить")
            }
        }
    }
}
