package io.mealie.mise.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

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
    var aiPrompt by remember { mutableStateOf("") }
    var storeMode by remember { mutableStateOf(false) }

    val recipes by viewModel.recipes.collectAsState()
    val shoppingItems by viewModel.shoppingItems.collectAsState()
    val savedUrl by viewModel.serverUrl.collectAsState()
    val savedToken by viewModel.apiToken.collectAsState()
    val statusMsg by viewModel.statusMessage.collectAsState()
    val aiReply by viewModel.aiReply.collectAsState()
    val syncing by viewModel.syncing.collectAsState()

    var draftUrl by remember(savedUrl) { mutableStateOf(savedUrl) }
    var draftToken by remember(savedToken) { mutableStateOf(savedToken) }

    val tabs = MiseTab.entries

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "M/ ${tabs[selectedTab].label}",
                        fontWeight = FontWeight.Bold,
                    )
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
                .padding(16.dp),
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

            if (statusMsg.isNotBlank()) {
                Text(
                    text = statusMsg,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            when (tabs[selectedTab]) {
                MiseTab.Home -> {
                    Text("Kitchen Dashboard", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${recipes.size} recipes cached offline · ${shoppingItems.count { !it.checked }} items to buy",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = aiPrompt,
                        onValueChange = { aiPrompt = it },
                        label = { Text("Ask Kitchen Assistant") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    Button(
                        onClick = { viewModel.askAi(aiPrompt) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Ask Mise AI")
                    }
                    if (aiReply.isNotBlank()) {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = aiReply,
                                modifier = Modifier.padding(12.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }

                MiseTab.Recipes -> {
                    OutlinedTextField(
                        value = recipeQuery,
                        onValueChange = { recipeQuery = it },
                        label = { Text("Search cached recipes") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    val filtered = recipes.filter {
                        recipeQuery.isBlank() || it.name.contains(recipeQuery, ignoreCase = true)
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filtered, key = { it.id }) { recipe ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(recipe.name, fontWeight = FontWeight.SemiBold)
                                        if (!recipe.totalTime.isNullOrBlank()) {
                                            Text(
                                                recipe.totalTime,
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
                    Text("Meal Planner", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Tap Sync in More to pull your latest meal plan and recipes.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = { viewModel.syncNow() }, enabled = !syncing) {
                        Text(if (syncing) "Syncing..." else "Refresh Now")
                    }
                }

                MiseTab.Lists -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Shopping List (Offline-First)", style = MaterialTheme.typography.titleMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Store Mode", style = MaterialTheme.typography.labelMedium)
                            Switch(checked = storeMode, onCheckedChange = { storeMode = it })
                        }
                    }
                    val visibleItems = if (storeMode) shoppingItems.filter { !it.checked } else shoppingItems
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(visibleItems, key = { it.id }) { item ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = item.checked,
                                        onCheckedChange = { checked ->
                                            viewModel.toggleShoppingItem(item.id, checked)
                                        },
                                    )
                                    Text(item.display, modifier = Modifier.padding(start = 6.dp))
                                }
                            }
                        }
                    }
                }

                MiseTab.More -> {
                    Text("Mealie Server Connection", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = draftUrl,
                        onValueChange = { draftUrl = it },
                        label = { Text("Server URL") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = draftToken,
                        onValueChange = { draftToken = it },
                        label = { Text("API Token") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    Button(
                        onClick = { viewModel.saveAndSync(draftUrl, draftToken) },
                        enabled = !syncing,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (syncing) "Syncing..." else "Save & Sync")
                    }
                }
            }
        }
    }
}
