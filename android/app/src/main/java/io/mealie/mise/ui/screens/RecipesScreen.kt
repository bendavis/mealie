package io.mealie.mise.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.mealie.mise.data.local.CachedRecipeEntity
import io.mealie.mise.ui.MiseViewModel
import java.time.LocalDate

private enum class RecipeViewMode(val label: String) {
    Cards("Cards"),
    Compact("List"),
    Swipe("Swipe"),
}

private fun parseMinutes(raw: String?): Int {
    if (raw.isNullOrBlank()) return 9999
    val h = Regex("(\\d+)\\s*h", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    val m = Regex("(\\d+)\\s*m", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    if (h > 0 || m > 0) return h * 60 + m
    return Regex("(\\d+)").find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 9999
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipesScreen(viewModel: MiseViewModel) {
    val recipes by viewModel.recipes.collectAsState()
    var query by remember { mutableStateOf("") }
    var viewMode by remember { mutableStateOf(RecipeViewMode.Cards) }
    var quickFilter by remember { mutableStateOf<String?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importUrlDraft by remember { mutableStateOf("") }

    val wantToTryCount = remember(recipes) { recipes.count { it.wantToTry } }

    val filtered = remember(recipes, query, quickFilter) {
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
        list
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
                ) {
                    Text("Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            },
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
            }
        }

        // Quick Tags + View Mode Switcher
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
        }

        when (viewMode) {
            RecipeViewMode.Swipe -> {
                SwipeDiscoveryDeck(recipes = filtered, viewModel = viewModel)
            }

            RecipeViewMode.Cards -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(filtered, key = { it.id }) { recipe ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.openRecipe(recipe.slug) },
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
                                            .height(155.dp),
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
                }
            }

            RecipeViewMode.Compact -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(filtered, key = { it.id }) { recipe ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.openRecipe(recipe.slug) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwipeDiscoveryDeck(
    recipes: List<CachedRecipeEntity>,
    viewModel: MiseViewModel,
) {
    var index by remember(recipes.size) { mutableIntStateOf(0) }
    val history = remember { mutableStateListOf<Int>() }
    val current = recipes.getOrNull(index)

    // Background prefetch current + next 2 recipe details so ingredients always appear on Swipe cards!
    LaunchedEffect(index, recipes.size) {
        for (offset in 0..2) {
            val target = recipes.getOrNull(index + offset)
            if (target != null && !target.detailSynced) {
                viewModel.prefetchRecipeDetail(target.slug)
            }
        }
    }

    if (current == null) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Reviewed all ${recipes.size} recipes", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = { index = 0; history.clear() }) { Text("Start Over") }
            }
        }
        return
    }

    val ingredients = remember(current.ingredientsJson) { viewModel.decodeIngredients(current) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column {
            val img = viewModel.imageUrl(current.id, current.imageVersion)
            if (img != null) {
                AsyncImage(
                    model = img,
                    contentDescription = current.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clickable { viewModel.openRecipe(current.slug) },
                )
            }
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = current.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { viewModel.openRecipe(current.slug) },
                    )
                    Text(
                        text = "${index + 1} / ${recipes.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                val meta = listOfNotNull(
                    current.totalTime?.takeIf { it.isNotBlank() },
                    current.calories?.takeIf { it.isNotBlank() }?.let { "$it kcal" },
                    current.protein?.takeIf { it.isNotBlank() }?.let { "${it}g P" },
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(meta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }

                if (ingredients.isNotEmpty()) {
                    Text(
                        text = "INGREDIENTS (${ingredients.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ingredients.take(8).forEach { ing ->
                            val label = ing.food?.name ?: ing.display ?: ing.note ?: ""
                            if (label.isNotBlank()) {
                                AssistChip(onClick = {}, label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                            }
                        }
                        if (ingredients.size > 8) {
                            AssistChip(onClick = { viewModel.openRecipe(current.slug) }, label = { Text("+${ingredients.size - 8} more") })
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            if (history.isNotEmpty()) {
                                index = history.removeAt(history.lastIndex)
                            }
                        },
                        enabled = history.isNotEmpty(),
                    ) {
                        Icon(Icons.Outlined.Undo, contentDescription = "Undo")
                    }
                    OutlinedButton(onClick = { history.add(index); index++ }) {
                        Text("Pass")
                    }
                    FilledTonalButton(
                        onClick = {
                            viewModel.addMealPlan(LocalDate.now().toString(), "dinner", current.id, current.name)
                            history.add(index)
                            index++
                        },
                    ) {
                        Text("Tonight")
                    }
                    Button(
                        onClick = {
                            if (!current.wantToTry) viewModel.toggleWantToTry(current.slug, false)
                            history.add(index)
                            index++
                        },
                    ) {
                        Text("Want")
                    }
                }
            }
        }
    }
}
