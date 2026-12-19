package com.fujirecipe.manager.recipelibrary

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fujirecipe.manager.localstorage.model.FilmSimulation
import com.fujirecipe.manager.localstorage.model.Recipe
import com.fujirecipe.manager.localstorage.model.RecipeCategory
import com.fujirecipe.manager.recipepreview.FujiGlShaderView
import com.fujirecipe.manager.recipepreview.PhotoToRecipeAnalyzer
import com.fujirecipe.manager.recipepreview.PreviewBitmapLoader
import com.fujirecipe.manager.recipepreview.TestSceneType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LibrarySortOrder(val label: String) {
    POPULARITY("Популярные"),
    DATE_NEWEST("Новые"),
    NAME("По алфавиту")
}

class RecipeLibraryUiState {
    var searchQuery by mutableStateOf("")
    var selectedCategory by mutableStateOf<RecipeCategory?>(null)
    var selectedSimulation by mutableStateOf<FilmSimulation?>(null)
    var selectedColorTemp by mutableStateOf<String?>(null)
    var selectedStyle by mutableStateOf<String?>(null)
    var onlyFavoritesFilter by mutableStateOf(false)
    var showTrash by mutableStateOf(false)
    var sortOrder by mutableStateOf(LibrarySortOrder.POPULARITY)
    var showAdvancedFilters by mutableStateOf(false)
    var detailedRecipeId by mutableStateOf<String?>(null)
    val listState = LazyListState()
    val categoryStripState = LazyListState()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeLibraryScreen(
    recipes: List<Recipe>,
    onlyUserRecipes: Boolean = false,
    uiState: RecipeLibraryUiState = remember { RecipeLibraryUiState() },
    deletedRecipes: List<Pair<Recipe, Long>> = emptyList(),
    customPhotoUri: Uri? = null,
    splitPreviewInLibrary: Boolean = true,
    onCustomPhotoSelected: ((Uri?) -> Unit)? = null,
    onToggleFavorite: (Recipe) -> Unit,
    onOpenInEditor: (Recipe) -> Unit,
    onDuplicateRecipe: (Recipe) -> Unit,
    onTransferToCamera: (Recipe) -> Unit,
    onDeleteUserRecipe: ((Recipe) -> Unit)? = null,
    onRestoreDeletedRecipe: ((Recipe) -> Unit)? = null,
    onPermanentlyDeleteRecipe: ((Recipe) -> Unit)? = null,
    onExportJson: ((Recipe) -> Unit)? = null,
    onImportJsonClick: (() -> Unit)? = null,
    onImportQrRecipe: ((Recipe) -> Unit)? = null
) {

    var recipePendingDelete by remember { mutableStateOf<Recipe?>(null) }
    var showPhotoMenu by remember { mutableStateOf(false) }
    var qrExportRecipe by remember { mutableStateOf<Recipe?>(null) }
    var showQrImportDialog by remember { mutableStateOf(false) }

    val listContext = LocalContext.current
    val libraryScope = rememberCoroutineScope()
    var customThumbBitmap by remember(customPhotoUri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(customPhotoUri) {
        customThumbBitmap = if (customPhotoUri != null) {
            withContext(Dispatchers.IO) {
                PreviewBitmapLoader.loadBitmapFromUri(listContext, customPhotoUri, maxDimension = 360)
            }
        } else null
    }

    val photoToRecipeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            libraryScope.launch {
                val res = PhotoToRecipeAnalyzer.analyzeUri(listContext, uri)
                if (res != null) {
                    onOpenInEditor(res.recipe)
                } else {
                    Toast.makeText(
                        listContext,
                        "Не удалось декодировать фото (JPEG, PNG, WebP, HEIC/HEIF)",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onCustomPhotoSelected?.invoke(uri)
        }
    }

    val currentDetailed = uiState.detailedRecipeId?.let { id ->
        recipes.firstOrNull { it.id == id }
    }

    BackHandler(enabled = currentDetailed != null) {
        uiState.detailedRecipeId = null
    }
    BackHandler(enabled = currentDetailed == null && uiState.showTrash) {
        uiState.showTrash = false
    }

    if (currentDetailed != null) {
        RecipeDetailScreen(
            recipe = currentDetailed,
            customPhotoUri = customPhotoUri,
            splitPreviewInLibrary = splitPreviewInLibrary,
            onBack = { uiState.detailedRecipeId = null },
            onToggleFavorite = { onToggleFavorite(currentDetailed) },
            onOpenInEditor = {
                uiState.detailedRecipeId = null
                onOpenInEditor(currentDetailed)
            },
            onTransferToCamera = {
                uiState.detailedRecipeId = null
                onTransferToCamera(currentDetailed)
            },
            onExportJson = onExportJson?.let { fn -> { fn(currentDetailed) } },
            onExportQr = { qrExportRecipe = currentDetailed }
        )
        qrExportRecipe?.let { qrTarget ->
            QrExportDialog(recipe = qrTarget, onDismiss = { qrExportRecipe = null })
        }
        return
    }

    val filteredRecipes = remember(
        recipes,
        onlyUserRecipes,
        uiState.searchQuery,
        uiState.selectedCategory,
        uiState.selectedSimulation,
        uiState.selectedColorTemp,
        uiState.selectedStyle,
        uiState.onlyFavoritesFilter,
        uiState.sortOrder
    ) {
        recipes.filter { r ->
            if (onlyUserRecipes && !r.isUserCreated) return@filter false
            if (uiState.onlyFavoritesFilter && !r.isFavorite) return@filter false
            if (uiState.selectedCategory != null && r.categoryEnum != uiState.selectedCategory) return@filter false
            if (uiState.selectedSimulation != null && r.filmSimulationEnum != uiState.selectedSimulation) return@filter false
            if (uiState.selectedColorTemp != null && r.categoryEnum.colorTempGroup != uiState.selectedColorTemp) return@filter false
            if (uiState.selectedStyle != null && r.categoryEnum.styleGroup != uiState.selectedStyle) return@filter false
            if (uiState.searchQuery.isNotBlank()) {
                val q = uiState.searchQuery.trim().lowercase()
                val matchName = r.name.lowercase().contains(q)
                val matchDesc = r.description.lowercase().contains(q)
                val matchTag = r.tags.any { it.lowercase().contains(q) }
                val matchSim = r.filmSimulationEnum.displayName.lowercase().contains(q)
                if (!matchName && !matchDesc && !matchTag && !matchSim) return@filter false
            }
            true
        }.let { list ->
            when (uiState.sortOrder) {
                LibrarySortOrder.POPULARITY -> list.sortedWith(compareByDescending<Recipe> { it.isFavorite }.thenByDescending { it.popularity })
                LibrarySortOrder.DATE_NEWEST -> list.sortedByDescending { it.updatedAt }
                LibrarySortOrder.NAME -> list.sortedBy { it.name }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Pinned Search Bar + Categories + Advanced Filters (does not scroll away)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (uiState.searchQuery.isEmpty()) {
                                Text(
                                    text = if (onlyUserRecipes) "Поиск в моих рецептах..." else "Поиск рецептов...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = uiState.searchQuery,
                                onValueChange = { uiState.searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { uiState.searchQuery = "" },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Очистить", modifier = Modifier.size(16.dp))
                            }
                        }
                        if (onlyUserRecipes) {
                            IconButton(
                                onClick = {
                                    photoToRecipeLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Default.AutoFixHigh,
                                    contentDescription = "Рецепт по фото",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { showQrImportDialog = true },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Default.QrCodeScanner,
                                    contentDescription = "Импорт QR",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (onlyUserRecipes && onImportJsonClick != null) {
                            IconButton(
                                onClick = onImportJsonClick,
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Default.FileDownload,
                                    contentDescription = "Импорт JSON",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (onCustomPhotoSelected != null) {
                            Box {
                                IconButton(
                                    onClick = { showPhotoMenu = true },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        Icons.Default.PhotoLibrary,
                                        contentDescription = "Своё фото для превью",
                                        tint = if (customPhotoUri != null)
                                            MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = showPhotoMenu,
                                    onDismissRequest = { showPhotoMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Загрузить своё фото") },
                                        onClick = {
                                            showPhotoMenu = false
                                            galleryLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Сбросить фото") },
                                        enabled = customPhotoUri != null,
                                        onClick = {
                                            showPhotoMenu = false
                                            onCustomPhotoSelected(null)
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { uiState.showAdvancedFilters = !uiState.showAdvancedFilters },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                Icons.Default.FilterList,
                                contentDescription = "Фильтры",
                                tint = if (uiState.showAdvancedFilters || uiState.selectedSimulation != null || uiState.selectedColorTemp != null || uiState.selectedStyle != null)
                                    MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // 12 Categories Horizontal Strip (100% Russian, preserves scroll across detail view)
                LazyRow(
                    state = uiState.categoryStripState,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        FilterChip(
                            selected = !uiState.showTrash && uiState.selectedCategory == null && !uiState.onlyFavoritesFilter,
                            onClick = {
                                uiState.showTrash = false
                                uiState.selectedCategory = null
                                uiState.onlyFavoritesFilter = false
                            },
                            label = { Text("Все", fontSize = 12.sp) }
                        )
                    }
                    if (onlyUserRecipes) {
                        item {
                            FilterChip(
                                selected = uiState.showTrash,
                                onClick = { uiState.showTrash = !uiState.showTrash },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                label = { Text("Корзина (${deletedRecipes.size})", fontSize = 12.sp) }
                            )
                        }
                    }
                    item {
                        FilterChip(
                            selected = !uiState.showTrash && uiState.onlyFavoritesFilter,
                            onClick = {
                                uiState.showTrash = false
                                uiState.onlyFavoritesFilter = !uiState.onlyFavoritesFilter
                            },
                            label = { Text("★ Избранное", fontSize = 12.sp) }
                        )
                    }
                    items(RecipeCategory.entries) { cat ->
                        FilterChip(
                            selected = !uiState.showTrash && uiState.selectedCategory == cat,
                            onClick = {
                                uiState.showTrash = false
                                uiState.selectedCategory = if (uiState.selectedCategory == cat) null else cat
                            },
                            label = { Text(cat.titleRu, fontSize = 12.sp) }
                        )
                    }
                }

                if (uiState.showAdvancedFilters) {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(LibrarySortOrder.entries) { order ->
                                    FilterChip(
                                        selected = uiState.sortOrder == order,
                                        onClick = { uiState.sortOrder = order },
                                        label = { Text(order.label, fontSize = 11.sp) }
                                    )
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    FilterChip(
                                        selected = uiState.selectedSimulation == null,
                                        onClick = { uiState.selectedSimulation = null },
                                        label = { Text("Все плёнки", fontSize = 11.sp) }
                                    )
                                }
                                items(FilmSimulation.entries) { sim ->
                                    FilterChip(
                                        selected = uiState.selectedSimulation == sim,
                                        onClick = { uiState.selectedSimulation = if (uiState.selectedSimulation == sim) null else sim },
                                        label = { Text(sim.shortName, fontSize = 11.sp) }
                                    )
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("warm" to "Тёплые", "cool" to "Холодные", "neutral" to "Нейтральные").forEach { (id, label) ->
                                    FilterChip(
                                        selected = uiState.selectedColorTemp == id,
                                        onClick = { uiState.selectedColorTemp = if (uiState.selectedColorTemp == id) null else id },
                                        label = { Text(label, fontSize = 11.sp) }
                                    )
                                }
                                listOf("cinematic" to "Кино", "vintage" to "Винтаж", "natural" to "Естественные", "monochrome" to "Ч/Б").forEach { (id, label) ->
                                    FilterChip(
                                        selected = uiState.selectedStyle == id,
                                        onClick = { uiState.selectedStyle = if (uiState.selectedStyle == id) null else id },
                                        label = { Text(label, fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

        LazyColumn(
            state = uiState.listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 14.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (uiState.showTrash && onlyUserRecipes) {
            if (deletedRecipes.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("Корзина пуста", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Здесь хранятся последние 10 удалённых рецептов.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(deletedRecipes, key = { "trash-${it.first.id}" }) { (deletedRecipe, _) ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(deletedRecipe.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    deletedRecipe.settings.shortSummary(deletedRecipe.filmSimulationEnum),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { onRestoreDeletedRecipe?.invoke(deletedRecipe) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Вернуть", fontSize = 11.sp)
                                }
                                TextButton(
                                    onClick = { onPermanentlyDeleteRecipe?.invoke(deletedRecipe) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text("Стереть", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        } else if (filteredRecipes.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (onlyUserRecipes) "Нет сохранённых рецептов" else "Рецепты не найдены",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (onlyUserRecipes) "Создайте рецепт в Конструкторе или скопируйте готовый." else "Измените поиск или фильтры.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(items = filteredRecipes, key = { it.id }) { recipe ->
                CompactRecipeCard(
                    recipe = recipe,
                    customPhotoUri = customPhotoUri,
                    customThumbBitmap = customThumbBitmap,
                    splitPreviewInLibrary = splitPreviewInLibrary,
                    onViewDetails = { uiState.detailedRecipeId = recipe.id },
                    onToggleFavorite = { onToggleFavorite(recipe) },
                    onEditOrCopy = {
                        if (recipe.isUserCreated) onOpenInEditor(recipe)
                        else onDuplicateRecipe(recipe)
                    },
                    onTransferToCamera = { onTransferToCamera(recipe) },
                    onDelete = if (recipe.isUserCreated && onDeleteUserRecipe != null) {
                        { recipePendingDelete = recipe }
                    } else null,
                    onExportJson = onExportJson?.let { fn -> { fn(recipe) } }
                )
            }
        }
        }
    }

    val pendingDelete = recipePendingDelete
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { recipePendingDelete = null },
            title = { Text("Удалить рецепт?") },
            text = {
                Text("Рецепт «${pendingDelete.name}» будет перемещён в корзину. В корзине хранятся последние 10 удалённых рецептов.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        recipePendingDelete = null
                        onDeleteUserRecipe?.invoke(pendingDelete)
                    }
                ) {
                    Text("Удалить")
                }
            },
            dismissButton = {
                TextButton(onClick = { recipePendingDelete = null }) {
                    Text("Отмена")
                }
            }
        )
    }

    qrExportRecipe?.let { qrTarget ->
        QrExportDialog(recipe = qrTarget, onDismiss = { qrExportRecipe = null })
    }
    if (showQrImportDialog) {
        QrImportDialog(
            onImport = { imported ->
                if (onImportQrRecipe != null) {
                    onImportQrRecipe(imported)
                } else {
                    onDuplicateRecipe(imported)
                    Toast.makeText(listContext, "Рецепт «${imported.name}» импортирован из QR", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showQrImportDialog = false }
        )
    }
}

/**
 * Compact, clean recipe card (Requirement 4 & Requirement 9: smaller, lighter, Russian-only).
 */
@Composable
fun CompactRecipeCard(
    recipe: Recipe,
    customPhotoUri: Uri? = null,
    customThumbBitmap: Bitmap? = null,
    splitPreviewInLibrary: Boolean = true,
    onViewDetails: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEditOrCopy: () -> Unit,
    onTransferToCamera: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onExportJson: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val primaryScene = remember(recipe.id, recipe.category, recipe.description, recipe.tags) {
        resolvePrimarySceneForRecipe(recipe)
    }
    val firstPreviewAsset = remember(recipe.id, recipe.preview, primaryScene) {
        buildCategoryMatchedPreviewAssets(recipe, primaryScene).first()
    }
    val initialThumb = remember(customThumbBitmap, firstPreviewAsset, recipe.filmSimulationEnum, recipe.settings, splitPreviewInLibrary) {
        customThumbBitmap?.let {
            PreviewBitmapLoader.getCachedStyledThumbnail(
                source = it,
                simulation = recipe.filmSimulationEnum,
                settings = recipe.settings,
                cacheKeyPrefix = "custom:${customPhotoUri}",
                splitBeforeAfter = splitPreviewInLibrary
            )
        }
    }
    val styledThumb by produceState<Bitmap?>(
        initialValue = initialThumb,
        key1 = customThumbBitmap,
        key2 = firstPreviewAsset,
        key3 = Triple(recipe.filmSimulationEnum, recipe.settings, splitPreviewInLibrary)
    ) {
        value = withContext(Dispatchers.Default) {
            val previewBitmap = customThumbBitmap ?: PreviewBitmapLoader.loadBitmap(
                context,
                firstPreviewAsset,
                primaryScene,
                maxDimension = 360
            )
            PreviewBitmapLoader.renderStyledThumbnail(
                source = previewBitmap,
                simulation = recipe.filmSimulationEnum,
                settings = recipe.settings,
                cacheKeyPrefix = if (customThumbBitmap != null) "custom:${customPhotoUri}" else firstPreviewAsset,
                splitBeforeAfter = splitPreviewInLibrary
            )
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onViewDetails() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Exact 3:2 Sample Preview rendered via fast cached ColorMatrix bitmap (no EGL overhead in lists)
            Box(
                modifier = Modifier
                    .size(width = 120.dp, height = 80.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                styledThumb?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = recipe.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (recipe.isUserCreated) {
                    Surface(
                        color = Color(0xFFFF9124),
                        shape = RoundedCornerShape(topStart = 8.dp),
                        modifier = Modifier.align(Alignment.BottomEnd)
                    ) {
                        Text(
                            text = "★ СВОЙ",
                            color = Color(0xFF100C08),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Right Info & Compact Actions
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = recipe.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = recipe.filmSimulationEnum.shortName,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = if (recipe.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "В избранное",
                            tint = if (recipe.isFavorite) Color(0xFFFF5252) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Text(
                    text = "${recipe.categoryEnum.titleRu} · ${recipe.description}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Button(
                        onClick = onTransferToCamera,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("В камеру", fontSize = 11.sp, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onEditOrCopy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            if (recipe.isUserCreated) Icons.Default.Edit else Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (recipe.isUserCreated) "Изм." else "Копия", fontSize = 11.sp, maxLines = 1)
                    }
                    if (onDelete != null) {
                        TextButton(
                            onClick = onDelete,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("Удал.", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                        }
                    } else if (onExportJson != null) {
                        TextButton(
                            onClick = onExportJson,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("JSON", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RecipeDetailScreen(
    recipe: Recipe,
    customPhotoUri: Uri? = null,
    splitPreviewInLibrary: Boolean = true,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenInEditor: () -> Unit,
    onTransferToCamera: () -> Unit,
    onExportJson: (() -> Unit)? = null,
    onExportQr: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var showOriginalPreview by remember(recipe.id, customPhotoUri) { mutableStateOf(false) }
    var customBitmap by remember(customPhotoUri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(customPhotoUri) {
        customBitmap = if (customPhotoUri != null) {
            withContext(Dispatchers.IO) {
                PreviewBitmapLoader.loadBitmapFromUri(context, customPhotoUri, maxDimension = 1024)
            }
        } else null
    }

    val primaryScene = remember(recipe.id, recipe.category, recipe.description, recipe.tags) {
        resolvePrimarySceneForRecipe(recipe)
    }
    val previewAssets = remember(recipe.id, recipe.preview, primaryScene) {
        buildCategoryMatchedPreviewAssets(recipe, primaryScene)
    }
    val pagerState = rememberPagerState(pageCount = { previewAssets.size })

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Назад")
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (recipe.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "В избранное",
                        tint = if (recipe.isFavorite) Color(0xFFFF5252) else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val activeCustom = customBitmap
                val splitActive = splitPreviewInLibrary && !showOriginalPreview
                if (activeCustom != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.5f)
                            .clip(RoundedCornerShape(14.dp))
                    ) {
                        FujiGlShaderView(
                            bitmap = activeCustom,
                            simulation = recipe.filmSimulationEnum,
                            settings = recipe.settings,
                            showBeforeOriginal = showOriginalPreview,
                            splitBeforeAfter = splitActive,
                            splitPosition = 0.5f,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (splitActive) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .background(Color(0xE6FF9124))
                            )
                        }
                    }
                } else {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.5f)
                            .clip(RoundedCornerShape(14.dp))
                    ) { page ->
                        val pageAsset = previewAssets[page]
                        val pageBitmap = remember(pageAsset, primaryScene) {
                            PreviewBitmapLoader.loadBitmap(context, pageAsset, primaryScene)
                        }
                        Box(modifier = Modifier.fillMaxSize()) {
                            FujiGlShaderView(
                                bitmap = pageBitmap,
                                simulation = recipe.filmSimulationEnum,
                                settings = recipe.settings,
                                splitBeforeAfter = splitActive,
                                splitPosition = 0.5f,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (splitActive) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .width(2.dp)
                                        .fillMaxHeight()
                                        .background(Color(0xE6FF9124))
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(previewAssets.size) { idx ->
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 3.dp)
                                    .size(if (pagerState.currentPage == idx) 8.dp else 6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (pagerState.currentPage == idx) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                    )
                            )
                        }
                    }
                }

                if (customPhotoUri != null) {
                    OutlinedButton(
                        onClick = { showOriginalPreview = !showOriginalPreview },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(if (showOriginalPreview) "Показать с рецептом" else "Показать оригинал")
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = recipe.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = recipe.filmSimulationEnum.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        color = Color(0xFF2E7D32).copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF4CAF50), modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("X-M5", style = MaterialTheme.typography.labelMedium, color = Color(0xFF4CAF50))
                        }
                    }
                }
                Text(text = recipe.description, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = "Категория: ${recipe.categoryEnum.titleRu} · Автор: ${recipe.author} · Дата: ${recipe.updatedAt}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Параметры рецепта",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    HorizontalDivider()
                    val s = recipe.settings
                    val sim = recipe.filmSimulationEnum
                    SettingRow("Симуляция плёнки", sim.displayName)
                    SettingRow("Динамический диапазон", s.dynamicRange)
                    SettingRow("Приоритет ДД", s.dRangePriority)
                    SettingRow(
                        "Баланс белого",
                        if (s.whiteBalance == "COLOR_TEMP") "${s.wbColorTemp} K" else s.whiteBalance
                    )
                    SettingRow("Сдвиг ББ", "R ${s.formatSigned(s.wbShiftR)} / B ${s.formatSigned(s.wbShiftB)}")
                    SettingRow("Света (Highlight)", s.formatSignedFloat(s.highlight))
                    SettingRow("Тени (Shadow)", s.formatSignedFloat(s.shadow))
                    if (!sim.isMonochrome) {
                        SettingRow("Цвет (Color)", s.formatSigned(s.color))
                    } else if (sim.supportsMonoToning) {
                        SettingRow("Монохромное тонирование", "Т/Х ${s.formatSigned(s.monoWc)} · П/З ${s.formatSigned(s.monoMg)}")
                    }
                    SettingRow("Резкость", s.formatSigned(s.sharpness))
                    SettingRow("Шумоподавление ISO", s.formatSigned(s.highIsoNr))
                    SettingRow("Чёткость (Clarity)", s.formatSigned(s.clarity))
                    SettingRow("Эффект зерна", s.grainEffect)
                    SettingRow("Color Chrome", s.colorChromeEffect)
                    SettingRow("Color Chrome FX Blue", s.colorChromeFxBlue)
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onTransferToCamera,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Upload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Перенести на камеру (C1–C4)", fontWeight = FontWeight.Bold)
                }
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenInEditor,
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Text("В конструктор", maxLines = 1, fontSize = 13.sp)
                    }
                    if (onExportJson != null) {
                        OutlinedButton(
                            onClick = onExportJson,
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Text("JSON", maxLines = 1, fontSize = 13.sp)
                        }
                    }
                    if (onExportQr != null) {
                        OutlinedButton(
                            onClick = onExportQr,
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Text("QR-код", maxLines = 1, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

private fun resolvePrimarySceneForRecipe(recipe: Recipe): TestSceneType {
    return when (recipe.categoryEnum) {
        RecipeCategory.CITY_ARCHITECTURE -> TestSceneType.CITY_ARCHITECTURE
        RecipeCategory.NATURE_LANDSCAPE -> TestSceneType.NATURE_LANDSCAPE
        RecipeCategory.PORTRAIT -> TestSceneType.PORTRAIT
        RecipeCategory.STREET -> TestSceneType.STREET
        RecipeCategory.TRAVEL -> TestSceneType.TRAVEL
        RecipeCategory.FOOD_DRINKS -> TestSceneType.FOOD_DRINKS
        RecipeCategory.SUNSETS_SUNRISES -> TestSceneType.SUNSETS_SUNRISES
        RecipeCategory.NIGHT -> TestSceneType.NIGHT
        RecipeCategory.INTERIORS -> TestSceneType.INTERIORS
        RecipeCategory.TRANSPORT_TECH -> TestSceneType.TRANSPORT_TECH
        RecipeCategory.BLACK_AND_WHITE -> TestSceneType.BLACK_AND_WHITE
        RecipeCategory.UNIVERSAL -> TestSceneType.UNIVERSAL
    }
}

private fun buildCategoryMatchedPreviewAssets(recipe: Recipe, primaryScene: TestSceneType): List<String> {
    val seed = kotlin.math.abs(recipe.id.hashCode())
    val primaryGallery = primaryScene.galleryAssets
    val rotatedPrimary = primaryGallery.indices.map { i ->
        primaryGallery[(i + seed) % primaryGallery.size]
    }
    val primaryList = rotatedPrimary.take(3)

    val otherScenes = TestSceneType.entries.filter { it != primaryScene }
    val firstOtherScene = otherScenes[seed % otherScenes.size]
    val secondOtherScene = otherScenes[(seed + 2) % otherScenes.size]
    val other1 = firstOtherScene.galleryAssets[seed % firstOtherScene.galleryAssets.size]
    val other2 = secondOtherScene.galleryAssets[(seed + 1) % secondOtherScene.galleryAssets.size]

    val combined = (primaryList + listOf(other1, other2)).distinct()
    if (combined.size >= 5) return combined.take(5)
    val filler = rotatedPrimary.filter { it !in combined } + otherScenes.flatMap { it.galleryAssets }.filter { it !in combined }
    return (combined + filler).distinct().take(5)
}
