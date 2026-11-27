package com.fujirecipe.manager.recipelibrary

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import com.fujirecipe.manager.recipepreview.PreviewBitmapLoader
import com.fujirecipe.manager.recipepreview.TestSceneType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class LibrarySortOrder(val label: String) {
    POPULARITY("Популярные"),
    DATE_NEWEST("Новые"),
    NAME("По алфавиту")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeLibraryScreen(
    recipes: List<Recipe>,
    onlyUserRecipes: Boolean = false,
    deletedRecipes: List<Pair<Recipe, Long>> = emptyList(),
    customPhotoUri: Uri? = null,
    onCustomPhotoSelected: ((Uri?) -> Unit)? = null,
    onToggleFavorite: (Recipe) -> Unit,
    onOpenInEditor: (Recipe) -> Unit,
    onDuplicateRecipe: (Recipe) -> Unit,
    onTransferToCamera: (Recipe) -> Unit,
    onDeleteUserRecipe: ((Recipe) -> Unit)? = null,
    onRestoreDeletedRecipe: ((Recipe) -> Unit)? = null,
    onPermanentlyDeleteRecipe: ((Recipe) -> Unit)? = null,
    onExportJson: ((Recipe) -> Unit)? = null,
    onImportJsonClick: (() -> Unit)? = null
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<RecipeCategory?>(null) }
    var selectedSimulation by remember { mutableStateOf<FilmSimulation?>(null) }
    var selectedColorTemp by remember { mutableStateOf<String?>(null) }
    var selectedStyle by remember { mutableStateOf<String?>(null) }
    var onlyFavoritesFilter by remember { mutableStateOf(false) }
    var showTrash by remember { mutableStateOf(false) }
    var sortOrder by remember { mutableStateOf(LibrarySortOrder.POPULARITY) }
    var showAdvancedFilters by remember { mutableStateOf(false) }
    var detailedRecipe by remember { mutableStateOf<Recipe?>(null) }
    var recipePendingDelete by remember { mutableStateOf<Recipe?>(null) }
    var showPhotoMenu by remember { mutableStateOf(false) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onCustomPhotoSelected?.invoke(uri)
        }
    }

    val currentDetailed = detailedRecipe?.let { det ->
        recipes.firstOrNull { it.id == det.id } ?: det
    }

    BackHandler(enabled = currentDetailed != null) {
        detailedRecipe = null
    }
    BackHandler(enabled = currentDetailed == null && showTrash) {
        showTrash = false
    }

    if (currentDetailed != null) {
        RecipeDetailScreen(
            recipe = currentDetailed,
            customPhotoUri = customPhotoUri,
            onBack = { detailedRecipe = null },
            onToggleFavorite = { onToggleFavorite(currentDetailed) },
            onOpenInEditor = {
                detailedRecipe = null
                onOpenInEditor(currentDetailed)
            },
            onTransferToCamera = {
                detailedRecipe = null
                onTransferToCamera(currentDetailed)
            },
            onExportJson = onExportJson?.let { fn -> { fn(currentDetailed) } }
        )
        return
    }

    val filteredRecipes = remember(
        recipes,
        onlyUserRecipes,
        searchQuery,
        selectedCategory,
        selectedSimulation,
        selectedColorTemp,
        selectedStyle,
        onlyFavoritesFilter,
        sortOrder
    ) {
        recipes.filter { r ->
            if (onlyUserRecipes && !r.isUserCreated) return@filter false
            if (onlyFavoritesFilter && !r.isFavorite) return@filter false
            if (selectedCategory != null && r.categoryEnum != selectedCategory) return@filter false
            if (selectedSimulation != null && r.filmSimulationEnum != selectedSimulation) return@filter false
            if (selectedColorTemp != null && r.categoryEnum.colorTempGroup != selectedColorTemp) return@filter false
            if (selectedStyle != null && r.categoryEnum.styleGroup != selectedStyle) return@filter false
            if (searchQuery.isNotBlank()) {
                val q = searchQuery.trim().lowercase()
                val matchName = r.name.lowercase().contains(q)
                val matchDesc = r.description.lowercase().contains(q)
                val matchTag = r.tags.any { it.lowercase().contains(q) }
                val matchSim = r.filmSimulationEnum.displayName.lowercase().contains(q)
                if (!matchName && !matchDesc && !matchTag && !matchSim) return@filter false
            }
            true
        }.let { list ->
            when (sortOrder) {
                LibrarySortOrder.POPULARITY -> list.sortedWith(compareByDescending<Recipe> { it.isFavorite }.thenByDescending { it.popularity })
                LibrarySortOrder.DATE_NEWEST -> list.sortedByDescending { it.updatedAt }
                LibrarySortOrder.NAME -> list.sortedBy { it.name }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Compact Single-Line Search Bar + Categories (Section 5.2 & Requirement 7)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = if (onlyUserRecipes) "Поиск в моих рецептах..." else "Поиск рецептов...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Очистить", modifier = Modifier.size(16.dp))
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
                            onClick = { showAdvancedFilters = !showAdvancedFilters },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                Icons.Default.FilterList,
                                contentDescription = "Фильтры",
                                tint = if (showAdvancedFilters || selectedSimulation != null || selectedColorTemp != null || selectedStyle != null)
                                    MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // 12 Categories Horizontal Strip (100% Russian)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = !showTrash && selectedCategory == null && !onlyFavoritesFilter,
                            onClick = {
                                showTrash = false
                                selectedCategory = null
                                onlyFavoritesFilter = false
                            },
                            label = { Text("Все", fontSize = 12.sp) }
                        )
                    }
                    if (onlyUserRecipes) {
                        item {
                            FilterChip(
                                selected = showTrash,
                                onClick = { showTrash = !showTrash },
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
                            selected = !showTrash && onlyFavoritesFilter,
                            onClick = {
                                showTrash = false
                                onlyFavoritesFilter = !onlyFavoritesFilter
                            },
                            label = { Text("★ Избранное", fontSize = 12.sp) }
                        )
                    }
                    items(RecipeCategory.entries) { cat ->
                        FilterChip(
                            selected = !showTrash && selectedCategory == cat,
                            onClick = {
                                showTrash = false
                                selectedCategory = if (selectedCategory == cat) null else cat
                            },
                            label = { Text(cat.titleRu, fontSize = 12.sp) }
                        )
                    }
                }

                if (showAdvancedFilters) {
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
                                        selected = sortOrder == order,
                                        onClick = { sortOrder = order },
                                        label = { Text(order.label, fontSize = 11.sp) }
                                    )
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    FilterChip(
                                        selected = selectedSimulation == null,
                                        onClick = { selectedSimulation = null },
                                        label = { Text("Все плёнки", fontSize = 11.sp) }
                                    )
                                }
                                items(FilmSimulation.entries) { sim ->
                                    FilterChip(
                                        selected = selectedSimulation == sim,
                                        onClick = { selectedSimulation = if (selectedSimulation == sim) null else sim },
                                        label = { Text(sim.shortName, fontSize = 11.sp) }
                                    )
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("warm" to "Тёплые", "cool" to "Холодные", "neutral" to "Нейтральные").forEach { (id, label) ->
                                    FilterChip(
                                        selected = selectedColorTemp == id,
                                        onClick = { selectedColorTemp = if (selectedColorTemp == id) null else id },
                                        label = { Text(label, fontSize = 11.sp) }
                                    )
                                }
                                listOf("cinematic" to "Кино", "vintage" to "Винтаж", "natural" to "Естественные", "monochrome" to "Ч/Б").forEach { (id, label) ->
                                    FilterChip(
                                        selected = selectedStyle == id,
                                        onClick = { selectedStyle = if (selectedStyle == id) null else id },
                                        label = { Text(label, fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showTrash && onlyUserRecipes) {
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
            items(filteredRecipes, key = { it.id }) { recipe ->
                CompactRecipeCard(
                    recipe = recipe,
                    customPhotoUri = customPhotoUri,
                    onViewDetails = { detailedRecipe = recipe },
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
}

/**
 * Compact, clean recipe card (Requirement 4 & Requirement 9: smaller, lighter, Russian-only).
 */
@Composable
fun CompactRecipeCard(
    recipe: Recipe,
    customPhotoUri: Uri? = null,
    onViewDetails: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEditOrCopy: () -> Unit,
    onTransferToCamera: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onExportJson: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val fallbackScene = when (recipe.categoryEnum) {
        RecipeCategory.PORTRAIT -> TestSceneType.PORTRAIT
        RecipeCategory.LANDSCAPE -> TestSceneType.LANDSCAPE
        RecipeCategory.URBAN -> TestSceneType.URBAN
        RecipeCategory.NATURAL -> TestSceneType.NATURE
        else -> TestSceneType.STREET
    }
    val baseBitmap = remember(recipe.preview) {
        PreviewBitmapLoader.loadBitmap(context, recipe.preview, fallbackScene, maxDimension = 360)
    }
    var customBitmap by remember(customPhotoUri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(customPhotoUri) {
        customBitmap = if (customPhotoUri != null) {
            withContext(Dispatchers.IO) {
                PreviewBitmapLoader.loadBitmapFromUri(context, customPhotoUri, maxDimension = 360)
            }
        } else null
    }
    val previewBitmap = customBitmap ?: baseBitmap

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
            // Exact 3:2 Sample Preview matching 1200x800 photos without distortion
            Box(
                modifier = Modifier
                    .size(width = 120.dp, height = 80.dp)
                    .clip(RoundedCornerShape(10.dp))
            ) {
                FujiGlShaderView(
                    bitmap = previewBitmap,
                    simulation = recipe.filmSimulationEnum,
                    settings = recipe.settings,
                    cropToFill = true,
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(bottomEnd = 8.dp),
                    modifier = Modifier.align(Alignment.TopStart)
                ) {
                    Text(
                        text = recipe.filmSimulationEnum.shortName,
                        color = Color(0xFFFFCC80),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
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
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenInEditor: () -> Unit,
    onTransferToCamera: () -> Unit,
    onExportJson: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val baseBitmap = remember(recipe.preview) {
        PreviewBitmapLoader.loadBitmap(context, recipe.preview, TestSceneType.STREET)
    }
    var customBitmap by remember(customPhotoUri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(customPhotoUri) {
        customBitmap = if (customPhotoUri != null) {
            withContext(Dispatchers.IO) {
                PreviewBitmapLoader.loadBitmapFromUri(context, customPhotoUri, maxDimension = 1024)
            }
        } else null
    }
    val previewBitmap = customBitmap ?: baseBitmap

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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.5f)
                    .clip(RoundedCornerShape(14.dp))
            ) {
                FujiGlShaderView(
                    bitmap = previewBitmap,
                    simulation = recipe.filmSimulationEnum,
                    settings = recipe.settings,
                    modifier = Modifier.fillMaxSize()
                )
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onOpenInEditor, modifier = Modifier.weight(1f)) {
                        Text("В конструктор", maxLines = 1)
                    }
                    if (onExportJson != null) {
                        OutlinedButton(onClick = onExportJson, modifier = Modifier.weight(1f)) {
                            Text("Экспорт JSON", maxLines = 1)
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
