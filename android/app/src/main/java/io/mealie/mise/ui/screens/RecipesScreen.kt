package io.mealie.mise.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.mealie.mise.data.local.CachedRecipeEntity
import io.mealie.mise.ui.MiseViewModel
import io.mealie.mise.ui.theme.MiseCard
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.abs

private enum class RecipeViewMode(val label: String) {
    Cards("Cards"),
    Compact("Table"),
    Swipe("Swipe"),
}

private enum class RecipeSort(val label: String) {
    Name("A–Z"),
    Protein("Protein"),
    Calories("Calories"),
    Time("Fastest"),
    Rating("Top Rated"),
}

private fun parseMinutes(raw: String?): Int {
    if (raw.isNullOrBlank()) return 9999
    val h = Regex("(\\d+)\\s*h", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    val m = Regex("(\\d+)\\s*m", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    if (h > 0 || m > 0) return h * 60 + m
    return Regex("(\\d+)").find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 9999
}

private fun parseNum(raw: String?): Double {
    if (raw.isNullOrBlank()) return 0.0
    return Regex("(\\d+(?:\\.\\d+)?)").find(raw)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipesScreen(
    viewModel: MiseViewModel,
    isExpanded: Boolean = false,
    onOpenPlan: () -> Unit = {},
) {
    val recipes by viewModel.recipes.collectAsState()
    var query by remember { mutableStateOf("") }
    var viewMode by remember { mutableStateOf(RecipeViewMode.Cards) }
    var quickFilter by remember { mutableStateOf<String?>(null) }
    var sortBy by remember { mutableStateOf(RecipeSort.Name) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importUrlDraft by remember { mutableStateOf("") }

    val wantToTryCount = remember(recipes) { recipes.count { it.wantToTry } }

    val filtered = remember(recipes, query, quickFilter, sortBy) {
        var list = recipes
        when (quickFilter) {
            "want-to-try" -> list = list.filter { it.wantToTry }
            "under30" -> list = list.filter { parseMinutes(it.totalTime) <= 30 }
            "top-rated" -> list = list.filter { (it.rating ?: 0f) >= 4f }
        }
        val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isNotEmpty()) {
            list = list.filter { rec ->
                val hay = "${rec.name} ${rec.description.orEmpty()} ${rec.categoriesText} ${rec.tagsText} ${rec.ingredientsJson.orEmpty()}".lowercase()
                tokens.all { tok ->
                    if (tok.startsWith("-") && tok.length > 1) {
                        !hay.contains(tok.removePrefix("-"))
                    } else {
                        hay.contains(tok)
                    }
                }
            }
        }
        when (sortBy) {
            RecipeSort.Name -> list.sortedBy { it.name.lowercase() }
            RecipeSort.Protein -> list.sortedByDescending { parseNum(it.protein) }
            RecipeSort.Calories -> list.sortedBy { val c = parseNum(it.calories); if (c <= 0) 99999.0 else c }
            RecipeSort.Time -> list.sortedBy { parseMinutes(it.totalTime) }
            RecipeSort.Rating -> list.sortedByDescending { it.rating ?: 0f }
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Recipe by URL") },
            text = {
                OutlinedTextField(
                    value = importUrlDraft,
                    onValueChange = { importUrlDraft = it },
                    label = { Text("https://...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.importUrl(importUrlDraft)
                        importUrlDraft = ""
                        showImportDialog = false
                    },
                    enabled = importUrlDraft.trim().startsWith("http"),
                ) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { showImportDialog = false }) { Text("Cancel") } },
        )
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Search + Import button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search ${recipes.size} recipes (-exclude)...") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear")
                        }
                    }
                },
            )
            FilledTonalButton(onClick = { showImportDialog = true }) {
                Icon(Icons.Outlined.Add, contentDescription = "Import URL", modifier = Modifier.size(18.dp))
                if (isExpanded) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Import")
                }
            }
        }

        // View switcher + Quick Tags + Sort pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RecipeViewMode.entries.forEach { mode ->
                FilterChip(
                    selected = viewMode == mode,
                    onClick = { viewMode = mode },
                    label = { Text(mode.label) },
                )
            }
            FilterChip(
                selected = quickFilter == "want-to-try",
                onClick = { quickFilter = if (quickFilter == "want-to-try") null else "want-to-try" },
                label = { Text("@want-to-try ($wantToTryCount)") },
            )
            FilterChip(
                selected = quickFilter == "under30",
                onClick = { quickFilter = if (quickFilter == "under30") null else "under30" },
                label = { Text("@under30") },
            )
            FilterChip(
                selected = quickFilter == "top-rated",
                onClick = { quickFilter = if (quickFilter == "top-rated") null else "top-rated" },
                label = { Text("@top-rated") },
            )
            RecipeSort.entries.forEach { s ->
                FilterChip(
                    selected = sortBy == s,
                    onClick = { sortBy = s },
                    label = { Text("Sort: ${s.label}") },
                )
            }
        }

        when (viewMode) {
            RecipeViewMode.Swipe -> {
                SwipeDiscoveryDeck(
                    recipes = filtered,
                    viewModel = viewModel,
                    isExpanded = isExpanded,
                    onOpenPlan = onOpenPlan,
                )
            }

            RecipeViewMode.Cards -> {
                if (isExpanded) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(filtered, key = { it.id }) { recipe ->
                            RecipeCardTile(recipe = recipe, viewModel = viewModel)
                        }
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(filtered, key = { it.id }) { recipe ->
                            RecipeCardTile(recipe = recipe, viewModel = viewModel)
                        }
                    }
                }
            }

            RecipeViewMode.Compact -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(filtered, key = { it.id }) { recipe ->
                        MiseCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.openRecipe(recipe.slug) },
                            padding = 8.dp,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                val img = viewModel.imageUrl(recipe.id, recipe.imageVersion)
                                if (img != null) {
                                    AsyncImage(
                                        model = img,
                                        contentDescription = recipe.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(6.dp)),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = recipe.name,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = listOfNotNull(
                                        recipe.protein?.takeIf { it.isNotBlank() }?.let { "${it}g P" },
                                        recipe.calories?.takeIf { it.isNotBlank() }?.let { "$it kcal" },
                                        recipe.totalTime?.takeIf { it.isNotBlank() },
                                    ).joinToString(" · ")
                                    if (meta.isNotBlank()) {
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                IconButton(onClick = { viewModel.toggleWantToTry(recipe.slug, recipe.wantToTry) }) {
                                    Icon(
                                        if (recipe.wantToTry) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkAdd,
                                        contentDescription = "Want to Try",
                                        tint = if (recipe.wantToTry) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipeCardTile(recipe: CachedRecipeEntity, viewModel: MiseViewModel) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { viewModel.openRecipe(recipe.slug) },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column {
            val img = viewModel.imageUrl(recipe.id, recipe.imageVersion)
            if (img != null) {
                AsyncImage(
                    model = img,
                    contentDescription = recipe.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = recipe.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        recipe.totalTime?.takeIf { it.isNotBlank() },
                        recipe.calories?.takeIf { it.isNotBlank() }?.let { "$it kcal" },
                        recipe.protein?.takeIf { it.isNotBlank() }?.let { "${it}g P" },
                        if (recipe.detailSynced) "Offline ✓" else null,
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                IconButton(onClick = { viewModel.toggleWantToTry(recipe.slug, recipe.wantToTry) }) {
                    Icon(
                        if (recipe.wantToTry) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkAdd,
                        contentDescription = "Want to Try",
                        tint = if (recipe.wantToTry) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwipeDiscoveryDeck(
    recipes: List<CachedRecipeEntity>,
    viewModel: MiseViewModel,
    isExpanded: Boolean,
    onOpenPlan: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 105.dp.toPx() }
    val flyOutPx = with(density) { 520.dp.toPx() }

    var index by remember(recipes.size) { mutableIntStateOf(0) }
    val history = remember { mutableStateListOf<Int>() }
    val sessionQueued = remember { mutableStateListOf<CachedRecipeEntity>() }
    var animatingOut by remember { mutableStateOf(false) }

    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }

    val current = recipes.getOrNull(index)
    val nextCard = recipes.getOrNull(index + 1)

    LaunchedEffect(index, recipes.size) {
        for (offset in 0..3) {
            val target = recipes.getOrNull(index + offset)
            if (target != null && !target.detailSynced) {
                viewModel.prefetchRecipeDetail(target.slug)
            }
        }
    }

    fun flingCard(direction: Int, action: () -> Unit) {
        if (animatingOut) return
        animatingOut = true
        scope.launch {
            offsetX.animateTo(direction * flyOutPx, animationSpec = tween(durationMillis = 200))
            action()
            history.add(index)
            index++
            offsetX.snapTo(0f)
            offsetY.snapTo(0f)
            animatingOut = false
        }
    }

    fun doPass() {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        flingCard(-1) {}
    }

    fun doWant(rec: CachedRecipeEntity) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        flingCard(1) {
            if (!rec.wantToTry) viewModel.toggleWantToTry(rec.slug, false)
            if (sessionQueued.none { it.id == rec.id }) sessionQueued.add(0, rec)
        }
    }

    fun doTonight(rec: CachedRecipeEntity) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        flingCard(1) {
            viewModel.addMealPlan(LocalDate.now().toString(), "dinner", rec.id, rec.name)
            if (sessionQueued.none { it.id == rec.id }) sessionQueued.add(0, rec)
        }
    }

    val dragProgress = (abs(offsetX.value) / swipeThresholdPx).coerceIn(0f, 1f)

    val deckStage: @Composable (Modifier) -> Unit = { mod ->
        Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (current == null) {
                MiseCard(modifier = Modifier.fillMaxWidth().weight(1f), padding = 24.dp) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text("Reviewed all ${recipes.size} recipes", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(onClick = { index = 0; history.clear() }) { Text("Start Over") }
                    }
                }
            } else {
                // 2-Card Physics Stack (back card scales up smoothly as you drag the top card!)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    if (nextCard != null) {
                        key(nextCard.id) {
                            val backScale = 0.94f + (0.06f * dragProgress)
                            val backAlpha = 0.72f + (0.28f * dragProgress)
                            SwipeRecipeCardBody(
                                recipe = nextCard,
                                cardIndex = index + 2,
                                total = recipes.size,
                                viewModel = viewModel,
                                keepAlpha = 0f,
                                passAlpha = 0f,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = backScale
                                        scaleY = backScale
                                        alpha = backAlpha
                                    },
                                onOpenRecipe = {},
                            )
                        }
                    }

                    key(current.id) {
                        val keepAlpha = ((offsetX.value - 24f) / swipeThresholdPx).coerceIn(0f, 1f)
                        val passAlpha = ((-offsetX.value - 24f) / swipeThresholdPx).coerceIn(0f, 1f)

                        SwipeRecipeCardBody(
                            recipe = current,
                            cardIndex = index + 1,
                            total = recipes.size,
                            viewModel = viewModel,
                            keepAlpha = keepAlpha,
                            passAlpha = passAlpha,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    translationX = offsetX.value
                                    translationY = offsetY.value * 0.25f
                                    rotationZ = (offsetX.value / 24f).coerceIn(-14f, 14f)
                                }
                                .pointerInput(current.id) {
                                    val velocityTracker = VelocityTracker()
                                    detectDragGestures(
                                        onDragStart = { velocityTracker.resetTracking() },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                                            if (!animatingOut) {
                                                scope.launch {
                                                    offsetX.snapTo(offsetX.value + dragAmount.x)
                                                    offsetY.snapTo(offsetY.value + dragAmount.y)
                                                }
                                            }
                                        },
                                        onDragEnd = {
                                            if (animatingOut) return@detectDragGestures
                                            val vx = velocityTracker.calculateVelocity().x
                                            when {
                                                offsetX.value > swipeThresholdPx || vx > 750f -> doWant(current)
                                                offsetX.value < -swipeThresholdPx || vx < -750f -> doPass()
                                                else -> {
                                                    scope.launch {
                                                        launch { offsetX.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)) }
                                                        launch { offsetY.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)) }
                                                    }
                                                }
                                            }
                                        },
                                        onDragCancel = {
                                            scope.launch {
                                                launch { offsetX.animateTo(0f, spring()) }
                                                launch { offsetY.animateTo(0f, spring()) }
                                            }
                                        },
                                    )
                                },
                            onOpenRecipe = { viewModel.openRecipe(current.slug) },
                        )
                    }
                }

                // Fixed bottom action dock (never scrolls or fights drag!)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            if (history.isNotEmpty() && !animatingOut) {
                                index = history.removeAt(history.lastIndex)
                                scope.launch {
                                    offsetX.snapTo(0f)
                                    offsetY.snapTo(0f)
                                }
                            }
                        },
                        enabled = history.isNotEmpty() && !animatingOut,
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo")
                    }
                    OutlinedButton(onClick = { doPass() }, enabled = !animatingOut) { Text("✕ Pass") }
                    FilledTonalButton(onClick = { doTonight(current) }, enabled = !animatingOut) { Text("Tonight") }
                    Button(onClick = { doWant(current) }, enabled = !animatingOut) { Text("Want →") }
                }
            }
        }
    }

    val queueContent: @Composable (Modifier) -> Unit = { mod ->
        MiseCard(modifier = mod) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "QUEUED TO PLAN (${sessionQueued.size})",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                if (sessionQueued.isNotEmpty()) {
                    TextButton(onClick = onOpenPlan) { Text("Assign Dates →") }
                }
            }
            if (sessionQueued.isEmpty()) {
                Text(
                    text = "Swipe right on dishes you want to make this week. They'll stack here ready for your Meal Planner.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Spacer(modifier = Modifier.height(6.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(sessionQueued, key = { it.id }) { rec ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.openRecipe(rec.slug) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val img = viewModel.imageUrl(rec.id, rec.imageVersion)
                            if (img != null) {
                                AsyncImage(
                                    model = img,
                                    contentDescription = rec.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(38.dp).clip(RoundedCornerShape(6.dp)),
                                )
                            }
                            Text(
                                text = rec.name,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { sessionQueued.remove(rec) }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (isExpanded) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            deckStage(Modifier.weight(1.25f).fillMaxHeight())
            queueContent(Modifier.weight(0.75f).fillMaxHeight())
        }
    } else {
        deckStage(Modifier.fillMaxSize())
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwipeRecipeCardBody(
    recipe: CachedRecipeEntity,
    cardIndex: Int,
    total: Int,
    viewModel: MiseViewModel,
    keepAlpha: Float,
    passAlpha: Float,
    modifier: Modifier = Modifier,
    onOpenRecipe: () -> Unit,
) {
    val ingredients = remember(recipe.ingredientsJson) { viewModel.decodeIngredients(recipe) }
    val borderColor = when {
        keepAlpha > 0.15f -> Color(0xFF16A34A).copy(alpha = 0.4f + keepAlpha * 0.6f)
        passAlpha > 0.15f -> Color(0xFFDC2626).copy(alpha = 0.4f + passAlpha * 0.6f)
        else -> MaterialTheme.colorScheme.outline
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (keepAlpha > 0.15f || passAlpha > 0.15f) 2.dp else 1.dp, borderColor),
        shadowElevation = 2.dp,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Full-bleed Hero Photo with Title Gradient Overlay
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.15f)
                    .clickable(onClick = onOpenRecipe),
            ) {
                val img = viewModel.imageUrl(recipe.id, recipe.imageVersion)
                if (img != null) {
                    AsyncImage(
                        model = img,
                        contentDescription = recipe.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                }

                // Bottom scrim for legible title
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xCC0B0D10)),
                            ),
                        ),
                )

                // Counter pill
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xB80B0D10))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "$cardIndex / $total",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }

                // WANT TO TRY stamp
                if (keepAlpha > 0.05f) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(18.dp)
                            .rotate(-12f)
                            .alpha(keepAlpha),
                        color = Color(0xEBFFFFFF),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(2.5.dp, Color(0xFF16A34A)),
                    ) {
                        Text(
                            text = "WANT TO TRY",
                            color = Color(0xFF16A34A),
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }

                // PASS stamp
                if (passAlpha > 0.05f) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(18.dp)
                            .rotate(12f)
                            .alpha(passAlpha),
                        color = Color(0xEBFFFFFF),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(2.5.dp, Color(0xFFDC2626)),
                    ) {
                        Text(
                            text = "PASS",
                            color = Color(0xFFDC2626),
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }

                // Title & meta anchored cleanly over bottom scrim
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp),
                ) {
                    Text(
                        text = recipe.name,
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        recipe.totalTime?.takeIf { it.isNotBlank() },
                        recipe.calories?.takeIf { it.isNotBlank() }?.let { "$it kcal" },
                        recipe.protein?.takeIf { it.isNotBlank() }?.let { "${it}g P" },
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            color = Color(0xFFFFB284),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }

            // Compact scannable Ingredients footer (zero scroll conflict!)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (ingredients.isNotEmpty()) {
                    Text(
                        text = "INGREDIENTS (${ingredients.size})",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        maxLines = 2,
                    ) {
                        ingredients.take(6).forEach { ing ->
                            val label = ing.food?.name ?: ing.display ?: ing.note ?: ""
                            if (label.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        if (ingredients.size > 6) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color.Transparent,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            ) {
                                Text(
                                    text = "+${ingredients.size - 6} more",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = recipe.description?.takeIf { it.isNotBlank() } ?: "Tap photo to view full recipe",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
