package io.mealie.mise.ui

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.mealie.mise.data.local.CachedRecipeEntity
import java.time.LocalDate
import kotlin.math.roundToInt

private enum class MiseTab(val label: String) {
    Home("Home"),
    Recipes("Recipes"),
    Plan("Plan"),
    Lists("Lists"),
    More("More"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MiseApp(
    viewModel: MiseViewModel,
    sharedImportUrl: String? = null,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var importBanner by remember(sharedImportUrl) { mutableStateOf(sharedImportUrl) }
    var recipeQuery by remember { mutableStateOf("") }
    var selectedStore by remember { mutableStateOf("All") }
    var storeMode by remember { mutableStateOf(false) }

    val recipes by viewModel.recipes.collectAsState()
    val shoppingItems by viewModel.shoppingItems.collectAsState()
    val mealPlans by viewModel.mealPlans.collectAsState()
    val pantryItems by viewModel.pantryItems.collectAsState()
    val savedUrl by viewModel.serverUrl.collectAsState()
    val savedToken by viewModel.apiToken.collectAsState()
    val statusMsg by viewModel.statusMessage.collectAsState()
    val aiReply by viewModel.aiReply.collectAsState()
    val syncing by viewModel.syncing.collectAsState()
    val downloadProgress by viewModel.offlineDownloadProgress.collectAsState()
    val activeRecipe by viewModel.activeRecipe.collectAsState()
    val loadingDetail by viewModel.loadingDetail.collectAsState()

    var draftUrl by remember(savedUrl) { mutableStateOf(savedUrl) }
    var draftToken by remember(savedToken) { mutableStateOf(savedToken) }
    var draftEmail by remember { mutableStateOf("") }
    var draftPassword by remember { mutableStateOf("") }
    var aiPrompt by remember { mutableStateOf("") }

    // If a recipe is open, show full Recipe Detail + Cook Mode screen
    if (activeRecipe != null || loadingDetail) {
        RecipeDetailScreen(
            recipe = activeRecipe,
            loading = loadingDetail,
            viewModel = viewModel,
            onBack = { viewModel.closeRecipe() },
        )
        return
    }

    val tabs = MiseTab.entries
    val todayIso = remember { LocalDate.now().toString() }
    val tonightMeal = remember(mealPlans, todayIso) {
        mealPlans.firstOrNull { it.date == todayIso && it.entryType == "dinner" }
            ?: mealPlans.firstOrNull { it.date == todayIso }
    }
    val lowPantry = remember(pantryItems) { pantryItems.filter { it.status == "low" } }
    val downloadedCount = remember(recipes) { recipes.count { it.detailSynced } }
    val pendingSyncCount = remember(shoppingItems) { shoppingItems.count { it.pendingSync } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "M/ ${tabs[selectedTab].label}",
                        fontWeight = FontWeight.Bold,
                    )
                },
                actions = {
                    IconButton(onClick = { viewModel.syncNow() }, enabled = !syncing) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Sync now")
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { idx, tab ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = {
                            val icon = when (tab) {
                                MiseTab.Home -> Icons.Outlined.Home
                                MiseTab.Recipes -> Icons.Outlined.MenuBook
                                MiseTab.Plan -> Icons.Outlined.CalendarMonth
                                MiseTab.Lists -> Icons.Outlined.ShoppingCart
                                MiseTab.More -> Icons.Outlined.MoreHoriz
                            }
                            Icon(icon, contentDescription = tab.label)
                        },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!importBanner.isNullOrBlank()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Shared Recipe URL Detected",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = importBanner.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                viewModel.importUrl(importBanner.orEmpty())
                                importBanner = null
                            },
                        ) {
                            Text("Import to Mealie")
                        }
                    }
                }
            }

            if (downloadProgress != null) {
                val (done, total) = downloadProgress!!
                LinearProgressIndicator(
                    progress = { if (total > 0) done.toFloat() / total.toFloat() else 0f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (statusMsg.isNotBlank()) {
                Text(
                    text = statusMsg,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            when (tabs[selectedTab]) {
                MiseTab.Home -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Card 1: Tonight's Dinner
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "TONIGHT'S DINNER",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                if (tonightMeal != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        val img = viewModel.imageUrl(tonightMeal.recipeId, tonightMeal.recipeImage)
                                        if (img != null) {
                                            AsyncImage(
                                                model = img,
                                                contentDescription = tonightMeal.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(72.dp)
                                                    .clip(RoundedCornerShape(8.dp)),
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = tonightMeal.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            if (!tonightMeal.recipeSlug.isNullOrBlank()) {
                                                Button(onClick = { viewModel.openRecipe(tonightMeal.recipeSlug) }) {
                                                    Text("Open & Cook")
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "Nothing planned for tonight",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = "${recipes.size} recipes cached ($downloadedCount full offline)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        // Card 2: Shopping Lists Summary
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedTab = 3 },
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "SHOPPING LISTS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                val remaining = shoppingItems.count { !it.checked }
                                Text(
                                    text = "$remaining items to buy",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (pendingSyncCount > 0) {
                                    Text(
                                        text = "$pendingSyncCount offline check-offs queued to sync",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }

                        // Card 3: Pantry Restock Radar
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "PANTRY RESTOCK RADAR",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                if (lowPantry.isEmpty()) {
                                    Text(
                                        text = if (pantryItems.isEmpty()) "Sync to load your Pantry status" else "All ${pantryItems.size} pantry staples stocked",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                } else {
                                    lowPantry.take(5).forEach { p ->
                                        Text(
                                            text = "• ${p.name} (Low)",
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                    }
                                }
                            }
                        }

                        if (recipes.isEmpty()) {
                            Button(
                                onClick = { selectedTab = 4 },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Connect to Mealie Server")
                            }
                        }
                    }
                }

                MiseTab.Recipes -> {
                    OutlinedTextField(
                        value = recipeQuery,
                        onValueChange = { recipeQuery = it },
                        label = { Text("Search ${recipes.size} recipes (supports -exclude)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    val filtered = remember(recipes, recipeQuery) {
                        val tokens = recipeQuery.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
                        if (tokens.isEmpty()) {
                            recipes
                        } else {
                            recipes.filter { rec ->
                                val hay = "${rec.name} ${rec.description.orEmpty()} ${rec.ingredientsJson.orEmpty()}".lowercase()
                                tokens.all { tok ->
                                    if (tok.startsWith("-") && tok.length > 1) {
                                        !hay.contains(tok.removePrefix("-"))
                                    } else {
                                        hay.contains(tok)
                                    }
                                }
                            }
                        }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filtered, key = { it.id }) { recipe ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.openRecipe(recipe.slug) },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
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
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(8.dp)),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = recipe.name,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val meta = listOfNotNull(
                                            recipe.totalTime?.takeIf { it.isNotBlank() },
                                            recipe.calories?.takeIf { it.isNotBlank() }?.let { "$it kcal" },
                                            if (recipe.detailSynced) "Offline ✓" else null,
                                        ).joinToString(" · ")
                                        if (meta.isNotBlank()) {
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    IconButton(onClick = { viewModel.addWantToTry(recipe.slug) }) {
                                        Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Want to Try")
                                    }
                                }
                            }
                        }
                    }
                }

                MiseTab.Plan -> {
                    if (mealPlans.isEmpty()) {
                        Text("No upcoming meals cached.", style = MaterialTheme.typography.titleMedium)
                        Button(onClick = { viewModel.syncNow() }, enabled = !syncing) {
                            Text(if (syncing) "Syncing..." else "Sync Meal Plan")
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(mealPlans, key = { it.id }) { entry ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !entry.recipeSlug.isNullOrBlank()) {
                                            entry.recipeSlug?.let { viewModel.openRecipe(it) }
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        val img = viewModel.imageUrl(entry.recipeId, entry.recipeImage)
                                        if (img != null) {
                                            AsyncImage(
                                                model = img,
                                                contentDescription = entry.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(52.dp)
                                                    .clip(RoundedCornerShape(8.dp)),
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${entry.date} · ${entry.entryType.uppercase()}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            Text(
                                                text = entry.title,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                        if (entry.cooked) {
                                            Icon(
                                                Icons.Outlined.CheckCircle,
                                                contentDescription = "Cooked",
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                MiseTab.Lists -> {
                    val stores = remember(shoppingItems) {
                        listOf("All") + shoppingItems.map { it.storeName }.distinct().sorted()
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (pendingSyncCount > 0) "Lists ($pendingSyncCount queued)" else "Shopping Lists",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Store Mode", style = MaterialTheme.typography.labelMedium)
                            Spacer(modifier = Modifier.width(6.dp))
                            Switch(checked = storeMode, onCheckedChange = { storeMode = it })
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        stores.forEach { st ->
                            FilterChip(
                                selected = selectedStore == st,
                                onClick = { selectedStore = st },
                                label = { Text(st) },
                            )
                        }
                    }
                    val visibleItems = shoppingItems.filter { item ->
                        (!storeMode || !item.checked) && (selectedStore == "All" || item.storeName == selectedStore)
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(visibleItems, key = { it.id }) { item ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.toggleShoppingItem(item, !item.checked) },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = item.checked,
                                        onCheckedChange = { checked ->
                                            viewModel.toggleShoppingItem(item, checked)
                                        },
                                    )
                                    Column(modifier = Modifier.weight(1f).padding(start = 6.dp)) {
                                        Text(item.display, fontWeight = FontWeight.Medium)
                                        Text(
                                            text = if (item.pendingSync) "${item.storeName} · Pending sync" else item.storeName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                MiseTab.More -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Mealie Server", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = draftUrl,
                            onValueChange = { draftUrl = it },
                            label = { Text("Server URL (e.g. https://mealie.davis.ninja)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )

                        Text("Sign in with Email & Password", style = MaterialTheme.typography.labelLarge)
                        OutlinedTextField(
                            value = draftEmail,
                            onValueChange = { draftEmail = it },
                            label = { Text("Email or Username") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = draftPassword,
                            onValueChange = { draftPassword = it },
                            label = { Text("Password") },
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        Button(
                            onClick = { viewModel.loginWithPassword(draftUrl, draftEmail, draftPassword) },
                            enabled = !syncing && draftEmail.isNotBlank() && draftPassword.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (syncing) "Signing in..." else "Sign In & Sync")
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                        Text("Or paste API Token", style = MaterialTheme.typography.labelLarge)
                        OutlinedTextField(
                            value = draftToken,
                            onValueChange = { draftToken = it },
                            label = { Text("API Token") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        OutlinedButton(
                            onClick = { viewModel.saveAndSync(draftUrl, draftToken) },
                            enabled = !syncing,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Save Token & Sync")
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                        Text(
                            text = "Offline Library ($downloadedCount / ${recipes.size} full recipes cached)",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Button(
                            onClick = { viewModel.downloadAllOffline() },
                            enabled = !syncing && recipes.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.CloudDownload, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Download All Recipes for Offline")
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                        Text("Ask Kitchen Assistant", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(
                            value = aiPrompt,
                            onValueChange = { aiPrompt = it },
                            label = { Text("Ask Mealie AI...") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        OutlinedButton(
                            onClick = { viewModel.askAi(aiPrompt) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Ask")
                        }
                        if (aiReply.isNotBlank()) {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Text(aiReply, modifier = Modifier.padding(12.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecipeDetailScreen(
    recipe: CachedRecipeEntity?,
    loading: Boolean,
    viewModel: MiseViewModel,
    onBack: () -> Unit,
) {
    var scale by remember { mutableDoubleStateOf(1.0) }
    var cookMode by remember { mutableStateOf(false) }
    val checkedIngredients = remember(recipe?.id) { mutableStateMapOf<Int, Boolean>() }

    // Keep screen awake when Cook Mode is enabled
    val context = LocalContext.current
    DisposableEffect(cookMode) {
        val window = (context as? Activity)?.window
        if (cookMode) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val ingredients = remember(recipe) { viewModel.decodeIngredients(recipe) }
    val instructions = remember(recipe) { viewModel.decodeInstructions(recipe) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = recipe?.name ?: "Loading...",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    FilterChip(
                        selected = cookMode,
                        onClick = { cookMode = !cookMode },
                        label = { Text(if (cookMode) "Awake" else "Cook") },
                        leadingIcon = { Icon(Icons.Outlined.LocalFireDepartment, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                },
            )
        },
    ) { innerPadding ->
        if (loading && recipe == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        if (recipe == null) return@Scaffold

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                val img = viewModel.imageUrl(recipe.id, recipe.imageVersion)
                if (img != null) {
                    AsyncImage(
                        model = img,
                        contentDescription = recipe.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                }
            }
            item {
                Text(recipe.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                val meta = listOfNotNull(
                    recipe.totalTime?.takeIf { it.isNotBlank() },
                    recipe.recipeYield?.takeIf { it.isNotBlank() },
                    recipe.calories?.takeIf { it.isNotBlank() }?.let { "$it kcal" },
                    recipe.protein?.takeIf { it.isNotBlank() }?.let { "${it}g P" },
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(meta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                if (!recipe.description.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(recipe.description, style = MaterialTheme.typography.bodyMedium)
                }
            }
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Scale:", style = MaterialTheme.typography.labelLarge)
                    listOf(0.5 to "½×", 1.0 to "1×", 2.0 to "2×").forEach { (factor, label) ->
                        FilterChip(
                            selected = scale == factor,
                            onClick = { scale = factor },
                            label = { Text(label) },
                        )
                    }
                }
            }
            item {
                Text(
                    text = "Ingredients (${ingredients.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            itemsIndexed(ingredients) { idx, ing ->
                val checked = checkedIngredients[idx] == true
                val qty = ing.quantity?.takeIf { it > 0.0 }?.let { it * scale }
                val qtyStr = qty?.let {
                    if (it == it.roundToInt().toDouble()) it.roundToInt().toString() else String.format("%.2f", it).trimEnd('0').trimEnd('.')
                }
                val text = if (qtyStr != null && (ing.unit?.name != null || ing.food?.name != null)) {
                    listOfNotNull(qtyStr, ing.unit?.name, ing.food?.name, ing.note?.takeIf { it.isNotBlank() }).joinToString(" ")
                } else {
                    ing.display ?: ing.note ?: ing.originalText ?: ing.food?.name ?: ""
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { checkedIngredients[idx] = !checked }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { checkedIngredients[idx] = it },
                    )
                    Text(text = text, style = MaterialTheme.typography.bodyMedium)
                }
            }
            item {
                HorizontalDivider()
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Instructions (${instructions.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            itemsIndexed(instructions) { idx, step ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = if (!step.title.isNullOrBlank()) "STEP ${idx + 1} · ${step.title}" else "STEP ${idx + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = step.text,
                            style = if (cookMode) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}
