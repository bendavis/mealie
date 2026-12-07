package io.mealie.mise.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
fun MiseApp(sharedImportUrl: String? = null) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var serverUrl by remember { mutableStateOf("https://mealie.local") }
    var apiToken by remember { mutableStateOf("") }
    var importBanner by remember(sharedImportUrl) { mutableStateOf(sharedImportUrl) }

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
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { importBanner = null }) {
                                Text("Import to Mealie")
                            }
                        }
                    }
                }
            }

            when (tabs[selectedTab]) {
                MiseTab.Home -> {
                    Text("Tonight's Dinner & Kitchen Dashboard", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Connect your self-hosted Mealie server in the More tab to sync your recipes, 3-state pantry, meal plan, and multi-store shopping lists offline.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MiseTab.Recipes -> {
                    Text("Recipes · Grid / List / Swipe Discovery", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Browse cached recipes offline, swipe right to add to Want to Try Soon, and launch wake-locked Cook Mode.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MiseTab.Plan -> {
                    Text("Meal Planner · Day / Week / Month", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Check off cooked meals in 1 tap and run Smart Fill to reuse leftover ingredients.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MiseTab.Lists -> {
                    Text("Shopping Lists · Store Mode & Inline Pills", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Instant offline check-offs synced via Room + 1-tap inline store pill reassignment.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MiseTab.More -> {
                    Text("Mealie Server Connection", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text("Server URL") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = apiToken,
                        onValueChange = { apiToken = it },
                        label = { Text("API Token") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    Button(
                        onClick = { /* Save credentials & trigger sync */ },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Save & Sync")
                    }
                }
            }
        }
    }
}
