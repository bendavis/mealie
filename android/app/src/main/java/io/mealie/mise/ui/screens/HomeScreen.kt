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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import io.mealie.mise.ui.MiseViewModel
import io.mealie.mise.ui.rememberToday
import io.mealie.mise.ui.theme.MiseCard
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun HomeScreen(
    viewModel: MiseViewModel,
    isExpanded: Boolean = false,
    onOpenPlan: () -> Unit,
    onOpenLists: (String?) -> Unit,
    onOpenPantry: () -> Unit,
    onOpenTimeline: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val recipes by viewModel.recipes.collectAsState()
    val shoppingLists by viewModel.shoppingLists.collectAsState()
    val shoppingItems by viewModel.shoppingItems.collectAsState()
    val mealPlans by viewModel.mealPlans.collectAsState()
    val pantryItems by viewModel.pantryItems.collectAsState()
    val stats by viewModel.timelineStats.collectAsState()
    val signInExpired by viewModel.signInExpired.collectAsState()

    val today = rememberToday()
    val todayIso = today.toString()
    val todayLabel = remember(today) {
        today.format(DateTimeFormatter.ofPattern("EEEE, MMM d")).uppercase()
    }
    val tonightMeal = remember(mealPlans, todayIso) {
        mealPlans.firstOrNull { it.date == todayIso && it.entryType == "dinner" }
            ?: mealPlans.firstOrNull { it.date == todayIso }
    }
    val wantToTryCount = remember(recipes) { recipes.count { it.wantToTry } }
    val lowPantry = remember(pantryItems) { pantryItems.filter { it.status == "low" } }
    var restockedIds by remember { mutableStateOf(setOf<String>()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (signInExpired) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Sign-in expired", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Mealie rejected the saved login, so Mise can't sync: what you see may be out of date, " +
                            "and your shopping edits are waiting to send. Sign in again to catch up.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = onOpenSettings) { Text("Sign in") }
                }
            }
        }
        // Date eyebrow + clickable stat pills (1:1 with MiseHomeHero)
        Text(
            text = todayLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AssistChip(
                onClick = onOpenTimeline,
                label = { Text("Cooked: ${stats?.mealsCookedYtd ?: 0} ↗") },
            )
            AssistChip(
                onClick = onOpenPlan,
                label = { Text("Want to Try: $wantToTryCount ↗") },
            )
            AssistChip(
                onClick = onOpenPantry,
                label = { Text("Low Pantry: ${lowPantry.size} ↗") },
            )
        }

        if (!viewModel.repo.hasCredentials()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Connect to Mealie", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Sign in once and Mise automatically syncs your recipes, meal plan, pantry, and shopping lists for offline use.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                        Text("Sign In to Mealie")
                    }
                }
            }
        }

        // Card 1: Tonight's Dinner + Card 2: Shopping Lists (2-column Bento when unfolded on Z Fold!)
        val dinnerCard: @Composable (Modifier) -> Unit = { mod ->
            MiseCard(modifier = mod, padding = 16.dp) {
                Text(
                    text = "● TONIGHT'S DINNER",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(10.dp))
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
                        Text(
                            text = tonightMeal.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!tonightMeal.recipeSlug.isNullOrBlank()) {
                            Button(
                                onClick = { viewModel.openRecipe(tonightMeal.recipeSlug) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Open & Cook", maxLines = 1, softWrap = false)
                            }
                        }
                        OutlinedButton(
                            onClick = onOpenPlan,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Planner", maxLines = 1, softWrap = false)
                        }
                    }
                } else {
                    Text(
                        text = "Nothing planned tonight",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Pick a dish or run Smart Fill in the planner to use up leftover ingredients.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(onClick = onOpenPlan) {
                        Text("Plan Tonight")
                    }
                }
            }
        }

        val listsCard: @Composable (Modifier) -> Unit = { mod ->
            MiseCard(modifier = mod, padding = 16.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "SHOPPING LISTS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "All Stores →",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { onOpenLists(null) },
                        )
                    }
                    if (shoppingLists.isEmpty()) {
                        Text(
                            text = "${shoppingItems.count { !it.checked }} items to buy across your lists",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        shoppingLists.take(5).forEach { list ->
                            val count = shoppingItems.count { it.shoppingListId == list.id && !it.checked }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onOpenLists(list.name) }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(list.name, fontWeight = FontWeight.Medium)
                                Text(
                                    text = "$count items →",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isExpanded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                dinnerCard(Modifier.weight(1f))
                listsCard(Modifier.weight(1f))
            }
        } else {
            dinnerCard(Modifier.fillMaxWidth())
            listsCard(Modifier.fillMaxWidth())
        }

        // Card 3: Pantry Restock Radar (1:1 with MiseHomeHero)
        MiseCard(modifier = Modifier.fillMaxWidth(), padding = 16.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "PANTRY RESTOCK RADAR",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Pantry →",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { onOpenPantry() },
                    )
                }
                if (lowPantry.isEmpty()) {
                    Text("All stocked", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (pantryItems.isNotEmpty()) {
                            "All ${pantryItems.size} pantry staples are in stock."
                        } else {
                            "Add everyday staples in Pantry to track what's running low."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = onOpenPantry, modifier = Modifier.fillMaxWidth()) {
                        Text("Manage Pantry")
                    }
                } else {
                    val defaultList = shoppingLists.firstOrNull()
                    lowPantry.take(4).forEach { food ->
                        val added = food.foodId in restockedIds
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = food.name,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            FilledTonalButton(
                                onClick = {
                                    if (defaultList != null) {
                                        viewModel.addShoppingItem(defaultList.id, defaultList.name, food.name, food.foodId)
                                        restockedIds = restockedIds + food.foodId
                                    }
                                },
                                enabled = !added && defaultList != null,
                            ) {
                                Text(if (added) "Added ✓" else "+ List")
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}
