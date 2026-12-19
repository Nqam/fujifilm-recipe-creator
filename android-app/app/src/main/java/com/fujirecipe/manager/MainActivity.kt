package com.fujirecipe.manager

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import com.fujirecipe.manager.localstorage.model.RecipeCategory
import com.fujirecipe.manager.localstorage.model.RecipeSettings
import com.fujirecipe.manager.localstorage.prefs.AppPreferences
import com.fujirecipe.manager.localstorage.prefs.UserSettingsState
import com.fujirecipe.manager.localstorage.repository.RecipeRepository
import com.fujirecipe.manager.recipeeditor.RecipeEditorScreen
import com.fujirecipe.manager.recipelibrary.RecipeLibraryScreen
import com.fujirecipe.manager.recipelibrary.RecipeLibraryUiState
import com.fujirecipe.manager.recipepreview.PreviewBitmapLoader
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
        enableEdgeToEdge()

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
            val deletedRecipes by repository.deletedRecipesFlow.collectAsState(initial = emptyList())
            val slotBackups by repository.slotBackupsFlow.collectAsState(initial = emptyList())
            val transferHistory by repository.transferHistoryFlow.collectAsState(initial = emptyList())
            val connectionState by cameraManager.connectionState.collectAsState()

            LaunchedEffect(userPrefs.useSimulatedXm5WhenNoUsb) {
                cameraManager.setSimulatedFallback(userPrefs.useSimulatedXm5WhenNoUsb)
            }

            val effectiveThemeMode = remember(userPrefs.themeMode) { mutableStateOf(userPrefs.themeMode) }

            FujiRecipeTheme(themeMode = effectiveThemeMode.value) {
                FujiRecipeManagerApp(
                    userPrefs = userPrefs.copy(themeMode = effectiveThemeMode.value),
                    onThemeSelectedImmediate = { newMode ->
                        effectiveThemeMode.value = newMode
                        lifecycleScope.launch { preferences.setThemeMode(newMode) }
                    },
                    allRecipes = allRecipes,
                    deletedRecipes = deletedRecipes,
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED && ::cameraManager.isInitialized) {
            cameraManager.scanAndConnect()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::cameraManager.isInitialized) {
            cameraManager.close()
        }
    }
}

@Composable
fun FujiRecipeManagerApp(
    userPrefs: UserSettingsState,
    onThemeSelectedImmediate: (String) -> Unit,
    allRecipes: List<Recipe>,
    deletedRecipes: List<Pair<Recipe, Long>>,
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
    val recipesTabState = remember { RecipeLibraryUiState() }
    val myRecipesTabState = remember { RecipeLibraryUiState() }
    var sessionCustomPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var lastBackPressMs by remember { mutableStateOf(0L) }

    // Prevent accidental swipe-back exit inside the app
    BackHandler(enabled = true) {
        if (currentTab != MainTab.RECIPES) {
            currentTab = MainTab.RECIPES
        } else {
            val now = System.currentTimeMillis()
            if (now - lastBackPressMs < 1500L) {
                (context as? android.app.Activity)?.finish()
            } else {
                lastBackPressMs = now
                Toast.makeText(context, "Свайпните ещё раз для выхода", Toast.LENGTH_SHORT).show()
            }
        }
    }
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
    var apkDownloadProgress by remember { mutableStateOf(0) }
    var appUpdateStatusMessage by remember { mutableStateOf<String?>(null) }
    var shutterCountStatusMessage by remember { mutableStateOf<String?>(null) }

    // Automatic startup non-blocking check: only runs when internet is available
    LaunchedEffect(Unit) {
        if (!isInternetAvailable(context)) {
            return@LaunchedEffect
        }

        // Check GitHub Releases for APK update
        appUpdater.checkLatestRelease(
            owner = userPrefs.githubOwner,
            repo = userPrefs.githubRepo,
            installedVersionName = BuildConfig.VERSION_NAME,
            branch = userPrefs.githubBranch
        ).onSuccess { updateInfo ->
            if (updateInfo.isUpdateAvailable) {
                availableAppUpdate = updateInfo
            }
        }

        githubSyncManager.checkForLibraryUpdates(
            owner = userPrefs.githubOwner,
            repo = userPrefs.githubRepo,
            branch = userPrefs.githubBranch
        ).onSuccess { checkResult ->
            if (checkResult.newOrUpdatedEntries.isNotEmpty()) {
                githubSyncManager.downloadAndApplyUpdates(
                    owner = userPrefs.githubOwner,
                    repo = userPrefs.githubRepo,
                    branch = userPrefs.githubBranch,
                    entriesToDownload = checkResult.newOrUpdatedEntries,
                    remoteLibraryVersion = checkResult.remoteLibraryVersion,
                    remoteUpdatedAt = checkResult.remoteUpdatedAt
                ).onSuccess { res ->
                    preferences.updateLibrarySyncStatus(res.libraryVersion, res.updatedAt, 0)
                    pendingLibraryCheck = null
                    if (res.downloadedRecipesCount > 0) {
                        Toast.makeText(
                            context,
                            "Добавлены новые рецепты с GitHub: +${res.downloadedRecipesCount}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }.onFailure {
                    pendingLibraryCheck = checkResult
                    preferences.setAvailableLibraryUpdates(checkResult.newOrUpdatedEntries.size)
                }
            } else {
                pendingLibraryCheck = null
                preferences.updateLibrarySyncStatus(
                    checkResult.remoteLibraryVersion,
                    checkResult.remoteUpdatedAt,
                    0
                )
            }
        }
    }

    LaunchedEffect(editorRecipe?.id) {
        val id = editorRecipe?.id
        editorVersionHistory = if (id != null) repository.getVersionHistory(id) else emptyList()
    }

    val shutterFileLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val count = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            com.fujirecipe.manager.cameraprotocol.FujiMakerNotesParser
                                .parseImageCountFromStream(stream)
                        }
                    }.getOrNull()
                }
                if (count != null && count > 0) {
                    preferences.updateShutterCount(count, System.currentTimeMillis())
                    shutterCountStatusMessage = null
                    Toast.makeText(context, "Количество снимков: $count", Toast.LENGTH_SHORT).show()
                } else {
                    shutterCountStatusMessage = "Не найден параметр ImageCount. Выберите оригинальный JPEG или RAF с камеры Fujifilm."
                }
            }
        }
    }

    LaunchedEffect(connectionState) {
        val isRealCameraConnected = when (connectionState) {
            is CameraConnectionState.ConnectedReady -> !connectionState.isSimulated
            is CameraConnectionState.WrongUsbMode -> true
            else -> false
        }
        if (isRealCameraConnected) {
            val usbCount = cameraManager.queryShutterCountOverUsb()
            val resolvedCount = usbCount ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                findLatestFujiImageCountFromMediaStore(context)
            }
            if (resolvedCount != null && resolvedCount > 0) {
                preferences.updateShutterCount(resolvedCount, System.currentTimeMillis())
            }
        }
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
                            if (tab == MainTab.SETTINGS && availableAppUpdate?.isUpdateAvailable == true) {
                                BadgedBox(badge = { Badge() }) {
                                    Icon(tab.icon, contentDescription = tab.title)
                                }
                            } else {
                                Icon(tab.icon, contentDescription = tab.title)
                            }
                        },
                        label = {
                            Text(
                                text = tab.title,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .background(MaterialTheme.colorScheme.background)
        ) {
            when (currentTab) {
                MainTab.RECIPES -> {
                    RecipeLibraryScreen(
                        recipes = allRecipes,
                        onlyUserRecipes = false,
                        uiState = recipesTabState,
                        customPhotoUri = sessionCustomPhotoUri,
                        splitPreviewInLibrary = userPrefs.splitPreviewInLibrary,
                        onCustomPhotoSelected = { sessionCustomPhotoUri = it },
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
                        customPhotoUri = sessionCustomPhotoUri,
                        onCustomPhotoSelected = { sessionCustomPhotoUri = it },
                        onSaveRecipe = { edited ->
                            scope.launch {
                                val saved = repository.saveUserRecipe(edited)
                                editorRecipe = saved
                                editorVersionHistory = repository.getVersionHistory(saved.id)
                                Toast.makeText(context, "Рецепт «${saved.name}» сохранён локально", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onTransferRecipe = { edited ->
                            scope.launch {
                                val saved = repository.saveUserRecipe(edited)
                                editorRecipe = saved
                                editorVersionHistory = repository.getVersionHistory(saved.id)
                                transferRecipe = saved
                                currentTab = MainTab.CAMERA
                            }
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
                        uiState = myRecipesTabState,
                        deletedRecipes = deletedRecipes,
                        customPhotoUri = sessionCustomPhotoUri,
                        splitPreviewInLibrary = userPrefs.splitPreviewInLibrary,
                        onCustomPhotoSelected = { sessionCustomPhotoUri = it },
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
                                Toast.makeText(context, "Рецепт перемещён в корзину", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onRestoreDeletedRecipe = { recipe ->
                            scope.launch {
                                repository.restoreDeletedRecipe(recipe.id).onSuccess {
                                    Toast.makeText(context, "Рецепт «${it.name}» восстановлен", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onPermanentlyDeleteRecipe = { recipe ->
                            scope.launch {
                                repository.permanentlyDeleteFromTrash(recipe.id)
                                Toast.makeText(context, "Рецепт удалён навсегда", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onExportJson = { recipe ->
                            exportedJsonDialogText = repository.exportRecipeToJson(recipe)
                        },
                        onImportJsonClick = {
                            importJsonInput = ""
                            showImportJsonDialog = true
                        },
                        onImportQrRecipe = { recipe ->
                            scope.launch {
                                val saved = repository.saveUserRecipe(recipe, "Импорт из QR")
                                Toast.makeText(context, "Рецепт «${saved.name}» импортирован из QR", Toast.LENGTH_SHORT).show()
                            }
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
                        detailedSlotsMode = userPrefs.detailedCameraSlotsPreview,
                        customPhotoUri = sessionCustomPhotoUri,
                        shutterCount = userPrefs.lastShutterCount,
                        shutterCountUpdatedAt = userPrefs.lastShutterCountUpdatedAt,
                        shutterCountStatusMessage = shutterCountStatusMessage,
                        onRefreshShutterCountOverUsb = {
                            scope.launch {
                                val usbCount = cameraManager.queryShutterCountOverUsb()
                                if (usbCount != null && usbCount > 0) {
                                    preferences.updateShutterCount(usbCount, System.currentTimeMillis())
                                    shutterCountStatusMessage = null
                                } else {
                                    val mediaCount = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        findLatestFujiImageCountFromMediaStore(context)
                                    }
                                    if (mediaCount != null && mediaCount > 0) {
                                        preferences.updateShutterCount(mediaCount, System.currentTimeMillis())
                                        shutterCountStatusMessage = null
                                    } else {
                                        shutterCountStatusMessage = "Fujifilm X-M5 в режиме USB RAW CONV. не передаёт счётчик затвора по PTP. Загрузите оригинальный JPEG или RAF через кнопку «Из JPEG/RAF»."
                                    }
                                }
                            }
                        },
                        onPickOriginalFileForShutterCount = {
                            shutterFileLauncher.launch(arrayOf("image/jpeg", "application/octet-stream", "*/*"))
                        },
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

                                // 1. Write recipe & verify read-back
                                val writeRes = cameraManager.transferRecipeToSlot(
                                    slotNumber = slotNumber,
                                    recipe = recipe,
                                    customSlotName = customSlotName,
                                    allowClarity = userPrefs.allowNonZeroClarityOnTransfer
                                )

                                writeRes.onSuccess { report ->
                                    if (userPrefs.autoBackupSlotBeforeWrite && ready != null) {
                                        val before = report.beforeState
                                        repository.recordSlotBackup(
                                            slotNumber = slotNumber,
                                            cameraModel = "${ready.deviceInfo.manufacturer} ${ready.deviceInfo.model}",
                                            cameraSerial = ready.deviceInfo.serialNumber,
                                            slotName = before.customName,
                                            rawProperties = before.rawProperties,
                                            decodedSettings = before.settings
                                        )
                                    }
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
                                lastWriteReport = null
                                transferError = null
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
                                    repository.recordTransferHistory(
                                        slotNumber = backup.slotNumber,
                                        recipeId = "backup-${backup.backupId}",
                                        recipeName = "Восстановление: ${backup.slotName}",
                                        cameraModel = backup.cameraModel,
                                        success = true,
                                        verifiedReadBack = report.isFullyVerified,
                                        detailsReport = "Слот C${backup.slotNumber} восстановлен из резервной копии."
                                    )
                                    Toast.makeText(context, "Слот C${backup.slotNumber} восстановлен из резервной копии", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    transferError = "Ошибка восстановления слота: ${err.message}"
                                    repository.recordTransferHistory(
                                        slotNumber = backup.slotNumber,
                                        recipeId = "backup-${backup.backupId}",
                                        recipeName = "Восстановление: ${backup.slotName}",
                                        cameraModel = backup.cameraModel,
                                        success = false,
                                        verifiedReadBack = false,
                                        detailsReport = "Ошибка восстановления: ${err.message}"
                                    )
                                }
                                isTransferring = false
                            }
                        },
                        onCopySlotToEditor = { slotState ->
                            val slotTitle = slotState.customName.ifBlank { "Слот C${slotState.slotNumber}" }
                            editorRecipe = Recipe(
                                id = "user-cam-c${slotState.slotNumber}-${System.currentTimeMillis().toString(36)}",
                                name = slotTitle,
                                description = "Скопировано из слота C${slotState.slotNumber} камеры Fujifilm",
                                category = "universal",
                                simulation = slotState.simulation.name,
                                settings = slotState.settings,
                                preview = "assets/recipe-previews/universal-01.jpg",
                                isUserCreated = true
                            )
                            editorVersionHistory = emptyList()
                            currentTab = MainTab.EDITOR
                            Toast.makeText(context, "Рецепт из C${slotState.slotNumber} открыт в Конструкторе", Toast.LENGTH_SHORT).show()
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
                        allRecipes = allRecipes,
                        installedVersionName = BuildConfig.VERSION_NAME,
                        pendingLibraryCheck = pendingLibraryCheck,
                        isSyncingLibrary = isSyncingLibrary,
                        syncStatusMessage = syncStatusMessage,
                        availableAppUpdate = availableAppUpdate,
                        isCheckingAppUpdate = isCheckingAppUpdate,
                        isDownloadingApk = isDownloadingApk,
                        apkDownloadProgress = apkDownloadProgress,
                        appUpdateStatusMessage = appUpdateStatusMessage,
                        onChangeTheme = { mode ->
                            onThemeSelectedImmediate(mode)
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
                        onToggleDetailedCameraSlots = { enabled ->
                            scope.launch { preferences.setDetailedCameraSlotsPreview(enabled) }
                        },
                        onToggleSplitPreviewInLibrary = { enabled ->
                            scope.launch { preferences.setSplitPreviewInLibrary(enabled) }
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
                                    installedVersionName = BuildConfig.VERSION_NAME,
                                    branch = userPrefs.githubBranch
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
                                if (!appUpdater.canRequestPackageInstalls()) {
                                    appUpdateStatusMessage = "Разрешите установку приложений из этого источника и нажмите кнопку снова."
                                    appUpdater.openInstallPermissionSettings()
                                    return@launch
                                }
                                isDownloadingApk = true
                                apkDownloadProgress = 0
                                appUpdateStatusMessage = "Подготовка к загрузке APK..."
                                try {
                                    appUpdater.downloadAndVerifyApk(
                                        updateInfo = info,
                                        onStatus = { status -> appUpdateStatusMessage = status },
                                        onProgress = { pct -> apkDownloadProgress = pct }
                                    ).onSuccess { apkFile ->
                                        appUpdateStatusMessage = "Подпись подтверждена. Запуск установщика..."
                                        appUpdater.launchSystemApkInstaller(apkFile)
                                    }.onFailure { err ->
                                    appUpdateStatusMessage = "Ошибка обновления: ${err.message}"
                                    }
                                } catch (t: Throwable) {
                                    appUpdateStatusMessage = "Ошибка обновления: ${t.message}"
                                } finally {
                                    isDownloadingApk = false
                                }
                            }
                        },
                        onClearCacheAndHistory = {
                            scope.launch {
                                PreviewBitmapLoader.clearCache()
                                repository.clearBackupsAndHistory()
                                Toast.makeText(context, "Кэш, резервные копии и история очищены", Toast.LENGTH_SHORT).show()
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
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Fujifilm Recipe Creator",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val ready = connectionState as? CameraConnectionState.ConnectedReady
                val isReady = ready != null
                val shortModel = ready?.deviceInfo?.model
                    ?.replace("FUJIFILM", "", ignoreCase = true)
                    ?.replace("DIGITAL CAMERA", "", ignoreCase = true)
                    ?.trim()
                    ?.split(Regex("\\s+"))
                    ?.firstOrNull { it.isNotBlank() }
                    ?: "X-M5"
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
                            text = if (isReady) "$shortModel подключена" else "Камера",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isReady) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * Section 11, 12, 14, 15: Settings Screen with mandatory "Проверить обновления" button,
 * manual GitHub Recipe Library sync, theme switcher (Dark/Light/System), Clarity safety toggle, and backup controls.
 */
private enum class SettingsSection(
    val title: String,
    val icon: ImageVector
) {
    APP_UPDATE("Обновление приложения", Icons.Default.SystemUpdate),
    LIBRARY_SYNC("База рецептов", Icons.Default.CloudDownload),
    THEME("Оформление", Icons.Default.Palette),
    CAMERA_SAFETY("Безопасность и камера X-M5", Icons.Default.Security),
    GITHUB_REPO("Репозиторий GitHub", Icons.Default.Storage)
}

@Composable
fun SettingsScreen(
    userPrefs: UserSettingsState,
    allRecipes: List<Recipe>,
    installedVersionName: String,
    pendingLibraryCheck: LibraryUpdateCheckResult?,
    isSyncingLibrary: Boolean,
    syncStatusMessage: String?,
    availableAppUpdate: AppUpdateInfo?,
    isCheckingAppUpdate: Boolean,
    isDownloadingApk: Boolean,
    apkDownloadProgress: Int,
    appUpdateStatusMessage: String?,
    onChangeTheme: (String) -> Unit,
    onToggleClarity: (Boolean) -> Unit,
    onToggleAutoBackup: (Boolean) -> Unit,
    onToggleSimulatedXm5: (Boolean) -> Unit,
    onToggleDetailedCameraSlots: (Boolean) -> Unit,
    onToggleSplitPreviewInLibrary: (Boolean) -> Unit,
    onSaveGitHubConfig: (String, String, String) -> Unit,
    onCheckLibraryUpdatesNow: () -> Unit,
    onDownloadLibraryUpdates: () -> Unit,
    onCheckAppUpdatesNow: () -> Unit,
    onDownloadAndInstallApk: (AppUpdateInfo) -> Unit,
    onClearCacheAndHistory: () -> Unit
) {
    var activeSection by remember { mutableStateOf<SettingsSection?>(null) }
    var showConfirmClearCache by remember { mutableStateOf(false) }
    BackHandler(enabled = activeSection != null) {
        activeSection = null
    }
    var ownerInput by remember(userPrefs.githubOwner) { mutableStateOf(userPrefs.githubOwner) }
    var repoInput by remember(userPrefs.githubRepo) { mutableStateOf(userPrefs.githubRepo) }
    var branchInput by remember(userPrefs.githubBranch) { mutableStateOf(userPrefs.githubBranch) }

    val section = activeSection
    if (section == null) {
        // Collapsed subsections list (Requirement 8)
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(
                    text = "Настройки",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            item {
                val subtitle = if (availableAppUpdate?.isUpdateAvailable == true)
                    "Доступна версия v${availableAppUpdate.latestVersion}"
                else "Версия v$installedVersionName"
                SettingsSectionRow(
                    section = SettingsSection.APP_UPDATE,
                    subtitle = subtitle,
                    hasBadge = availableAppUpdate?.isUpdateAvailable == true,
                    onClick = { activeSection = SettingsSection.APP_UPDATE }
                )
            }

            item {
                val pending = pendingLibraryCheck?.newOrUpdatedEntries?.size ?: 0
                val subtitle = if (pending > 0) "Доступно обновлений: $pending" else "Версия базы ${userPrefs.syncedLibraryVersion} (${userPrefs.lastSyncDate})"
                SettingsSectionRow(
                    section = SettingsSection.LIBRARY_SYNC,
                    subtitle = subtitle,
                    hasBadge = pending > 0,
                    onClick = { activeSection = SettingsSection.LIBRARY_SYNC }
                )
            }

            item {
                val themeLabel = when (userPrefs.themeMode) {
                    "LIGHT" -> "Светлая тема"
                    "SYSTEM" -> "Как в системе"
                    else -> "Тёмная тема"
                }
                SettingsSectionRow(
                    section = SettingsSection.THEME,
                    subtitle = themeLabel,
                    hasBadge = false,
                    onClick = { activeSection = SettingsSection.THEME }
                )
            }

            item {
                val simNote = if (userPrefs.useSimulatedXm5WhenNoUsb) "Симулятор включён" else "Резервная копия и защита"
                SettingsSectionRow(
                    section = SettingsSection.CAMERA_SAFETY,
                    subtitle = simNote,
                    hasBadge = false,
                    onClick = { activeSection = SettingsSection.CAMERA_SAFETY }
                )
            }

            item {
                SettingsSectionRow(
                    section = SettingsSection.GITHUB_REPO,
                    subtitle = "${userPrefs.githubOwner}/${userPrefs.githubRepo} (${userPrefs.githubBranch})",
                    hasBadge = false,
                    onClick = { activeSection = SettingsSection.GITHUB_REPO }
                )
            }
        }
        return
    }

    // Drill-down detail screen for the selected Settings subsection
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { activeSection = null }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Настройки")
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        when (section) {
            SettingsSection.APP_UPDATE -> {
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Установленная версия: v$installedVersionName",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "При обновлении проверяется контрольная сумма SHA-256 и цифровая подпись пакета.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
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
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Доступна версия ${availableAppUpdate.latestVersion}",
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = availableAppUpdate.changelog,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Button(
                                            onClick = { onDownloadAndInstallApk(availableAppUpdate) },
                                            enabled = !isDownloadingApk,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(if (isDownloadingApk) "Загрузка: $apkDownloadProgress%..." else "Скачать и установить")
                                        }
                                        if (isDownloadingApk) {
                                            androidx.compose.material3.LinearProgressIndicator(
                                                progress = { apkDownloadProgress / 100f },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SettingsSection.LIBRARY_SYNC -> {
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Локальная база: версия ${userPrefs.syncedLibraryVersion} (${userPrefs.lastSyncDate})",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Новые рецепты загружаются без переустановки приложения. Личные рецепты не затрагиваются.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onCheckLibraryUpdatesNow,
                                enabled = !isSyncingLibrary,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Проверить новые рецепты")
                            }
                            if (pendingLibraryCheck != null && pendingLibraryCheck.newOrUpdatedEntries.isNotEmpty()) {
                                Button(
                                    onClick = onDownloadLibraryUpdates,
                                    enabled = !isSyncingLibrary,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Загрузить (${pendingLibraryCheck.newOrUpdatedEntries.size})")
                                }
                            }
                            if (syncStatusMessage != null) {
                                Text(
                                    text = syncStatusMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            HorizontalDivider()
                            val builtInCount = remember(allRecipes) { allRecipes.count { !it.isUserCreated } }
                            val userCount = allRecipes.size - builtInCount
                            Text(
                                text = if (userCount > 0) {
                                    "Рецепты по категориям (в базе: $builtInCount, моих: $userCount)"
                                } else {
                                    "Рецепты по категориям (всего: $builtInCount)"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            val categoryCounts = remember(allRecipes) {
                                RecipeCategory.entries.map { cat ->
                                    cat.titleRu to allRecipes.count { it.categoryEnum == cat }
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                categoryCounts.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        pair.forEach { (title, count) ->
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = title,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = count.toString(),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        if (pair.size == 1) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SettingsSection.THEME -> {
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "DARK" to "Тёмная (Графит)",
                                "LIGHT" to "Светлая",
                                "SYSTEM" to "Системная"
                            ).forEach { (id, title) ->
                                FilterChip(
                                    selected = userPrefs.themeMode == id,
                                    onClick = { onChangeTheme(id) },
                                    label = { Text(title) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("До/После в превью", fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Разделять обложки и карусель в библиотеке пополам на оригинал и рецепт",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = userPrefs.splitPreviewInLibrary,
                                onCheckedChange = onToggleSplitPreviewInLibrary
                            )
                        }
                    }
                }
            }

            SettingsSection.CAMERA_SAFETY -> {
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Резервная копия слота перед записью", fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "Сохраняет исходный слот C1–C4 для отката",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(checked = userPrefs.autoBackupSlotBeforeWrite, onCheckedChange = onToggleAutoBackup)
                            }
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Передавать ненулевую чёткость (Clarity)", fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "Если выключено — в камеру пишется 0 без паузы сохранения кадра",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(checked = userPrefs.allowNonZeroClarityOnTransfer, onCheckedChange = onToggleClarity)
                            }
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Симулятор Fujifilm X-M5 без кабеля", fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "Для проверки переноса в слоты C1–C4 без подключения камеры",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(checked = userPrefs.useSimulatedXm5WhenNoUsb, onCheckedChange = onToggleSimulatedXm5)
                            }
                            HorizontalDivider()
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Отображение слотов C1–C4 в разделе «Камера»", fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Компактный список или 4 карточки с живым превью установленных рецептов",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = !userPrefs.detailedCameraSlotsPreview,
                                        onClick = { onToggleDetailedCameraSlots(false) },
                                        label = { Text("Компактный") }
                                    )
                                    FilterChip(
                                        selected = userPrefs.detailedCameraSlotsPreview,
                                        onClick = { onToggleDetailedCameraSlots(true) },
                                        label = { Text("Подробный с превью") }
                                    )
                                }
                            }
                            HorizontalDivider()
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Сброс кэша, резервных копий и истории", fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Удаляет кэш предпросмотра, все резервные копии слотов C1–C4 и историю операций записи.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = { showConfirmClearCache = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Сбросить кэш, копии и историю", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }

            SettingsSection.GITHUB_REPO -> {
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = ownerInput,
                                onValueChange = { ownerInput = it },
                                label = { Text("Владелец GitHub") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = repoInput,
                                onValueChange = { repoInput = it },
                                label = { Text("Репозиторий") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = branchInput,
                                onValueChange = { branchInput = it },
                                label = { Text("Ветка") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { onSaveGitHubConfig(ownerInput, repoInput, branchInput) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Сохранить")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConfirmClearCache) {
        AlertDialog(
            onDismissRequest = { showConfirmClearCache = false },
            title = { Text("Сбросить кэш и историю?") },
            text = {
                Text("Будут удалены кэш изображений предпросмотра, все резервные копии слотов C1–C4 и история операций записи. Рецепты сохранятся.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmClearCache = false
                        onClearCacheAndHistory()
                    }
                ) {
                    Text("Очистить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmClearCache = false }) {
                    Text("Отмена")
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionRow(
    section: SettingsSection,
    subtitle: String,
    hasBadge: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = section.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hasBadge) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (hasBadge) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
                Spacer(Modifier.width(6.dp))
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun findLatestFujiImageCountFromMediaStore(context: android.content.Context): Int? {
    return runCatching {
        val projection = arrayOf(
            android.provider.MediaStore.Images.Media._ID,
            android.provider.MediaStore.Images.Media.DISPLAY_NAME
        )
        val sortOrder = "${android.provider.MediaStore.Images.Media.DATE_MODIFIED} DESC"
        context.contentResolver.query(
            android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            sortOrder
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(android.provider.MediaStore.Images.Media._ID)
            var checked = 0
            while (cursor.moveToNext() && checked < 15) {
                checked++
                val id = cursor.getLong(idCol)
                val uri = android.content.ContentUris.withAppendedId(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    id
                )
                val count = context.contentResolver.openInputStream(uri)?.use { stream ->
                    com.fujirecipe.manager.cameraprotocol.FujiMakerNotesParser.parseImageCountFromStream(stream)
                }
                if (count != null && count > 0) return@runCatching count
            }
        }
        null
    }.getOrNull()
}

private fun isInternetAvailable(context: android.content.Context): Boolean {
    val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
