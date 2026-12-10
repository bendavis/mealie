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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import io.mealie.mise.data.local.CachedMealPlanEntity
import io.mealie.mise.ui.MiseViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun PlanScreen(
    viewModel: MiseViewModel,
    isExpanded: Boolean = false,
) {
    val mealPlans by viewModel.mealPlans.collectAsState()
    val recipes by viewModel.recipes.collectAsState()
    val smartFillResult by viewModel.smartFillResult.collectAsState()
    val smartFillLoading by viewModel.smartFillLoading.collectAsState()

    val wantToTryRecipes = remember(recipes) { recipes.filter { it.wantToTry } }
    val today = remember { LocalDate.now() }
    val days = remember(today) { (0..13).map { today.plusDays(it.toLong()) } }
    val dayFmt = remember { DateTimeFormatter.ofPattern("EEE, MMM d") }

    var showAddDialog by remember { mutableStateOf(false) }
    var addDateIso by remember { mutableStateOf(today.toString()) }
    var addMealType by remember { mutableStateOf("dinner") }
    var addSearch by remember { mutableStateOf("") }

    var showSmartFill by remember { mutableStateOf(false) }
    var checkInMeal by remember { mutableStateOf<CachedMealPlanEntity?>(null) }
    var checkInRating by remember { mutableIntStateOf(5) }
    var checkInNote by remember { mutableStateOf("") }

    // 10s Cooked Check-In Dialog
    if (checkInMeal != null) {
        val meal = checkInMeal!!
        AlertDialog(
            onDismissRequest = { checkInMeal = null },
            title = { Text("Log Cooked: ${meal.title}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..5).forEach { star ->
                            FilterChip(
                                selected = checkInRating == star,
                                onClick = { checkInRating = star },
                                label = { Text("★ $star") },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = checkInNote,
                        onValueChange = { checkInNote = it },
                        label = { Text("Quick tasting note (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.markMealPlanCooked(meal.id, checkInRating, checkInNote.takeIf { it.isNotBlank() })
                    checkInMeal = null
                    checkInNote = ""
                }) {
                    Text("Save")
                }
            },
            dismissButton = { TextButton(onClick = { checkInMeal = null }) { Text("Cancel") } },
        )
    }

    // Add to Plan Dialog (pick date + meal type + search recipe)
    if (showAddDialog) {
        val matches = remember(recipes, addSearch) {
            if (addSearch.isBlank()) recipes.take(25)
            else recipes.filter { it.name.contains(addSearch, ignoreCase = true) }.take(25)
        }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add to Meal Plan") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        days.take(7).forEachIndexed { idx, d ->
                            val lbl = when (idx) {
                                0 -> "Today"
                                1 -> "Tmrw"
                                else -> d.dayOfWeek.name.take(3)
                            }
                            FilterChip(
                                selected = addDateIso == d.toString(),
                                onClick = { addDateIso = d.toString() },
                                label = { Text(lbl) },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("breakfast", "lunch", "dinner", "side").forEach { mt ->
                            FilterChip(
                                selected = addMealType == mt,
                                onClick = { addMealType = mt },
                                label = { Text(mt.replaceFirstChar { it.uppercase() }) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = addSearch,
                        onValueChange = { addSearch = it },
                        label = { Text("Search recipe...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyColumn(modifier = Modifier.height(220.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(matches, key = { it.id }) { rec ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.addMealPlan(addDateIso, addMealType, rec.id, rec.name)
                                        showAddDialog = false
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(rec.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(Icons.Outlined.Add, contentDescription = "Add", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddDialog = false }) { Text("Done") } },
        )
    }

    // Smart Fill Dialog
    if (showSmartFill) {
        AlertDialog(
            onDismissRequest = { showSmartFill = false },
            title = { Text("Smart Fill Week") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (smartFillLoading) {
                        Text("Analyzing leftover ingredients from your planned meals...")
                    } else if (smartFillResult == null || smartFillResult!!.suggestions.isEmpty()) {
                        Text("No open days or leftover matches right now.")
                    } else {
                        smartFillResult!!.suggestions.forEach { sug ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(sug.date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        Text(sug.recipeName, fontWeight = FontWeight.SemiBold)
                                        if (sug.reason.isNotBlank()) {
                                            Text(sug.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    FilledTonalButton(onClick = {
                                        viewModel.addMealPlan(sug.date, "dinner", sug.recipeId, sug.recipeName)
                                    }) {
                                        Text("Add")
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSmartFill = false }) { Text("Close") } },
        )
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Planner Toolbar: Add to Plan + Smart Fill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    addDateIso = today.toString()
                    addSearch = ""
                    showAddDialog = true
                },
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(4.dp))
                Text("Add to Plan")
            }
            FilledTonalButton(
                onClick = {
                    showSmartFill = true
                    viewModel.runSmartFill()
                },
            ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(4.dp))
                Text("Smart Fill")
            }
        }

        val queueCard: @Composable () -> Unit = {
            if (wantToTryRecipes.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "UNASSIGNED QUEUE (${wantToTryRecipes.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        wantToTryRecipes.take(8).forEach { rec ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = rec.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).clickable { viewModel.openRecipe(rec.slug) },
                                )
                                OutlinedButton(onClick = {
                                    viewModel.addMealPlan(today.toString(), "dinner", rec.id, rec.name)
                                }) {
                                    Text("Today")
                                }
                                OutlinedButton(onClick = {
                                    viewModel.addMealPlan(today.plusDays(1).toString(), "dinner", rec.id, rec.name)
                                }) {
                                    Text("Tmrw")
                                }
                            }
                        }
                    }
                }
            }
        }

        val agendaList: @Composable (Modifier, Boolean) -> Unit = { mod, includeQueue ->
            LazyColumn(modifier = mod, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (includeQueue && wantToTryRecipes.isNotEmpty()) {
                    item { queueCard() }
                }

                // 14-Day Calendar Agenda (direct tap → recipe, inline × delete, 1-tap Cooked check-in)
                items(days, key = { it.toString() }) { day ->
                    val iso = day.toString()
                    val dayMeals = mealPlans.filter { it.date == iso }
                    val label = when (day) {
                        today -> "Today · ${day.format(dayFmt)}"
                        today.plusDays(1) -> "Tomorrow · ${day.format(dayFmt)}"
                        else -> day.format(dayFmt)
                    }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (day == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                )
                                TextButton(onClick = {
                                    addDateIso = iso
                                    addSearch = ""
                                    showAddDialog = true
                                }) {
                                    Text("+ Add")
                                }
                            }
                            if (dayMeals.isEmpty()) {
                                Text(
                                    text = "Nothing planned",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                dayMeals.forEach { entry ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !entry.recipeSlug.isNullOrBlank()) {
                                                entry.recipeSlug?.let { viewModel.openRecipe(it) }
                                            }
                                            .padding(vertical = 4.dp),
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
                                                    .size(48.dp)
                                                    .clip(RoundedCornerShape(6.dp)),
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.entryType.uppercase(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            Text(
                                                text = entry.title,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        IconButton(onClick = { checkInMeal = entry }) {
                                            Icon(
                                                Icons.Outlined.CheckCircle,
                                                contentDescription = "Mark Cooked",
                                                tint = if (entry.cooked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        IconButton(onClick = { viewModel.deleteMealPlan(entry.id) }) {
                                            Icon(Icons.Outlined.Close, contentDescription = "Remove from plan")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isExpanded && wantToTryRecipes.isNotEmpty()) {
            // Foldable Z Fold 2-pane Planner: Unassigned Queue on left, 14-day calendar on right!
            Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LazyColumn(modifier = Modifier.weight(0.75f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { queueCard() }
                }
                agendaList(Modifier.weight(1.25f), false)
            }
        } else {
            agendaList(Modifier.fillMaxSize(), true)
        }
    }
}
