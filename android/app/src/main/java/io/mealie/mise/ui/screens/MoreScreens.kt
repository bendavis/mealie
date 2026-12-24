package io.mealie.mise.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.pm.PackageInfoCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.mealie.mise.ui.MiseViewModel
import io.mealie.mise.ui.theme.MiseAccent
import kotlin.math.roundToInt

enum class MoreSection(val label: String) {
    Pantry("Pantry"),
    Timeline("Timeline"),
    AskAi("Ask AI"),
    Settings("Settings"),
}

@Composable
fun MoreScreen(
    viewModel: MiseViewModel,
    initialSection: MoreSection = MoreSection.Pantry,
) {
    var section by remember(initialSection) { mutableStateOf(initialSection) }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MoreSection.entries.forEach { s ->
                FilterChip(
                    selected = section == s,
                    onClick = { section = s },
                    label = { Text(s.label) },
                )
            }
        }

        when (section) {
            MoreSection.Pantry -> PantrySection(viewModel)
            MoreSection.Timeline -> TimelineSection(viewModel)
            MoreSection.AskAi -> AskAiSection(viewModel)
            MoreSection.Settings -> SettingsSection(viewModel)
        }
    }
}

@Composable
private fun PantrySection(viewModel: MiseViewModel) {
    val pantryItems by viewModel.pantryItems.collectAsState()
    val allFoods by viewModel.allFoods.collectAsState()
    val shoppingLists by viewModel.shoppingLists.collectAsState()

    LaunchedEffect(Unit) { viewModel.loadAllFoods() }

    var filter by remember { mutableStateOf("all") }
    var searchFood by remember { mutableStateOf("") }
    var restockedIds by remember { mutableStateOf(setOf<String>()) }
    var showBarcodeDialog by rememberSaveable { mutableStateOf(false) }

    val inStockCount = remember(pantryItems) { pantryItems.count { it.status == "in_stock" } }
    val lowCount = remember(pantryItems) { pantryItems.count { it.status == "low" } }
    val visible = remember(pantryItems, filter) {
        when (filter) {
            "in_stock" -> pantryItems.filter { it.status == "in_stock" }
            "low" -> pantryItems.filter { it.status == "low" }
            else -> pantryItems
        }
    }

    val pantryIds = remember(pantryItems) { pantryItems.map { it.foodId }.toSet() }
    val foodSuggestions = remember(allFoods, pantryIds, searchFood) {
        if (searchFood.trim().length < 2) emptyList()
        else allFoods.filter { it.id !in pantryIds && it.name.contains(searchFood.trim(), ignoreCase = true) }.take(6)
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = filter == "all", onClick = { filter = "all" }, label = { Text("All (${pantryItems.size})") })
            FilterChip(selected = filter == "in_stock", onClick = { filter = "in_stock" }, label = { Text("In Stock ($inStockCount)") })
            FilterChip(selected = filter == "low", onClick = { filter = "low" }, label = { Text("Low ($lowCount)") })
        }

        OutlinedButton(
            onClick = { showBarcodeDialog = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Scan Barcode")
        }
        if (showBarcodeDialog) {
            PantryBarcodeDialog(viewModel, onDismiss = { showBarcodeDialog = false }) {
                filter = "all"
                showBarcodeDialog = false
            }
        }

        OutlinedTextField(
            value = searchFood,
            onValueChange = { searchFood = it },
            label = { Text("Search foods to add to Pantry...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        if (foodSuggestions.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(8.dp)) {
                    foodSuggestions.forEach { f ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.setPantryStatus(f.id, f.name, "in_stock")
                                    searchFood = ""
                                }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(f.name)
                            Text("+ Add", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (visible.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = if (pantryItems.isEmpty()) "Your pantry is empty. Search above to add staples."
                        else if (filter == "low") "Nothing is marked Running Low right now."
                        else "No pantry items match this filter.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (pantryItems.isNotEmpty() && filter != "all") {
                        TextButton(onClick = { filter = "all" }) { Text("Show All (${pantryItems.size})") }
                    }
                }
            }
        } else {
            val defaultList = shoppingLists.firstOrNull()
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(visible, key = { it.foodId }) { item ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(item.name, fontWeight = FontWeight.SemiBold)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilterChip(
                                    selected = item.status == "in_stock",
                                    onClick = { viewModel.setPantryStatus(item.foodId, item.name, "in_stock") },
                                    label = { Text("In Stock") },
                                )
                                FilterChip(
                                    selected = item.status == "low",
                                    onClick = { viewModel.setPantryStatus(item.foodId, item.name, "low") },
                                    label = { Text("Low") },
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { viewModel.setPantryStatus(item.foodId, item.name, "out") },
                                    label = { Text("Out") },
                                )
                                if (item.status == "low" && defaultList != null) {
                                    val added = item.foodId in restockedIds
                                    FilledTonalButton(
                                        onClick = {
                                            viewModel.addShoppingItem(defaultList.id, defaultList.name, item.name, item.foodId)
                                            restockedIds = restockedIds + item.foodId
                                        },
                                        enabled = !added,
                                    ) {
                                        Text(if (added) "Added ✓" else "+ List")
                                    }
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
private fun TimelineSection(viewModel: MiseViewModel) {
    val stats by viewModel.timelineStats.collectAsState()
    val events by viewModel.timelineEvents.collectAsState()
    var hideSystem by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) { viewModel.loadTimeline() }

    val visibleEvents = remember(events, hideSystem) {
        if (hideSystem) events.filter { it.eventType != "system" } else events
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (stats != null) {
            val s = stats!!
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("CULINARY ANALYTICS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("Cooked YTD", style = MaterialTheme.typography.labelSmall)
                                Text("${s.mealsCookedYtd}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            }
                            Column {
                                Text("Coverage", style = MaterialTheme.typography.labelSmall)
                                Text("${s.libraryCoveragePct.toInt()}%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            }
                            Column {
                                Text("Variety", style = MaterialTheme.typography.labelSmall)
                                Text("${s.varietyScorePct.toInt()}%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (s.avgCalories > 0) {
                            Text(
                                text = "Avg: ${s.avgCalories.roundToInt()} kcal · ${String.format("%.1f", s.avgProteinG)}g protein · ~$${String.format("%.2f", s.avgCostPerServingUsd)}/serving",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (s.hallOfFame.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("ROTATION HALL OF FAME", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            s.hallOfFame.take(5).forEach { h ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { if (h.slug.isNotBlank()) viewModel.openRecipe(h.slug) }
                                        .padding(vertical = 3.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(h.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${h.cookCount}×", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("COOKING LOG (${visibleEvents.size})", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                FilterChip(
                    selected = hideSystem,
                    onClick = { hideSystem = !hideSystem },
                    label = { Text(if (hideSystem) "System Hidden" else "Hide System") },
                )
            }
        }

        items(visibleEvents, key = { it.id }) { ev ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(ev.timestamp.take(10), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(ev.subject, fontWeight = FontWeight.SemiBold)
                    if (!ev.message.isNullOrBlank()) {
                        Text(ev.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun AskAiSection(viewModel: MiseViewModel) {
    val messages by viewModel.chatMessages.collectAsState()
    val loading by viewModel.chatLoading.collectAsState()
    var input by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text("Kitchen Assistant", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            if (messages.isNotEmpty()) {
                TextButton(onClick = { viewModel.resetChat() }) { Text("New Chat") }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (messages.isEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Ask about your recipes, meal plan, pantry, or shopping lists:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        listOf(
                            "What can I cook tonight with my pantry?",
                            "What high-protein dinners do I have?",
                            "What's on my shopping lists?",
                        ).forEach { prompt ->
                            OutlinedButton(
                                onClick = { viewModel.sendChat(prompt, "mobile") },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(prompt)
                            }
                        }
                    }
                }
            }
            items(messages) { msg ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (msg.isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    ),
                ) {
                    Text(
                        text = msg.text,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (loading) {
                item {
                    Text("Thinking...", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Ask Mealie AI...") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    viewModel.sendChat(input, "mobile")
                    input = ""
                },
                enabled = input.isNotBlank() && !loading,
            ) {
                Icon(Icons.Outlined.Send, contentDescription = "Send", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun SettingsSection(viewModel: MiseViewModel) {
    val savedUrl by viewModel.serverUrl.collectAsState()
    val savedToken by viewModel.apiToken.collectAsState()
    val syncing by viewModel.syncing.collectAsState()
    val recipes by viewModel.recipes.collectAsState()
    val accent by viewModel.accent.collectAsState()
    val darkModePref by viewModel.darkModePref.collectAsState()

    var draftUrl by remember(savedUrl) { mutableStateOf(savedUrl) }
    var draftToken by remember(savedToken) { mutableStateOf(savedToken) }
    var draftEmail by remember { mutableStateOf("") }
    var draftPassword by remember { mutableStateOf("") }

    val downloadedCount = remember(recipes) { recipes.count { it.detailSynced } }
    val context = LocalContext.current
    val appVersion = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }
            .map { "Mise ${it.versionName} (build ${PackageInfoCompat.getLongVersionCode(it)})" }
            .getOrDefault("Mise")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(appVersion, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Appearance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (id, lbl) ->
                FilterChip(
                    selected = darkModePref == id,
                    onClick = { viewModel.setDarkMode(id) },
                    label = { Text(lbl) },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MiseAccent.entries.forEach { acc ->
                FilterChip(
                    selected = accent == acc,
                    onClick = { viewModel.setAccent(acc) },
                    label = { Text(acc.label) },
                )
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        Text("Offline Cache ($downloadedCount / ${recipes.size} full recipes)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Mise automatically syncs on launch and resume. Tap below to pre-download every recipe's full ingredients and instructions for airplane mode.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        Text(
            "Normal syncs only fetch recipes changed since the last sync. Use a full refresh if recipes deleted on the server still show here.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
            onClick = { viewModel.fullResync() },
            enabled = !syncing,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.Sync, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Full Library Refresh")
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        Text("Mealie Server Connection", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = draftUrl,
            onValueChange = { draftUrl = it },
            label = { Text("Server URL") },
            placeholder = { Text("https://mealie.example.com") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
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
            Text(if (syncing) "Signing in..." else "Sign In")
        }

        OutlinedTextField(
            value = draftToken,
            onValueChange = { draftToken = it },
            label = { Text("Or paste API Token") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedButton(
            onClick = { viewModel.saveAndSync(draftUrl, draftToken) },
            enabled = !syncing && draftToken.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Save Token")
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}
