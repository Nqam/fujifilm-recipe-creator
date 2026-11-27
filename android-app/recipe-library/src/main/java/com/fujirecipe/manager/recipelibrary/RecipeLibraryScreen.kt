package com.fujirecipe.manager.recipelibrary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AssistChip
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fujirecipe.manager.localstorage.model.FilmSimulation
import com.fujirecipe.manager.localstorage.model.Recipe
import com.fujirecipe.manager.localstorage.model.RecipeCategory
import com.fujirecipe.manager.recipepreview.FujiGlShaderView
import com.fujirecipe.manager.recipepreview.PreviewBitmapLoader
import com.fujirecipe.manager.recipepreview.TestSceneType

enum class LibrarySortOrder(val label: String) {
    POPULARITY("По популярности"),
    DATE_NEWEST("По дате добавления"),
    NAME("По названию")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeLibraryScreen(
    recipes: List<Recipe>,
    onlyUserRecipes: Boolean = false,
    onToggleFavorite: (Recipe) -> Unit,
    onOpenInEditor: (Recipe) -> Unit,
    onDuplicateRecipe: (Recipe) -> Unit,
    onTransferToCamera: (Recipe) -> Unit,
    onDeleteUserRecipe: ((Recipe) -> Unit)? = null,
    onExportJson: ((Recipe) -> Unit)? = null,
    onImportJsonClick: (() -> Unit)? = null
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<RecipeCategory?>(null) }
    var selectedSimulation by remember { mutableStateOf<FilmSimulation?>(null) }
    var selectedColorTemp by remember { mutableStateOf<String?>(null) } // warm, cool, neutral
    var selectedStyle by remember { mutableStateOf<String?>(null) } // cinematic, vintage, natural, vibrant, muted, monochrome
    var onlyFavoritesFilter by remember { mutableStateOf(false) }
    var sortOrder by remember { mutableStateOf(LibrarySortOrder.POPULARITY) }
    var showAdvancedFilters by remember { mutableStateOf(false) }
    var detailedRecipe by remember { mutableStateOf<Recipe?>(null) }

    // Keep detailedRecipe synchronized if favorite changes
    val currentDetailed = detailedRecipe?.let { det ->
        recipes.firstOrNull { it.id == det.id } ?: det
    }

    if (currentDetailed != null) {
        RecipeDetailScreen(
            recipe = currentDetailed,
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
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Search & Filter Bar (Section 5.3)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Поиск по названию, описанию, тегам...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    IconButton(onClick = { showAdvancedFilters = !showAdvancedFilters }) {
                        Icon(
                            Icons.Default.FilterList,
                            contentDescription = "Фильтры",
                            tint = if (showAdvancedFilters) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (onlyUserRecipes && onImportJsonClick != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Личная локальная библиотека (${filteredRecipes.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedButton(onClick = onImportJsonClick) {
                            Text("Импорт JSON")
                        }
                    }
                }

                // 12 Categories Horizontal Strip (Section 5.2)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedCategory == null && !onlyFavoritesFilter,
                            onClick = {
                                selectedCategory = null
                                onlyFavoritesFilter = false
                            },
                            label = { Text("Все (${recipes.count { !onlyUserRecipes || it.isUserCreated }})") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = onlyFavoritesFilter,
                            onClick = { onlyFavoritesFilter = !onlyFavoritesFilter },
                            label = { Text("★ Избранное") }
                        )
                    }
                    items(RecipeCategory.entries) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                            label = { Text(cat.titleEn) }
                        )
                    }
                }

                // Expandable Advanced Filters (Section 5.3: Film Simulation, Style, Temperature, Sort)
                if (showAdvancedFilters) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Сортировка:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(LibrarySortOrder.entries) { order ->
                                    FilterChip(
                                        selected = sortOrder == order,
                                        onClick = { sortOrder = order },
                                        label = { Text(order.label) }
                                    )
                                }
                            }

                            Text("По Film Simulation:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    FilterChip(
                                        selected = selectedSimulation == null,
                                        onClick = { selectedSimulation = null },
                                        label = { Text("Любая") }
                                    )
                                }
                                items(FilmSimulation.entries) { sim ->
                                    FilterChip(
                                        selected = selectedSimulation == sim,
                                        onClick = { selectedSimulation = if (selectedSimulation == sim) null else sim },
                                        label = { Text(sim.shortName) }
                                    )
                                }
                            }

                            Text("Температура цвета и стиль:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    "warm" to "Тёплые",
                                    "cool" to "Холодные",
                                    "neutral" to "Нейтральные"
                                ).forEach { (id, label) ->
                                    FilterChip(
                                        selected = selectedColorTemp == id,
                                        onClick = { selectedColorTemp = if (selectedColorTemp == id) null else id },
                                        label = { Text(label) }
                                    )
                                }
                                listOf(
                                    "cinematic" to "Кино",
                                    "vintage" to "Винтаж",
                                    "natural" to "Натуральный",
                                    "muted" to "Приглушённый",
                                    "monochrome" to "Монохром"
                                ).forEach { (id, label) ->
                                    FilterChip(
                                        selected = selectedStyle == id,
                                        onClick = { selectedStyle = if (selectedStyle == id) null else id },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (filteredRecipes.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (onlyUserRecipes) "У вас пока нет сохранённых личных рецептов"
                            else "Рецепты по выбранным фильтрам не найдены",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (onlyUserRecipes) "Откройте раздел «Конструктор» или продублируйте любой рецепт из каталога."
                            else "Сбросьте поисковый запрос или фильтры категорий.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filteredRecipes, key = { it.id }) { recipe ->
                RecipeCatalogCard(
                    recipe = recipe,
                    onViewDetails = { detailedRecipe = recipe },
                    onToggleFavorite = { onToggleFavorite(recipe) },
                    onEditOrCopy = {
                        if (recipe.isUserCreated) onOpenInEditor(recipe)
                        else onDuplicateRecipe(recipe)
                    },
                    onTransferToCamera = { onTransferToCamera(recipe) },
                    onDelete = if (recipe.isUserCreated && onDeleteUserRecipe != null) {
                        { onDeleteUserRecipe(recipe) }
                    } else null,
                    onExportJson = onExportJson?.let { fn -> { fn(recipe) } }
                )
            }
        }
    }
}

/**
 * Recipe Card containing all 12 items required by Section 5.1 of the ТЗ.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeCatalogCard(
    recipe: Recipe,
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
    val previewBitmap = remember(recipe.preview) {
        PreviewBitmapLoader.loadBitmap(context, recipe.preview, fallbackScene)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onViewDetails() },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Sample Result Photograph rendered with the Recipe's simulation & tonal look
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(185.dp)
            ) {
                FujiGlShaderView(
                    bitmap = previewBitmap,
                    simulation = recipe.filmSimulationEnum,
                    settings = recipe.settings,
                    modifier = Modifier.fillMaxSize()
                )
                // Top Overlay: Film Simulation badge + Favorite button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = recipe.filmSimulationEnum.displayName,
                            color = Color(0xFFFFCC80),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(50)
                    ) {
                        IconButton(
                            onClick = onToggleFavorite,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (recipe.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "В избранное",
                                tint = if (recipe.isFavorite) Color(0xFFFF5252) else Color.White
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Title + Category + Publication Date + Author
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = recipe.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = recipe.categoryEnum.titleEn,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = "Автор: ${recipe.author} · Опубликовано: ${recipe.updatedAt} · v${recipe.version}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Short description
                Text(
                    text = recipe.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                // Key color characteristics summary
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = recipe.settings.shortSummary(recipe.filmSimulationEnum),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                // Tags
                if (recipe.tags.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        recipe.tags.forEach { tag ->
                            AssistChip(
                                onClick = onViewDetails,
                                label = { Text("#$tag", fontSize = 11.sp) }
                            )
                        }
                    }
                }

                // 4 Action Buttons: View, Edit/Copy, Transfer to Camera (+ Export/Delete for user recipes)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onViewDetails,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Просмотр", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onEditOrCopy,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            if (recipe.isUserCreated) Icons.Default.Edit else Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (recipe.isUserCreated) "Изменить" else "Копия", fontSize = 12.sp)
                    }
                    Button(
                        onClick = onTransferToCamera,
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("В камеру", fontSize = 12.sp)
                    }
                }

                if (onExportJson != null || onDelete != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        if (onExportJson != null) {
                            TextButton(onClick = onExportJson) {
                                Text("Экспорт JSON")
                            }
                        }
                        if (onDelete != null) {
                            TextButton(onClick = onDelete) {
                                Text("Удалить", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Detailed Recipe Page (Section 5.4) showing all 9 required elements and full X-M5 settings list prior to transfer.
 */
@Composable
fun RecipeDetailScreen(
    recipe: Recipe,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenInEditor: () -> Unit,
    onTransferToCamera: () -> Unit,
    onExportJson: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val previewBitmap = remember(recipe.preview) {
        PreviewBitmapLoader.loadBitmap(context, recipe.preview, TestSceneType.STREET)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Назад к каталогу")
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

        // 1. Large Sample Photograph
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .clip(RoundedCornerShape(18.dp))
            ) {
                FujiGlShaderView(
                    bitmap = previewBitmap,
                    simulation = recipe.filmSimulationEnum,
                    settings = recipe.settings,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // 2. Title, 3. Detailed Description, 5. Film Simulation, 6. X-M5 Compatibility
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = recipe.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = recipe.filmSimulationEnum.displayName,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    Surface(
                        color = Color(0xFF2E7D32).copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF4CAF50),
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Совместим с Fujifilm X-M5",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF4CAF50)
                            )
                        }
                    }
                }
                Text(
                    text = recipe.description,
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = "Категория: ${recipe.categoryEnum.titleRu} · Автор: ${recipe.author} · Контрольная сумма: ${recipe.checksum}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 4. Complete List of All Settings (Section 5.4 item 4)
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
                        text = "ПОЛНЫЙ СПИСОК НАСТРОЕК РЕЦЕПТА (FUJIFILM X-M5)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Divider()
                    val s = recipe.settings
                    val sim = recipe.filmSimulationEnum
                    SettingRow("1. Film Simulation (0xD192)", sim.displayName)
                    SettingRow("2. Dynamic Range (0xD190)", s.dynamicRange)
                    SettingRow("   D-Range Priority (0xD191)", s.dRangePriority)
                    SettingRow(
                        "3. White Balance (0xD199)",
                        if (s.whiteBalance == "COLOR_TEMP") "${s.whiteBalance} (${s.wbColorTemp}K)" else s.whiteBalance
                    )
                    SettingRow("4. White Balance Shift (0xD19A/9B)", "Red ${s.formatSigned(s.wbShiftR)} / Blue ${s.formatSigned(s.wbShiftB)}")
                    SettingRow("5. Highlight Tone (0xD19D)", s.formatSignedFloat(s.highlight))
                    SettingRow("6. Shadow Tone (0xD19E)", s.formatSignedFloat(s.shadow))
                    if (!sim.isMonochrome) {
                        SettingRow("7. Color (0xD19F)", s.formatSigned(s.color))
                    } else {
                        SettingRow("7. Color (0xD19F)", "Не применяется (Ч/Б режим)")
                    }
                    SettingRow("8. Sharpness (0xD1A0)", s.formatSigned(s.sharpness))
                    SettingRow("9. High ISO NR (0xD1A1)", s.formatSigned(s.highIsoNr))
                    SettingRow("10. Clarity (0xD1A2)", s.formatSigned(s.clarity))
                    SettingRow("11. Grain Effect (0xD195)", s.grainEffect)
                    SettingRow("12. Color Chrome Effect (0xD196)", s.colorChromeEffect)
                    SettingRow("13. Color Chrome FX Blue (0xD197)", s.colorChromeFxBlue)
                    SettingRow(
                        "14. Monochromatic Color (0xD193/94)",
                        if (sim.supportsMonoToning) "WC ${s.formatSigned(s.monoWc)} / MG ${s.formatSigned(s.monoMg)}"
                        else "Недоступно для выбранной плёнки"
                    )
                }
            }
        }

        // 7. "Открыть в конструкторе", 8. "Перенести на камеру", 9. "В избранное"
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onTransferToCamera,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Upload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Перенести на камеру (C1–C4)", fontWeight = FontWeight.Bold)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenInEditor,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Открыть в конструкторе")
                    }
                    OutlinedButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            if (recipe.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (recipe.isFavorite) "В избранном" else "В избранное")
                    }
                }
                if (onExportJson != null) {
                    OutlinedButton(
                        onClick = onExportJson,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Экспортировать рецепт в JSON")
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
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}
