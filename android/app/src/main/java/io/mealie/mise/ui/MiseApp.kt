package io.mealie.mise.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.mealie.mise.ui.screens.HomeScreen
import io.mealie.mise.ui.screens.ListsScreen
import io.mealie.mise.ui.screens.MoreScreen
import io.mealie.mise.ui.screens.MoreSection
import io.mealie.mise.ui.screens.PlanScreen
import io.mealie.mise.ui.screens.RecipeDetailScreen
import io.mealie.mise.ui.screens.RecipesScreen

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
    var listsStoreFilter by remember { mutableStateOf<String?>(null) }
    var moreSection by remember { mutableStateOf(MoreSection.Pantry) }
    var importBanner by remember(sharedImportUrl) { mutableStateOf(sharedImportUrl) }

    val statusMsg by viewModel.statusMessage.collectAsState()
    val syncing by viewModel.syncing.collectAsState()
    val downloadProgress by viewModel.offlineDownloadProgress.collectAsState()
    val activeRecipe by viewModel.activeRecipe.collectAsState()
    val loadingDetail by viewModel.loadingDetail.collectAsState()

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
                    IconButton(onClick = {
                        moreSection = MoreSection.AskAi
                        selectedTab = 4
                    }) {
                        Icon(
                            Icons.Outlined.AutoAwesome,
                            contentDescription = "Ask AI",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(onClick = { viewModel.syncNow() }, enabled = !syncing) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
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
                                MiseTab.Recipes -> Icons.AutoMirrored.Outlined.MenuBook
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
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (downloadProgress != null) {
                val (done, total) = downloadProgress!!
                LinearProgressIndicator(
                    progress = { if (total > 0) done.toFloat() / total.toFloat() else 0f },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (syncing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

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

            if (statusMsg.isNotBlank()) {
                Text(
                    text = statusMsg,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            when (tabs[selectedTab]) {
                MiseTab.Home -> HomeScreen(
                    viewModel = viewModel,
                    onOpenPlan = { selectedTab = 2 },
                    onOpenLists = { store ->
                        listsStoreFilter = store
                        selectedTab = 3
                    },
                    onOpenPantry = {
                        moreSection = MoreSection.Pantry
                        selectedTab = 4
                    },
                    onOpenTimeline = {
                        moreSection = MoreSection.Timeline
                        selectedTab = 4
                    },
                    onOpenSettings = {
                        moreSection = MoreSection.Settings
                        selectedTab = 4
                    },
                )

                MiseTab.Recipes -> RecipesScreen(viewModel = viewModel)
                MiseTab.Plan -> PlanScreen(viewModel = viewModel)
                MiseTab.Lists -> ListsScreen(viewModel = viewModel, initialStore = listsStoreFilter)
                MiseTab.More -> MoreScreen(viewModel = viewModel, initialSection = moreSection)
            }
        }
    }
}
