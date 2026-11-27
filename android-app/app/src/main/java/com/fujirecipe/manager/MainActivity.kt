package com.fujirecipe.manager

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.fujirecipe.manager.appupdater.AppUpdateInfo
import com.fujirecipe.manager.appupdater.GitHubAppUpdater
import com.fujirecipe.manager.cameraconnection.CameraConnectionManager
import com.fujirecipe.manager.cameraconnection.CameraConnectionState
import com.fujirecipe.manager.cameraprotocol.BankCodec
import com.fujirecipe.manager.cameraprotocol.BankProp
import com.fujirecipe.manager.cameraprotocol.SlotWriteReport
import com.fujirecipe.manager.githubsync.GitHubRecipeSyncManager
import com.fujirecipe.manager.githubsync.LibraryUpdateCheckResult
import com.fujirecipe.manager.localstorage.db.RecipeDatabase
import com.fujirecipe.manager.localstorage.db.RecipeVersionEntity
import com.fujirecipe.manager.localstorage.db.SlotBackupEntity
import com.fujirecipe.manager.localstorage.model.Recipe
import com.fujirecipe.manager.localstorage.model.RecipeSettings
import com.fujirecipe.manager.localstorage.prefs.AppPreferences
import com.fujirecipe.manager.localstorage.prefs.UserSettingsState
import com.fujirecipe.manager.localstorage.repository.RecipeRepository
import com.fujirecipe.manager.recipeeditor.RecipeEditorScreen
import com.fujirecipe.manager.recipelibrary.RecipeLibraryScreen
import com.fujirecipe.manager.recipetransfer.CameraTransferScreen
import com.fujirecipe.manager.ui.theme.FujiRecipeTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * 5 main sections of FujiRecipe Manager required by Section 3 of the ТЗ.
 */
enum class MainTab(val title: String, val icon: ImageVector) {
    RECIPES("Рецепты", Icons.Default.Collections),
    EDITOR("Конструктор", Icons.Default.Tune),
    MY_RECIPES("Мои рецепты", Icons.Default.Bookmark),
    CAMERA("Камера", Icons.Default.CameraAlt),
    SETTINGS("Настройки", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {

    private lateinit var database: RecipeDatabase
    private lateinit var repository: RecipeRepository
    private lateinit var preferences: AppPreferences
    private lateinit var cameraManager: CameraConnectionManager
    private lateinit var githubSyncManager: GitHubRecipeSyncManager
    private lateinit var appUpdater: GitHubAppUpdater

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        database = RecipeDatabase.getInstance(applicationContext)
        repository = RecipeRepository(applicationContext, database.recipeDao())
        preferences = AppPreferences(applicationContext)
        cameraManager = CameraConnectionManager(applicationContext, lifecycleScope)
        githubSyncManager = GitHubRecipeSyncManager(repository)
        appUpdater = GitHubAppUpdater(applicationContext)

        lifecycleScope.launch {
            repository.ensureSeededFromAssets()
            cameraManager.scanAndConnect()
        }

        setContent {
            val userPrefs by preferences.settingsFlow.collectAsState(initial = UserSettingsState())
            val allRecipes by repository.allRecipesFlow.collectAsState(initial = emptyList())
            val slotBackups by repository.slotBackupsFlow.collectAsState(initial = emptyList())
            val transferHistory by repository.transferHistoryFlow.collectAsState(initial = emptyList())
            val connectionState by cameraManager.connectionState.collectAsState()

            LaunchedEffect(userPrefs.useSimulatedXm5WhenNoUsb) {
                cameraManager.setSimulatedFallback(userPrefs.useSimulatedXm5WhenNoUsb)
            }

            FujiRecipeTheme(themeMode = userPrefs.themeMode) {
                FujiRecipeManagerApp(
                    userPrefs = userPrefs,
                    allRecipes = allRecipes,
                    slotBackups = slotBackups,
                    transferHistory = transferHistory,
                    connectionState = connectionState,
                    repository = repository,
                    preferences = preferences,
                    cameraManager = cameraManager,
                    githubSyncManager = githubSyncManager,
                    appUpdater = appUpdater
                )
            }
        }
    }
}

@Composable
fun FujiRecipeManagerApp(
    userPrefs: UserSettingsState,
    allRecipes: List<Recipe>,
    slotBackups: List<SlotBackupEntity>,
    transferHistory: List<com.fujirecipe.manager.localstorage.db.TransferHistoryEntity>,
    connectionState: CameraConnectionState,
    repository: RecipeRepository,
    preferences: AppPreferences,
    cameraManager: CameraConnectionManager,
    githubSyncManager: GitHubRecipeSyncManager,
    appUpdater: GitHubAppUpdater
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentTab by remember { mutableStateOf(MainTab.RECIPES) }
    var editorRecipe by remember { mutableStateOf<Recipe?>(null) }
    var editorVersionHistory by remember { mutableStateOf<List<RecipeVersionEntity>>(emptyList()) }
    var transferRecipe by remember { mutableStateOf<Recipe?>(null) }

    var isTransferring by remember { mutableStateOf(false) }
    var lastWriteReport by remember { mutableStateOf<SlotWriteReport?>(null) }
    var transferError by remember { mutableStateOf<String?>(null) }

    // JSON Export / Import dialogs
    var exportedJsonDialogText by remember { mutableStateOf<String?>(null) }
    var showImportJsonDialog by remember { mutableStateOf(false) }
    var importJsonInput by remember { mutableStateOf("") }

    // GitHub Library Sync & APK Update state (Sections 11 & 12)
    var pendingLibraryCheck by remember { mutableStateOf<LibraryUpdateCheckResult?>(null) }
    var isSyncingLibrary by remember { mutableStateOf(false) }
    var syncStatusMessage by remember { mutableStateOf<String?>(null) }

    var availableAppUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var isCheckingAppUpdate by remember { mutableStateOf(false) }
    var isDownloadingApk by remember { mutableStateOf(false) }
    var appUpdateStatusMessage by remember { mutableStateOf<String?>(null) }

    // Automatic startup non-blocking check for new recipes and app updates (Sections 11.1 & 12)
    LaunchedEffect(Unit) {
        // 1. Check GitHub recipe library updates
        githubSyncManager.checkForLibraryUpdates(
            owner = userPrefs.githubOwner,
            repo = userPrefs.githubRepo,
            branch = userPrefs.githubBranch,
            currentLocalRecipes = allRecipes
        ).onSuccess { checkResult ->
            pendingLibraryCheck = checkResult
            preferences.setAvailableLibraryUpdates(checkResult.newOrUpdatedEntries.size)
        }

        // 2. Check GitHub Releases for APK update
        appUpdater.checkLatestRelease(
            owner = userPrefs.githubOwner,
            repo = userPrefs.githubRepo,
            installedVersionName = BuildConfig.VERSION_NAME
        ).onSuccess { updateInfo ->
            if (updateInfo.isUpdateAvailable) {
                availableAppUpdate = updateInfo
            }
        }
    }

    LaunchedEffect(editorRecipe?.id) {
        val id = editorRecipe?.id
        editorVersionHistory = if (id != null) repository.getVersionHistory(id) else emptyList()
    }

    Scaffold(
        topBar = {
            // Section 3.1: Main Screen Header with X-M5 indicator, library updates indicator, and quick jumps
            FujiTopDashboardBar(
                connectionState = connectionState,
                pendingUpdatesCount = pendingLibraryCheck?.newOrUpdatedEntries?.size
                    ?: userPrefs.availableLibraryUpdatesCount,
                currentTab = currentTab,
                onSelectTab = { currentTab = it },
                onSyncClick = {
                    val check = pendingLibraryCheck
                    if (check != null && check.newOrUpdatedEntries.isNotEmpty()) {
                        scope.launch {
                            isSyncingLibrary = true
                            githubSyncManager.downloadAndApplyUpdates(
                                owner = userPrefs.githubOwner,
                                repo = userPrefs.githubRepo,
                                branch = userPrefs.githubBranch,
                                entriesToDownload = check.newOrUpdatedEntries,
                                remoteLibraryVersion = check.remoteLibraryVersion,
                                remoteUpdatedAt = check.remoteUpdatedAt
                            ).onSuccess { res ->
                                preferences.updateLibrarySyncStatus(res.libraryVersion, res.updatedAt, 0)
                                pendingLibraryCheck = null
                                Toast.makeText(
                                    context,
                                    "База обновлена: +${res.downloadedRecipesCount} рецептов",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                Toast.makeText(context, "Ошибка синхронизации: ${err.message}", Toast.LENGTH_SHORT).show()
                            }
                            isSyncingLibrary = false
                        }
                    } else {
                        currentTab = MainTab.SETTINGS
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                MainTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = {
                            if (tab == MainTab.SETTINGS && (userPrefs.availableLibraryUpdatesCount > 0 || availableAppUpdate != null)) {
                                BadgedBox(
                                    badge = {
                                        Badge {
                                            Text("!")
                                        }
                                    }
                                ) {
                                    Icon(tab.icon, contentDescription = tab.title)
                                }
                            } else {
                                Icon(tab.icon, contentDescription = tab.title)
                            }
                        },
                        label = { Text(tab.title, fontSize = 11.sp) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            when (currentTab) {
                MainTab.RECIPES -> {
                    RecipeLibraryScreen(
                        recipes = allRecipes,
                        onlyUserRecipes = false,
                        onToggleFavorite = { recipe ->
                            scope.launch { repository.toggleFavorite(recipe.id) }
                        },
                        onOpenInEditor = { recipe ->
                            editorRecipe = recipe
                            currentTab = MainTab.EDITOR
                        },
                        onDuplicateRecipe = { recipe ->
                            scope.launch {
                                val copy = repository.duplicateRecipeAsUser(recipe)
                                editorRecipe = copy
                                Toast.makeText(context, "Создана копия «${copy.name}»", Toast.LENGTH_SHORT).show()
                                currentTab = MainTab.EDITOR
                            }
                        },
                        onTransferToCamera = { recipe ->
                            transferRecipe = recipe
                            currentTab = MainTab.CAMERA
                        },
                        onExportJson = { recipe ->
                            exportedJsonDialogText = repository.exportRecipeToJson(recipe)
                        }
                    )
                }

                MainTab.EDITOR -> {
                    RecipeEditorScreen(
                        initialRecipe = editorRecipe,
                        allRecipesForBaseOrCompare = allRecipes,
                        versionHistory = editorVersionHistory,
                        onSaveRecipe = { edited ->
                            scope.launch {
                                val saved = repository.saveUserRecipe(edited)
                                editorRecipe = saved
                                editorVersionHistory = repository.getVersionHistory(saved.id)
                                Toast.makeText(context, "Рецепт «${saved.name}» сохранён локально", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onTransferRecipe = { edited ->
                            transferRecipe = edited
                            currentTab = MainTab.CAMERA
                        },
                        onRestoreVersion = { ver ->
                            scope.launch {
                                repository.restoreVersion(ver).onSuccess { restored ->
                                    editorRecipe = restored
                                    editorVersionHistory = repository.getVersionHistory(restored.id)
                                    Toast.makeText(context, "Восстановлена версия v${ver.versionNumber}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onLoadBaseRecipe = { base ->
                            editorRecipe = base.copy(
                                id = "user-${System.currentTimeMillis().toString(36)}",
                                name = "${base.name} (Custom)",
                                isUserCreated = true
                            )
                        }
                    )
                }

                MainTab.MY_RECIPES -> {
                    RecipeLibraryScreen(
                        recipes = allRecipes,
                        onlyUserRecipes = true,
                        onToggleFavorite = { recipe ->
                            scope.launch { repository.toggleFavorite(recipe.id) }
                        },
                        onOpenInEditor = { recipe ->
                            editorRecipe = recipe
                            currentTab = MainTab.EDITOR
                        },
                        onDuplicateRecipe = { recipe ->
                            scope.launch {
                                val copy = repository.duplicateRecipeAsUser(recipe)
                                Toast.makeText(context, "Дубликат «${copy.name}» создан", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onTransferToCamera = { recipe ->
                            transferRecipe = recipe
                            currentTab = MainTab.CAMERA
                        },
                        onDeleteUserRecipe = { recipe ->
                            scope.launch {
                                repository.deleteUserRecipe(recipe.id)
                                Toast.makeText(context, "Рецепт удалён", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onExportJson = { recipe ->
                            exportedJsonDialogText = repository.exportRecipeToJson(recipe)
                        },
                        onImportJsonClick = {
                            importJsonInput = ""
                            showImportJsonDialog = true
                        }
                    )
                }

                MainTab.CAMERA -> {
                    CameraTransferScreen(
                        connectionState = connectionState,
                        selectedRecipeForTransfer = transferRecipe ?: editorRecipe ?: allRecipes.firstOrNull(),
                        allRecipes = allRecipes,
                        slotBackups = slotBackups,
                        transferHistory = transferHistory,
                        allowClarity = userPrefs.allowNonZeroClarityOnTransfer,
                        useSimulatedXm5 = userPrefs.useSimulatedXm5WhenNoUsb,
                        isTransferring = isTransferring,
                        lastWriteReport = lastWriteReport,
                        transferErrorMessage = transferError,
                        onSelectRecipe = { transferRecipe = it },
                        onScanUsb = { cameraManager.scanAndConnect() },
                        onRequestPermission = { cameraManager.requestUsbPermissionForAttachedCamera() },
                        onRefreshSlots = {
                            scope.launch { cameraManager.refreshSlots() }
                        },
                        onToggleSimulatedXm5 = { enabled ->
                            scope.launch { preferences.setUseSimulatedXm5(enabled) }
                        },
                        onConfirmWriteToSlot = { slotNumber, customSlotName, recipe ->
                            scope.launch {
                                isTransferring = true
                                lastWriteReport = null
                                transferError = null

                                val ready = connectionState as? CameraConnectionState.ConnectedReady
                                val beforeSlot = ready?.slots?.firstOrNull { it.slotNumber == slotNumber }

                                // 1. Save automatic backup of original slot state before overwriting (Section 9.4)
                                if (userPrefs.autoBackupSlotBeforeWrite && ready != null && beforeSlot != null) {
                                    repository.recordSlotBackup(
                                        slotNumber = slotNumber,
                                        cameraModel = "${ready.deviceInfo.manufacturer} ${ready.deviceInfo.model}",
                                        cameraSerial = ready.deviceInfo.serialNumber,
                                        slotName = beforeSlot.customName,
                                        rawProperties = beforeSlot.rawProperties,
                                        decodedSettings = beforeSlot.settings
                                    )
                                }

                                // 2. Write recipe & verify read-back
                                val writeRes = cameraManager.transferRecipeToSlot(
                                    slotNumber = slotNumber,
                                    recipe = recipe,
                                    customSlotName = customSlotName,
                                    allowClarity = userPrefs.allowNonZeroClarityOnTransfer
                                )

                                writeRes.onSuccess { report ->
                                    lastWriteReport = report
                                    val verifiedCount = report.fieldResults.count { it.matchedReadBack }
                                    repository.recordTransferHistory(
                                        slotNumber = slotNumber,
                                        recipeId = recipe.id,
                                        recipeName = recipe.name,
                                        cameraModel = ready?.deviceInfo?.model ?: "Fujifilm X-M5",
                                        success = true,
                                        verifiedReadBack = report.isFullyVerified,
                                        detailsReport = "Имя в камере: «${report.readBackSlotName}». Записано и проверено: $verifiedCount параметров, без изменений: ${report.unchangedCount}."
                                    )
                                }.onFailure { err ->
                                    transferError = err.message ?: "Неизвестная ошибка USB PTP"
                                    repository.recordTransferHistory(
                                        slotNumber = slotNumber,
                                        recipeId = recipe.id,
                                        recipeName = recipe.name,
                                        cameraModel = ready?.deviceInfo?.model ?: "Fujifilm X-M5",
                                        success = false,
                                        verifiedReadBack = false,
                                        detailsReport = "Ошибка: ${err.message}"
                                    )
                                }
                                isTransferring = false
                            }
                        },
                        onRestoreBackup = { backup ->
                            scope.launch {
                                isTransferring = true
                                val json = Json { ignoreUnknownKeys = true }
                                val rawMap = runCatching {
                                    json.decodeFromString<Map<String, Int>>(backup.rawPropertiesJson)
                                        .mapNotNull { (k, v) ->
                                            val code = k.removePrefix("0x").toIntOrNull(16)
                                            val prop = code?.let { BankProp.fromCode(it) }
                                            if (prop != null) prop to v else null
                                        }.toMap()
                                }.getOrDefault(emptyMap())

                                val (sim, settings) = if (rawMap.isNotEmpty()) {
                                    BankCodec.decodeBankProperties(rawMap)
                                } else {
                                    com.fujirecipe.manager.localstorage.model.FilmSimulation.PROVIA to
                                        runCatching { json.decodeFromString<RecipeSettings>(backup.decodedSettingsJson) }
                                            .getOrDefault(RecipeSettings())
                                }

                                cameraManager.restoreSlotFromBackup(
                                    slotNumber = backup.slotNumber,
                                    slotName = backup.slotName,
                                    simulation = sim,
                                    settings = settings
                                ).onSuccess { report ->
                                    lastWriteReport = report
                                    Toast.makeText(context, "Слот C${backup.slotNumber} восстановлен из резервной копии", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    transferError = "Ошибка восстановления слота: ${err.message}"
                                }
                                isTransferring = false
                            }
                        },
                        onDismissReport = {
                            lastWriteReport = null
                            transferError = null
                        }
                    )
                }

                MainTab.SETTINGS -> {
                    SettingsScreen(
                        userPrefs = userPrefs,
                        installedVersionName = BuildConfig.VERSION_NAME,
                        pendingLibraryCheck = pendingLibraryCheck,
                        isSyncingLibrary = isSyncingLibrary,
                        syncStatusMessage = syncStatusMessage,
                        availableAppUpdate = availableAppUpdate,
                        isCheckingAppUpdate = isCheckingAppUpdate,
                        isDownloadingApk = isDownloadingApk,
                        appUpdateStatusMessage = appUpdateStatusMessage,
                        onChangeTheme = { mode ->
                            scope.launch { preferences.setThemeMode(mode) }
                        },
                        onToggleClarity = { allow ->
                            scope.launch { preferences.setAllowNonZeroClarity(allow) }
                        },
                        onToggleAutoBackup = { enable ->
                            scope.launch { preferences.setAutoBackupSlotBeforeWrite(enable) }
                        },
                        onToggleSimulatedXm5 = { enable ->
                            scope.launch { preferences.setUseSimulatedXm5(enable) }
                        },
                        onSaveGitHubConfig = { owner, repo, branch ->
                            scope.launch {
                                preferences.setGitHubRepository(owner, repo, branch)
                                Toast.makeText(context, "Настройки GitHub сохранены", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onCheckLibraryUpdatesNow = {
                            scope.launch {
                                isSyncingLibrary = true
                                syncStatusMessage = "Проверка index.json в GitHub..."
                                githubSyncManager.checkForLibraryUpdates(
                                    owner = userPrefs.githubOwner,
                                    repo = userPrefs.githubRepo,
                                    branch = userPrefs.githubBranch,
                                    currentLocalRecipes = allRecipes
                                ).onSuccess { checkResult ->
                                    pendingLibraryCheck = checkResult
                                    preferences.setAvailableLibraryUpdates(checkResult.newOrUpdatedEntries.size)
                                    syncStatusMessage = if (checkResult.newOrUpdatedEntries.isEmpty()) {
                                        "Библиотека актуальна (версия базы v${checkResult.remoteLibraryVersion}, рецептов: ${checkResult.totalRemoteCount})"
                                    } else {
                                        "Доступно новых/обновлённых рецептов: ${checkResult.newOrUpdatedEntries.size}"
                                    }
                                }.onFailure { err ->
                                    syncStatusMessage = "Автономный режим (GitHub недоступен: ${err.message}). Доступна локальная база (${allRecipes.size} рецептов)."
                                }
                                isSyncingLibrary = false
                            }
                        },
                        onDownloadLibraryUpdates = {
                            val check = pendingLibraryCheck ?: return@SettingsScreen
                            scope.launch {
                                isSyncingLibrary = true
                                syncStatusMessage = "Загрузка рецептов и изображений..."
                                githubSyncManager.downloadAndApplyUpdates(
                                    owner = userPrefs.githubOwner,
                                    repo = userPrefs.githubRepo,
                                    branch = userPrefs.githubBranch,
                                    entriesToDownload = check.newOrUpdatedEntries,
                                    remoteLibraryVersion = check.remoteLibraryVersion,
                                    remoteUpdatedAt = check.remoteUpdatedAt
                                ).onSuccess { res ->
                                    preferences.updateLibrarySyncStatus(res.libraryVersion, res.updatedAt, 0)
                                    pendingLibraryCheck = null
                                    syncStatusMessage = "Успешно загружено рецептов: ${res.downloadedRecipesCount}, превью: ${res.downloadedPreviewsCount}"
                                }.onFailure { err ->
                                    syncStatusMessage = "Ошибка загрузки: ${err.message}"
                                }
                                isSyncingLibrary = false
                            }
                        },
                        onCheckAppUpdatesNow = {
                            scope.launch {
                                isCheckingAppUpdate = true
                                appUpdateStatusMessage = "Проверка GitHub Releases..."
                                appUpdater.checkLatestRelease(
                                    owner = userPrefs.githubOwner,
                                    repo = userPrefs.githubRepo,
                                    installedVersionName = BuildConfig.VERSION_NAME
                                ).onSuccess { info ->
                                    availableAppUpdate = info
                                    appUpdateStatusMessage = if (info.isUpdateAvailable) {
                                        "Доступна новая версия v${info.latestVersion}!"
                                    } else {
                                        "Установлена актуальная версия приложения (v${BuildConfig.VERSION_NAME})."
                                    }
                                }.onFailure { err ->
                                    appUpdateStatusMessage = "Не удалось проверить релизы GitHub (${err.message}). Приложение продолжает работу в штатном режиме."
                                }
                                isCheckingAppUpdate = false
                            }
                        },
                        onDownloadAndInstallApk = { info ->
                            scope.launch {
                                isDownloadingApk = true
                                appUpdateStatusMessage = "Загрузка APK и проверка SHA-256 и цифровой подписи..."
                                appUpdater.downloadAndVerifyApk(info).onSuccess { apkFile ->
                                    appUpdateStatusMessage = "Подпись APK подтверждена. Запуск системного установщика Android..."
                                    appUpdater.launchSystemApkInstaller(apkFile)
                                }.onFailure { err ->
                                    appUpdateStatusMessage = "Установка отклонена: ${err.message}"
                                }
                                isDownloadingApk = false
                            }
                        }
                    )
                }
            }
        }
    }

    // Export JSON Dialog (Section 8)
    if (exportedJsonDialogText != null) {
        val jsonText = exportedJsonDialogText!!
        AlertDialog(
            onDismissRequest = { exportedJsonDialogText = null },
            title = { Text("Экспорт рецепта в JSON") },
            text = {
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("FujiRecipe JSON", jsonText))
                        Toast.makeText(context, "JSON скопирован в буфер обмена", Toast.LENGTH_SHORT).show()
                        exportedJsonDialogText = null
                    }
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Копировать JSON")
                }
            },
            dismissButton = {
                TextButton(onClick = { exportedJsonDialogText = null }) {
                    Text("Закрыть")
                }
            }
        )
    }

    // Import JSON Dialog (Section 8 & Section 10 validation)
    if (showImportJsonDialog) {
        AlertDialog(
            onDismissRequest = { showImportJsonDialog = false },
            title = { Text("Импорт рецепта из JSON") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Вставьте JSON рецепта. Приложение автоматически проверит обязательные поля, типы, диапазоны и совместимость с Fujifilm X-M5:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = importJsonInput,
                        onValueChange = { importJsonInput = it },
                        placeholder = { Text("{\n  \"id\": \"...\",\n  \"name\": \"...\"\n}") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            repository.importRecipeFromJson(importJsonInput).onSuccess { imported ->
                                Toast.makeText(context, "Импортирован рецепт «${imported.name}»", Toast.LENGTH_SHORT).show()
                                showImportJsonDialog = false
                            }.onFailure { err ->
                                Toast.makeText(context, "Ошибка JSON: ${err.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                ) {
                    Text("Проверить и импортировать")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportJsonDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }
}

/**
 * Section 3.1: Main Screen Top Dashboard Bar containing:
 * - Title "FujiRecipe Manager"
 * - Connection Indicator for Fujifilm X-M5
 * - Library Updates Indicator
 * - Quick transitions to Ready Recipes, Constructor, Saved Recipes, and Camera Transfer
 */
@Composable
private fun FujiTopDashboardBar(
    connectionState: CameraConnectionState,
    pendingUpdatesCount: Int,
    currentTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    onSyncClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "FujiRecipe Manager",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Film Simulation Recipes · Fujifilm X-M5",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Library Update Indicator
                    Surface(
                        modifier = Modifier.clickable { onSyncClick() },
                        color = if (pendingUpdatesCount > 0)
                            MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.CloudDownload,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = if (pendingUpdatesCount > 0)
                                    MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (pendingUpdatesCount > 0) "+$pendingUpdatesCount новых" else "База ОК",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Fujifilm X-M5 Connection Status Indicator
                    val isReady = connectionState is CameraConnectionState.ConnectedReady
                    Surface(
                        modifier = Modifier.clickable { onSelectTab(MainTab.CAMERA) },
                        color = if (isReady) Color(0xFF2E7D32).copy(alpha = 0.18f)
                        else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (isReady) Color(0xFF4CAF50) else Color.Gray)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isReady) "X-M5 Готова" else "X-M5 USB",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isReady) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Quick Jump Pills (Section 3.1: Быстрый переход к готовым рецептам, конструктору, сохранённым рецептам, переносу на камеру)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    AssistChip(
                        onClick = { onSelectTab(MainTab.RECIPES) },
                        label = { Text("Готовые рецепты", fontSize = 11.sp) }
                    )
                }
                item {
                    AssistChip(
                        onClick = { onSelectTab(MainTab.EDITOR) },
                        label = { Text("Конструктор", fontSize = 11.sp) }
                    )
                }
                item {
                    AssistChip(
                        onClick = { onSelectTab(MainTab.MY_RECIPES) },
                        label = { Text("Сохранённые", fontSize = 11.sp) }
                    )
                }
                item {
                    AssistChip(
                        onClick = { onSelectTab(MainTab.CAMERA) },
                        label = { Text("Перенос в C1–C4", fontSize = 11.sp) }
                    )
                }
            }
        }
    }
}

/**
 * Section 11, 12, 14, 15: Settings Screen with mandatory "Проверить обновления" button,
 * manual GitHub Recipe Library sync, theme switcher (Dark/Light/System), Clarity safety toggle, and backup controls.
 */
@Composable
fun SettingsScreen(
    userPrefs: UserSettingsState,
    installedVersionName: String,
    pendingLibraryCheck: LibraryUpdateCheckResult?,
    isSyncingLibrary: Boolean,
    syncStatusMessage: String?,
    availableAppUpdate: AppUpdateInfo?,
    isCheckingAppUpdate: Boolean,
    isDownloadingApk: Boolean,
    appUpdateStatusMessage: String?,
    onChangeTheme: (String) -> Unit,
    onToggleClarity: (Boolean) -> Unit,
    onToggleAutoBackup: (Boolean) -> Unit,
    onToggleSimulatedXm5: (Boolean) -> Unit,
    onSaveGitHubConfig: (String, String, String) -> Unit,
    onCheckLibraryUpdatesNow: () -> Unit,
    onDownloadLibraryUpdates: () -> Unit,
    onCheckAppUpdatesNow: () -> Unit,
    onDownloadAndInstallApk: (AppUpdateInfo) -> Unit
) {
    var ownerInput by remember(userPrefs.githubOwner) { mutableStateOf(userPrefs.githubOwner) }
    var repoInput by remember(userPrefs.githubRepo) { mutableStateOf(userPrefs.githubRepo) }
    var branchInput by remember(userPrefs.githubBranch) { mutableStateOf(userPrefs.githubBranch) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. App Update via GitHub Releases (Section 12 — Mandatory "Проверить обновления" button)
        item {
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.SystemUpdate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "ОБНОВЛЕНИЕ ПРИЛОЖЕНИЯ (GITHUB RELEASES)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Текущая версия: v$installedVersionName · Проверка SHA-256 и цифровой подписи APK",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = onCheckAppUpdatesNow,
                        enabled = !isCheckingAppUpdate && !isDownloadingApk,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isCheckingAppUpdate) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Проверить обновления", fontWeight = FontWeight.Bold)
                    }

                    if (appUpdateStatusMessage != null) {
                        Text(
                            text = appUpdateStatusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (availableAppUpdate != null && availableAppUpdate.isUpdateAvailable) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Доступен релиз: ${availableAppUpdate.releaseTitle} (v${availableAppUpdate.latestVersion})",
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Список изменений:\n${availableAppUpdate.changelog}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Button(
                                    onClick = { onDownloadAndInstallApk(availableAppUpdate) },
                                    enabled = !isDownloadingApk,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (isDownloadingApk) "Проверка подписи и загрузка..." else "Скачать и установить APK")
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Independent Recipe Database Update via GitHub (Section 11.1)
        item {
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
                    Text(
                        text = "НЕЗАВИСИМОЕ ОБНОВЛЕНИЕ БАЗЫ РЕЦЕПТОВ (GITHUB)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Локальная версия базы: v${userPrefs.syncedLibraryVersion} (обновлено: ${userPrefs.lastSyncDate}). Личные рецепты никогда не удаляются при синхронизации.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onCheckLibraryUpdatesNow,
                            enabled = !isSyncingLibrary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Проверить базу рецептов")
                        }
                        if (pendingLibraryCheck != null && pendingLibraryCheck.newOrUpdatedEntries.isNotEmpty()) {
                            Button(
                                onClick = onDownloadLibraryUpdates,
                                enabled = !isSyncingLibrary,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Загрузить (${pendingLibraryCheck.newOrUpdatedEntries.size})")
                            }
                        }
                    }

                    if (syncStatusMessage != null) {
                        Text(
                            text = syncStatusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 3. Visual Theme & Interface (Section 4)
        item {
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
                    Text(
                        text = "ТЕМА ОФОРМЛЕНИЯ (SAMSUNG GALAXY S26 ULTRA)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "DARK" to "Тёмная (Графит)",
                            "LIGHT" to "Светлая",
                            "SYSTEM" to "Системная"
                        ).forEach { (id, title) ->
                            FilterChip(
                                selected = userPrefs.themeMode == id,
                                onClick = { onChangeTheme(id) },
                                label = { Text(title) }
                            )
                        }
                    }
                }
            }
        }

        // 4. Camera Transfer Safety Settings (Section 9.4)
        item {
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
                    Text(
                        text = "ЗАЩИТА ПРИ ЗАПИСИ НА FUJIFILM X-M5",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Резервная копия слота C1–C4 перед записью", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Автоматически сохраняет исходные настройки слота для отката в 1 клик",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = userPrefs.autoBackupSlotBeforeWrite,
                            onCheckedChange = onToggleAutoBackup
                        )
                    }

                    Divider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Передавать ненулевой Clarity (0xD1A2)", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Если выключено — в камеру записывается Clarity = 0 для съёмки без паузы «Storing»",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = userPrefs.allowNonZeroClarityOnTransfer,
                            onCheckedChange = onToggleClarity
                        )
                    }

                    Divider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Симулятор Fujifilm X-M5 при отсутствии USB", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Включает аппаратно-точный эмулятор PTP (fw 1.30, 4 слота C1–C4)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = userPrefs.useSimulatedXm5WhenNoUsb,
                            onCheckedChange = onToggleSimulatedXm5
                        )
                    }
                }
            }
        }

        // 5. GitHub Repository Configuration (Section 11)
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "РЕПОЗИТОРИЙ GITHUB (PUBLIC READ-ONLY HTTPS)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = ownerInput,
                        onValueChange = { ownerInput = it },
                        label = { Text("Владелец / Организация GitHub") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = repoInput,
                        onValueChange = { repoInput = it },
                        label = { Text("Имя репозитория (fuji-recipe-manager)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = branchInput,
                        onValueChange = { branchInput = it },
                        label = { Text("Ветка (main)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { onSaveGitHubConfig(ownerInput, repoInput, branchInput) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Сохранить адрес репозитория")
                    }
                }
            }
        }
    }
}
