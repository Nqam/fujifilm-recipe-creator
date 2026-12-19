package com.fujirecipe.manager.recipetransfer

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fujirecipe.manager.cameraconnection.CameraConnectionState
import com.fujirecipe.manager.cameraprotocol.BankCodec
import com.fujirecipe.manager.cameraprotocol.CameraSlotState
import com.fujirecipe.manager.cameraprotocol.PtpStringCodec
import com.fujirecipe.manager.cameraprotocol.SlotWriteReport
import com.fujirecipe.manager.localstorage.db.SlotBackupEntity
import com.fujirecipe.manager.localstorage.db.TransferHistoryEntity
import com.fujirecipe.manager.localstorage.model.Recipe
import com.fujirecipe.manager.localstorage.model.RecipeValidator
import com.fujirecipe.manager.recipepreview.PreviewBitmapLoader
import com.fujirecipe.manager.recipepreview.TestSceneType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CameraTransferScreen(
    connectionState: CameraConnectionState,
    selectedRecipeForTransfer: Recipe?,
    allRecipes: List<Recipe>,
    slotBackups: List<SlotBackupEntity>,
    transferHistory: List<TransferHistoryEntity>,
    allowClarity: Boolean,
    useSimulatedXm5: Boolean,
    detailedSlotsMode: Boolean = false,
    customPhotoUri: Uri? = null,
    shutterCount: Int? = null,
    shutterCountUpdatedAt: Long = 0L,
    shutterCountStatusMessage: String? = null,
    onRefreshShutterCountOverUsb: (() -> Unit)? = null,
    onPickOriginalFileForShutterCount: (() -> Unit)? = null,
    isTransferring: Boolean,
    lastWriteReport: SlotWriteReport?,
    transferErrorMessage: String?,
    onSelectRecipe: (Recipe) -> Unit,
    onScanUsb: () -> Unit,
    onRequestPermission: () -> Unit,
    onRefreshSlots: () -> Unit,
    onToggleSimulatedXm5: (Boolean) -> Unit,
    onConfirmWriteToSlot: (slotNumber: Int, customSlotName: String, recipe: Recipe) -> Unit,
    onRestoreBackup: (SlotBackupEntity) -> Unit,
    onCopySlotToEditor: ((CameraSlotState) -> Unit)? = null,
    onDismissReport: () -> Unit
) {
    var activeRecipe by remember(selectedRecipeForTransfer) {
        mutableStateOf(selectedRecipeForTransfer ?: allRecipes.firstOrNull())
    }
    LaunchedEffect(allRecipes) {
        if (activeRecipe == null && allRecipes.isNotEmpty()) {
            activeRecipe = allRecipes.first()
        }
    }
    var targetSlot by remember { mutableIntStateOf(1) }
    var customSlotName by remember(activeRecipe?.id) {
        mutableStateOf(PtpStringCodec.sanitizeSlotName(activeRecipe?.name ?: "Classic Recipe"))
    }
    var showConfirmOverwriteDialog by remember { mutableStateOf(false) }
    var showRecipeSelectorSheet by remember { mutableStateOf(false) }
    var showBackups by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var slotPreviewScene by remember { mutableStateOf<TestSceneType?>(null) }
    var slotPreviewVariant by remember { mutableIntStateOf(0) }
    var useCustomSlotPreview by remember(customPhotoUri) { mutableStateOf(customPhotoUri != null) }
    val transferContext = LocalContext.current
    var hoistedCustomThumb by remember(customPhotoUri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(customPhotoUri) {
        hoistedCustomThumb = if (customPhotoUri != null) {
            withContext(Dispatchers.IO) {
                PreviewBitmapLoader.loadBitmapFromUri(transferContext, customPhotoUri, maxDimension = 360)
            }
        } else null
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Connection Status Card
        item {
            ConnectionStatusCard(
                state = connectionState,
                useSimulatedXm5 = useSimulatedXm5,
                shutterCount = shutterCount,
                shutterCountUpdatedAt = shutterCountUpdatedAt,
                shutterCountStatusMessage = shutterCountStatusMessage,
                onRefreshShutterCountOverUsb = onRefreshShutterCountOverUsb,
                onPickOriginalFileForShutterCount = onPickOriginalFileForShutterCount,
                onScanUsb = onScanUsb,
                onRequestPermission = onRequestPermission,
                onRefreshSlots = onRefreshSlots,
                onToggleSimulated = onToggleSimulatedXm5
            )
        }

        // 2. Slots C1 - C4 Display (Section 9.2)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Слоты камеры (C1–C4)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                if (detailedSlotsMode) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (customPhotoUri != null) {
                            item {
                                FilterChip(
                                    selected = useCustomSlotPreview,
                                    onClick = { useCustomSlotPreview = true },
                                    label = { Text("Моё фото", fontSize = 11.sp) }
                                )
                            }
                        }
                        item {
                            FilterChip(
                                selected = !useCustomSlotPreview && slotPreviewScene == null,
                                onClick = {
                                    useCustomSlotPreview = false
                                    if (slotPreviewScene == null) {
                                        slotPreviewVariant = (slotPreviewVariant + 1) % 4
                                    } else {
                                        slotPreviewScene = null
                                    }
                                },
                                label = { Text("Авто (${slotPreviewVariant + 1}/4)", fontSize = 11.sp) }
                            )
                        }
                        items(TestSceneType.entries) { scene ->
                            val isSceneSelected = !useCustomSlotPreview && slotPreviewScene == scene
                            FilterChip(
                                selected = isSceneSelected,
                                onClick = {
                                    useCustomSlotPreview = false
                                    if (slotPreviewScene == scene) {
                                        slotPreviewVariant = (slotPreviewVariant + 1) % scene.galleryAssets.size
                                    } else {
                                        slotPreviewScene = scene
                                    }
                                },
                                label = {
                                    Text(
                                        text = if (isSceneSelected) "${scene.titleRu} (${slotPreviewVariant + 1}/${scene.galleryAssets.size})" else scene.titleRu,
                                        fontSize = 11.sp
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        val readyState = connectionState as? CameraConnectionState.ConnectedReady
        val slotsMap = readyState?.slots?.associateBy { it.slotNumber } ?: emptyMap()

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (slotNum in 1..4) {
                    val slotState = slotsMap[slotNum]
                    val isSelected = targetSlot == slotNum
                    SlotCard(
                        slotNumber = slotNum,
                        slotState = slotState,
                        isSelected = isSelected,
                        isCameraConnected = readyState != null,
                        detailedSlotsMode = detailedSlotsMode,
                        customPhotoUri = if (useCustomSlotPreview) customPhotoUri else null,
                        customBitmap = if (useCustomSlotPreview) hoistedCustomThumb else null,
                        overrideScene = slotPreviewScene,
                        previewVariantIndex = slotPreviewVariant,
                        onClick = { targetSlot = slotNum },
                        onCopyToEditor = if (slotState != null && onCopySlotToEditor != null) {
                            { onCopySlotToEditor(slotState) }
                        } else null
                    )
                }
            }
        }

        // 4. Recipe to Transfer & Compatibility Check (Section 9.3 & 9.4)
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Запись в слот C$targetSlot",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TextButton(onClick = { showRecipeSelectorSheet = true }) {
                            Text("Сменить рецепт")
                        }
                    }

                    val recipe = activeRecipe
                    if (recipe == null) {
                        Text("Выберите рецепт в каталоге или создайте в Конструкторе.")
                    } else {
                        val validation = remember(recipe) { RecipeValidator.validateForXm5(recipe) }

                        Text(
                            text = recipe.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${recipe.filmSimulationEnum.displayName} · ${recipe.settings.dynamicRange}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = customSlotName,
                            onValueChange = { raw ->
                                customSlotName = raw.filter { ch -> ch.code in 0x20..0x7E }.take(25)
                            },
                            label = { Text("Название слота (латиница, до 25 символов)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (validation.errors.isNotEmpty()) {
                            validation.errors.forEach { err ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = err,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }

                        if (validation.warnings.isNotEmpty()) {
                            validation.warnings.forEach { warn ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        tint = Color(0xFFE6A100),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = warn,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = { showConfirmOverwriteDialog = true },
                            enabled = readyState != null && validation.isValid && !isTransferring,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (isTransferring) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("Запись и read-back проверка C$targetSlot...")
                            } else {
                                Icon(Icons.Default.Upload, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Запись в слот C$targetSlot",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Latest Slot Backups & Rollback (collapsed by default, 1 per slot C1..C4)
        if (slotBackups.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showBackups = !showBackups },
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Резервные копии слотов (${slotBackups.take(4).size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Icon(
                            imageVector = if (showBackups) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null
                        )
                    }
                }
            }
            if (showBackups) {
                items(slotBackups.take(4)) { backup ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Слот C${backup.slotNumber} · «${backup.slotName.ifBlank { "Без имени" }}»",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()) }
                                Text(
                                    text = "${backup.cameraModel} · ${fmt.format(Date(backup.createdAtTimestamp))}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = { onRestoreBackup(backup) },
                                enabled = readyState != null && !isTransferring
                            ) {
                                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Вернуть")
                            }
                        }
                    }
                }
            }
        }

        // 6. Transfer Operations History (collapsed by default, last 10)
        if (transferHistory.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showHistory = !showHistory },
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "История операций (${transferHistory.take(10).size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Icon(
                            imageVector = if (showHistory) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null
                        )
                    }
                }
            }
            if (showHistory) {
                items(transferHistory.take(10)) { item ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (item.success && item.verifiedReadBack) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        tint = if (item.success && item.verifiedReadBack) Color(0xFF2E7D32) else Color(0xFFE6A100),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "C${item.slotNumber} ← ${item.recipeName}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                val fmt = remember { SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()) }
                                Text(
                                    text = fmt.format(Date(item.timestamp)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = item.detailsReport,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    // Pre-Write Confirmation Dialog showing exact parameters to be written (Section 9.3 step 5-6)
    if (showConfirmOverwriteDialog && activeRecipe != null) {
        val recipe = activeRecipe!!
        val currentSlot = (connectionState as? CameraConnectionState.ConnectedReady)
            ?.slots?.firstOrNull { it.slotNumber == targetSlot }
        val encodedProps = remember(recipe, allowClarity) {
            BankCodec.encodeRecipeSettings(recipe.filmSimulationEnum, recipe.settings, allowClarity)
        }

        AlertDialog(
            onDismissRequest = { showConfirmOverwriteDialog = false },
            title = {
                Text("Подтверждение перезаписи слота C$targetSlot")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "Текущий слот C$targetSlot: «${currentSlot?.customName?.ifBlank { "Без имени" } ?: "Неизвестно"}» (${currentSlot?.simulation?.shortName ?: "—"})",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Будет создана резервная копия слота C$targetSlot и записаны следующие PTP-параметры рецепта:",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Divider(Modifier.padding(vertical = 4.dp))
                    Text(
                        text = "• 0xD18D Имя: \"${customSlotName.ifBlank { recipe.name }}\"\n" +
                            "• 0xD192 Film Sim: ${recipe.filmSimulationEnum.displayName}\n" +
                            "• 0xD190 Dynamic Range: ${recipe.settings.dynamicRange}\n" +
                            "• 0xD199 White Balance: ${recipe.settings.whiteBalance} (R${recipe.settings.formatSigned(recipe.settings.wbShiftR)} B${recipe.settings.formatSigned(recipe.settings.wbShiftB)})\n" +
                            "• 0xD19D/9E Tone: H ${recipe.settings.formatSignedFloat(recipe.settings.highlight)} / S ${recipe.settings.formatSignedFloat(recipe.settings.shadow)}\n" +
                            "• 0xD195 Grain: ${recipe.settings.grainEffect}\n" +
                            "• 0xD196/97 Color Chrome: ${recipe.settings.colorChromeEffect} / FX Blue: ${recipe.settings.colorChromeFxBlue}\n" +
                            "• 0xD19F/A0/A1/A2: Color ${recipe.settings.formatSigned(recipe.settings.color)}, Sharp ${recipe.settings.formatSigned(recipe.settings.sharpness)}, NR ${recipe.settings.formatSigned(recipe.settings.highIsoNr)}, Clarity ${if (allowClarity) recipe.settings.formatSigned(recipe.settings.clarity) else "0 (защита задержки)"}\n" +
                            "Всего свойств рецепта: ${encodedProps.size}. Настройки съёмки (ISO, выдержка, диафрагма, AF, размер кадра) НЕ изменяются.",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                    Divider(Modifier.padding(vertical = 4.dp))
                    Text(
                        text = "Примечание X-M5: чтобы камера использовала симуляцию из слота C$targetSlot, диск Film Simulation на верхней панели камеры должен стоять в положении «C».",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmOverwriteDialog = false
                        val sanitized = PtpStringCodec.sanitizeSlotName(customSlotName).ifBlank {
                            PtpStringCodec.sanitizeSlotName(recipe.name)
                        }
                        onConfirmWriteToSlot(targetSlot, sanitized, recipe)
                    }
                ) {
                    Text("Подтвердить запись в C$targetSlot")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmOverwriteDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    // Recipe Selector Dialog
    if (showRecipeSelectorSheet) {
        AlertDialog(
            onDismissRequest = { showRecipeSelectorSheet = false },
            title = { Text("Выберите рецепт для записи") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(allRecipes) { item ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    activeRecipe = item
                                    customSlotName = PtpStringCodec.sanitizeSlotName(item.name)
                                    onSelectRecipe(item)
                                    showRecipeSelectorSheet = false
                                },
                            colors = CardDefaults.cardColors(
                                containerColor = if (item.id == activeRecipe?.id)
                                    MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text(item.name, fontWeight = FontWeight.Bold)
                                Text(
                                    item.settings.shortSummary(item.filmSimulationEnum),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRecipeSelectorSheet = false }) {
                    Text("Закрыть")
                }
            }
        )
    }

    // Post-Write Verification Report Dialog (Section 9.3 step 9-10)
    if (lastWriteReport != null || transferErrorMessage != null) {
        AlertDialog(
            onDismissRequest = onDismissReport,
            title = {
                Text(
                    when {
                        transferErrorMessage != null -> "Ошибка записи рецепта"
                        lastWriteReport?.isFullyVerified == true -> "Рецепт успешно записан в C${lastWriteReport.slotNumber}"
                        else -> "Запись в C${lastWriteReport?.slotNumber} завершена с примечаниями"
                    }
                )
            },
            text = {
                if (transferErrorMessage != null) {
                    Text(transferErrorMessage, color = MaterialTheme.colorScheme.error)
                } else if (lastWriteReport != null) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = "Слот C${lastWriteReport.slotNumber}: имя в камере «${lastWriteReport.readBackSlotName}»",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Результат обратного чтения (GetDevicePropValue 0x1015):\n" +
                                "• Записано и подтверждено: ${lastWriteReport.fieldResults.count { it.matchedReadBack }}\n" +
                                "• Без изменений (уже совпадали): ${lastWriteReport.unchangedCount}\n" +
                                "• Ограничено камерой: ${lastWriteReport.refusedFields.size}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (lastWriteReport.refusedFields.isNotEmpty()) {
                            Divider()
                            lastWriteReport.refusedFields.forEach { rf ->
                                Text(
                                    text = "• ${rf.prop.displayName} (${rf.prop.hex}): ${rf.note}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFE6A100)
                                )
                            }
                        }
                        Divider()
                        Text(
                            text = "Текущий профиль в C${lastWriteReport.slotNumber}: ${lastWriteReport.afterState.settings.shortSummary(lastWriteReport.afterState.simulation)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = onDismissReport) {
                    Text("Понятно")
                }
            }
        )
    }
}

@Composable
private fun ConnectionStatusCard(
    state: CameraConnectionState,
    useSimulatedXm5: Boolean,
    shutterCount: Int? = null,
    shutterCountUpdatedAt: Long = 0L,
    shutterCountStatusMessage: String? = null,
    onRefreshShutterCountOverUsb: (() -> Unit)? = null,
    onPickOriginalFileForShutterCount: (() -> Unit)? = null,
    onScanUsb: () -> Unit,
    onRequestPermission: () -> Unit,
    onRefreshSlots: () -> Unit,
    onToggleSimulated: (Boolean) -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (state) {
                is CameraConnectionState.ConnectedReady -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF2E7D32))
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "${state.deviceInfo.manufacturer} ${state.deviceInfo.model}" +
                                        if (state.isSimulated) " (Симулятор PTP)" else " (USB Type-C)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Прошивка: v${state.deviceInfo.firmwareVersion} · Режим: ${state.deviceInfo.usbMode.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = onRefreshSlots) {
                            Icon(Icons.Default.Refresh, contentDescription = "Обновить слоты")
                        }
                    }
                    Surface(
                        color = Color(0xFF2E7D32).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "Готова к переносу рецептов · Слоты C1–C${state.deviceInfo.slotCount} доступны для чтения и записи",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF4CAF50),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                is CameraConnectionState.PermissionRequired -> {
                    Text(
                        text = "Обнаружена камера ${state.usbDeviceName} (VID 0x%04X / PID 0x%04X)".format(state.vendorId, state.productId),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Требуется разрешение Android на доступ к USB-устройству.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(onClick = onRequestPermission, modifier = Modifier.fillMaxWidth()) {
                        Text("Предоставить USB-доступ")
                    }
                }

                is CameraConnectionState.WrongUsbMode -> {
                    Text(
                        text = "Fujifilm X-M5 подключена в режиме ${state.deviceInfo.usbMode.label}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = "В режиме чтения карты памяти камера блокирует доступ к слотам C1–C4.\n" +
                            "Инструкция:\n" +
                            "1. Отключите кабель USB-C от камеры.\n" +
                            "2. Откройте MENU/OK → вкладка Network/USB Setting.\n" +
                            "3. Выберите CONNECTION MODE → USB RAW CONV./BACKUP RESTORE.\n" +
                            "4. Установите USB POWER SUPPLY/COMM SETTING → AUTO.\n" +
                            "5. Выключите камеру, подключите кабель USB-C и включите камеру.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(onClick = onScanUsb, modifier = Modifier.fillMaxWidth()) {
                        Text("Проверить снова")
                    }
                }

                is CameraConnectionState.Connecting -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Подключение к Fujifilm X-M5 и чтение слотов C1–C4...")
                    }
                }

                is CameraConnectionState.Error -> {
                    Text(
                        text = state.reason,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                    Text(text = state.instruction, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onScanUsb, modifier = Modifier.fillMaxWidth()) {
                        Text("Повторить подключение")
                    }
                }

                is CameraConnectionState.Disconnected -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.CameraAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Fujifilm X-M5 не подключена",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            val deviceName = remember {
                                listOf(Build.MANUFACTURER, Build.MODEL)
                                    .filter { it.isNotBlank() }
                                    .distinct()
                                    .joinToString(" ")
                                    .ifBlank { "Android" }
                            }
                            Text(
                                text = "Подключите камеру к $deviceName кабелем USB Type-C (Data)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = "Перед подключением установите в меню X-M5:\n" +
                            "• Network/USB Setting → CONNECTION MODE → USB RAW CONV./BACKUP RESTORE\n" +
                            "• USB POWER SUPPLY/COMM SETTING → AUTO\n" +
                            "• Верхний диск Film Simulation → положение «C»",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onScanUsb, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Usb, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Найти камеру по USB Type-C")
                    }
                }
            }

            Divider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Количество снимков",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (shutterCount != null && shutterCountUpdatedAt > 0L) {
                        val formattedTime = remember(shutterCountUpdatedAt) {
                            SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
                                .format(Date(shutterCountUpdatedAt))
                        }
                        Text(
                            text = "Обновлено: $formattedTime",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (state is CameraConnectionState.ConnectedReady && !state.isSimulated) {
                        Text(
                            text = "В режиме RAW CONV. камера не отдаёт файлы по USB — выберите JPEG/RAF",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = shutterCount?.toString() ?: "Нет данных",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        fontFamily = if (shutterCount != null) FontFamily.Monospace else FontFamily.Default,
                        color = if (shutterCount != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (onRefreshShutterCountOverUsb != null) {
                        IconButton(
                            onClick = onRefreshShutterCountOverUsb,
                            enabled = (state is CameraConnectionState.ConnectedReady && !state.isSimulated) ||
                                state is CameraConnectionState.WrongUsbMode,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "Обновить счётчик по USB",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (onPickOriginalFileForShutterCount != null) {
                        TextButton(
                            onClick = onPickOriginalFileForShutterCount
                        ) {
                            Text("Из JPEG/RAF", fontSize = 11.sp)
                        }
                    }
                }
            }
            if (!shutterCountStatusMessage.isNullOrBlank()) {
                Text(
                    text = shutterCountStatusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFE6A100)
                )
            }
        }
    }
}

@Composable
private fun SlotCard(
    slotNumber: Int,
    slotState: CameraSlotState?,
    isSelected: Boolean,
    isCameraConnected: Boolean,
    detailedSlotsMode: Boolean = false,
    customPhotoUri: Uri? = null,
    customBitmap: Bitmap? = null,
    overrideScene: TestSceneType? = null,
    previewVariantIndex: Int = 0,
    onClick: () -> Unit,
    onCopyToEditor: (() -> Unit)? = null
) {
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected)
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            else MaterialTheme.colorScheme.surface
        )
    ) {
        if (detailedSlotsMode && slotState != null) {
            val context = LocalContext.current
            val scene = overrideScene ?: when (slotNumber) {
                1 -> TestSceneType.STREET
                2 -> TestSceneType.NATURE_LANDSCAPE
                3 -> TestSceneType.CITY_ARCHITECTURE
                else -> TestSceneType.PORTRAIT
            }
            val assetPath = scene.galleryAssets[previewVariantIndex % scene.galleryAssets.size]
            val initialThumb = remember(customBitmap, assetPath, slotState.simulation, slotState.settings) {
                customBitmap?.let {
                    PreviewBitmapLoader.getCachedStyledThumbnail(
                        source = it,
                        simulation = slotState.simulation,
                        settings = slotState.settings,
                        cacheKeyPrefix = "slot$slotNumber:$assetPath:${customPhotoUri ?: ""}"
                    )
                }
            }
            val styledThumb by produceState<Bitmap?>(
                initialValue = initialThumb,
                key1 = customBitmap,
                key2 = assetPath,
                key3 = Triple(slotState.simulation, slotState.settings, customPhotoUri)
            ) {
                value = withContext(Dispatchers.Default) {
                    val sourceBitmap = customBitmap ?: PreviewBitmapLoader.loadBitmap(
                        context,
                        assetPath,
                        scene,
                        maxDimension = 360
                    )
                    PreviewBitmapLoader.renderStyledThumbnail(
                        source = sourceBitmap,
                        simulation = slotState.simulation,
                        settings = slotState.settings,
                        cacheKeyPrefix = "slot$slotNumber:$assetPath:${customPhotoUri ?: ""}"
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 120.dp, height = 80.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    styledThumb?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = slotState.customName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Surface(
                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(bottomEnd = 8.dp),
                        modifier = Modifier.align(Alignment.TopStart)
                    ) {
                        Text(
                            text = "C$slotNumber",
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else Color(0xFFFFCC80),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.68f),
                        shape = RoundedCornerShape(topStart = 8.dp),
                        modifier = Modifier.align(Alignment.BottomEnd)
                    ) {
                        Text(
                            text = slotState.simulation.shortName,
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = slotState.customName.ifBlank { "Слот C$slotNumber (Без названия)" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = slotState.settings.shortSummary(slotState.simulation),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = isSelected,
                            onClick = onClick,
                            label = { Text(if (isSelected) "Выбран C$slotNumber" else "Выбрать C$slotNumber", fontSize = 11.sp) }
                        )
                        if (onCopyToEditor != null) {
                            OutlinedButton(
                                onClick = onCopyToEditor,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.height(32.dp),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("В конструктор", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        } else {
            Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "C$slotNumber",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                val title = when {
                    !isCameraConnected -> "Неизвестно (камера не подключена)"
                    slotState == null -> "Неизвестно"
                    slotState.customName.isBlank() -> "Слот C$slotNumber (Без названия)"
                    else -> slotState.customName
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (slotState != null) {
                    Text(
                        text = slotState.settings.shortSummary(slotState.simulation),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Нажмите для выбора слота C$slotNumber",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = isSelected,
                    onClick = onClick,
                    label = { Text(if (isSelected) "Выбран" else "Выбрать") }
                )
                if (onCopyToEditor != null) {
                    TextButton(
                        onClick = onCopyToEditor,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text("В конструктор", fontSize = 11.sp)
                    }
                }
            }
        }
        }
    }
}
