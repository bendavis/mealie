package io.mealie.mise.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.mealie.mise.data.api.RecipeIngredientDto
import io.mealie.mise.data.local.CachedRecipeEntity
import io.mealie.mise.timer.CookTimerService
import io.mealie.mise.timer.CookTimerStore
import io.mealie.mise.ui.MiseViewModel
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

private val LEADING_AMOUNT_RE = Regex("^\\s*(?:\\d+(?:[.,/]\\d+)?|[¼½¾⅐⅑⅒⅓⅔⅕⅖⅗⅘⅙⅚⅛⅜⅝⅞]|[⁰¹²³⁴⁵⁶⁷⁸⁹]+\\s*[/⁄]\\s*[₀₁₂₃₄₅₆₇₈₉]+)")
// \\b after the unit so "2 minced garlic" or "3 mins" inside a word is not read as a timer.
private val STEP_TIME_RE = Regex("\\b(\\d+)\\s*(?:to|-|–)?\\s*(\\d+)?\\s*(min(?:ute)?s?|hrs?|hours?)\\b", RegexOption.IGNORE_CASE)

private fun formatFraction(value: Double): String {
    val whole = floor(value).toInt()
    val rem = value - whole
    val fracs = listOf(
        0.125 to "⅛", 0.25 to "¼", 0.333 to "⅓", 0.5 to "½", 0.667 to "⅔", 0.75 to "¾",
    )
    val match = fracs.minByOrNull { abs(rem - it.first) }
    return when {
        rem < 0.05 -> whole.toString()
        rem > 0.95 -> (whole + 1).toString()
        match != null && abs(rem - match.first) < 0.06 -> if (whole > 0) "$whole ${match.second}" else match.second
        else -> String.format("%.2f", value).trimEnd('0').trimEnd('.')
    }
}

private fun isUnscaled(ing: RecipeIngredientDto, scale: Double): Boolean {
    if (abs(scale - 1.0) < 0.001) return false
    val qty = ing.quantity ?: 0.0
    val rawNote = (ing.note ?: "").trim()
    val rawText = (ing.note ?: ing.display ?: ing.originalText ?: "").trim()
    if ((qty == 0.0 || ing.disableAmount == true) && LEADING_AMOUNT_RE.containsMatchIn(rawText)) return true
    if (qty > 0.0 && ing.unit == null && ing.food == null && LEADING_AMOUNT_RE.containsMatchIn(rawNote)) return true
    return false
}

private fun detectStepSeconds(text: String): Int? {
    val m = STEP_TIME_RE.find(text) ?: return null
    val num = m.groupValues[1].toIntOrNull() ?: return null
    val unit = m.groupValues[3].lowercase()
    return if (unit.startsWith("h")) num * 3600 else num * 60
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeDetailScreen(
    recipe: CachedRecipeEntity?,
    loading: Boolean,
    viewModel: MiseViewModel,
    isExpanded: Boolean = false,
    onBack: () -> Unit,
) {
    val shoppingLists by viewModel.shoppingLists.collectAsState()
    val detailError by viewModel.detailError.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val snackbarHost = remember { SnackbarHostState() }
    // Messages from actions on this screen ("Could not add to plan", "Parse failed"...) otherwise only show on the
    // tab screens. Skip whatever message was already showing when the recipe opened.
    val messageAtOpen = remember(recipe?.id) { statusMessage }
    LaunchedEffect(statusMessage) {
        if (statusMessage.isNotBlank() && statusMessage != messageAtOpen) snackbarHost.showSnackbar(statusMessage)
    }
    val baseServings = remember(recipe?.recipeServings) {
        (recipe?.recipeServings ?: 4.0).roundToInt().coerceAtLeast(1)
    }
    var targetServings by rememberSaveable(recipe?.id) { mutableIntStateOf(baseServings) }
    val scale = targetServings.toDouble() / baseServings.toDouble()

    var cookMode by rememberSaveable { mutableStateOf(false) }
    var activeCookStep by rememberSaveable(recipe?.id) { mutableIntStateOf(0) }
    val checkedIngredients = remember(recipe?.id) { mutableStateMapOf<Int, Boolean>() }

    // Foreground-service backed Cook Mode timer (rings even when screen locks!)
    val timerState by CookTimerStore.state.collectAsState()

    var showAddToListDialog by remember { mutableStateOf(false) }
    var showAddToPlanDialog by remember { mutableStateOf(false) }
    var selectedPlanDate by remember { mutableStateOf(LocalDate.now().toString()) }
    var selectedMealType by remember { mutableStateOf("dinner") }

    // System Back leaves Cook Mode first, then closes the recipe, instead of closing the app.
    BackHandler { if (cookMode) cookMode = false else onBack() }

    // Keep screen awake in Cook Mode
    val context = LocalContext.current
    DisposableEffect(cookMode) {
        val window = (context as? Activity)?.window
        if (cookMode) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    val ingredients = remember(recipe?.ingredientsJson) { viewModel.decodeIngredients(recipe) }
    val instructions = remember(recipe?.instructionsJson) { viewModel.decodeInstructions(recipe) }
    val nutrition = remember(recipe?.nutritionJson) { viewModel.decodeNutrition(recipe) }

    if (showAddToListDialog && recipe != null) {
        AlertDialog(
            onDismissRequest = { showAddToListDialog = false },
            title = { Text("Add Ingredients to Store List") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (shoppingLists.isEmpty()) {
                        Text("No shopping lists found yet.")
                    } else {
                        shoppingLists.forEach { list ->
                            FilledTonalButton(
                                onClick = {
                                    viewModel.addRecipeToShoppingList(list.id, recipe.id)
                                    showAddToListDialog = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(list.name)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddToListDialog = false }) { Text("Close") } },
        )
    }

    if (showAddToPlanDialog && recipe != null) {
        AlertDialog(
            onDismissRequest = { showAddToPlanDialog = false },
            title = { Text("Add to Meal Plan") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Pick Day", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val today = LocalDate.now()
                        (0..6).forEach { offset ->
                            val d = today.plusDays(offset.toLong())
                            val label = when (offset) {
                                0 -> "Today"
                                1 -> "Tmrw"
                                else -> d.dayOfWeek.name.take(3)
                            }
                            FilterChip(
                                selected = selectedPlanDate == d.toString(),
                                onClick = { selectedPlanDate = d.toString() },
                                label = { Text(label) },
                            )
                        }
                    }
                    Text("Meal Type", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("breakfast", "lunch", "dinner", "side").forEach { mt ->
                            FilterChip(
                                selected = selectedMealType == mt,
                                onClick = { selectedMealType = mt },
                                label = { Text(mt.replaceFirstChar { it.uppercase() }) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.addMealPlan(selectedPlanDate, selectedMealType, recipe.id, recipe.name)
                    showAddToPlanDialog = false
                }) {
                    Text("Add to Plan")
                }
            },
            dismissButton = { TextButton(onClick = { showAddToPlanDialog = false }) { Text("Cancel") } },
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHost) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (cookMode) "Cook Mode" else (recipe?.name ?: "Loading..."),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (cookMode) cookMode = false else onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (recipe != null) {
                        IconButton(onClick = { viewModel.toggleWantToTry(recipe.slug, recipe.wantToTry) }) {
                            Icon(
                                if (recipe.wantToTry) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkAdd,
                                contentDescription = "Want to Try",
                                tint = if (recipe.wantToTry) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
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
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        if (recipe == null) return@Scaffold

        // Full-Screen Step-by-Step Cook Cockpit (2-Pane on unfolded Z Fold: Steps + Live Scaled Ingredients!)
        if (cookMode && instructions.isNotEmpty()) {
            val step = instructions[activeCookStep.coerceIn(0, instructions.lastIndex)]
            val detectedSec = detectStepSeconds(step.text)
            var showIngTabMobile by remember { mutableStateOf(false) }

            val stepPane: @Composable (Modifier) -> Unit = { mod ->
                Column(
                    modifier = mod,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (timerState.remainingSeconds > 0 || timerState.running) {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val mins = timerState.remainingSeconds / 60
                                val secs = timerState.remainingSeconds % 60
                                Text(
                                    text = "⏱ %02d:%02d".format(mins, secs),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = {
                                        if (timerState.running) CookTimerService.pause(context) else CookTimerService.resume(context)
                                    }) {
                                        Text(if (timerState.running) "Pause" else "Resume")
                                    }
                                    TextButton(onClick = { CookTimerService.stop(context) }) {
                                        Text("Stop")
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = "STEP ${activeCookStep + 1} OF ${instructions.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Card(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (!step.title.isNullOrBlank()) {
                                Text(step.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            Text(step.text, style = MaterialTheme.typography.headlineSmall)
                            if (detectedSec != null) {
                                FilledTonalButton(onClick = {
                                    CookTimerService.start(context, detectedSec, "${recipe.name} · Step ${activeCookStep + 1}")
                                }) {
                                    Icon(Icons.Outlined.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("Start ${detectedSec / 60}m Timer")
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        OutlinedButton(
                            onClick = { if (activeCookStep > 0) activeCookStep-- },
                            enabled = activeCookStep > 0,
                        ) { Text("← Prev") }
                        Button(
                            onClick = {
                                if (activeCookStep < instructions.lastIndex) activeCookStep++ else cookMode = false
                            },
                        ) { Text(if (activeCookStep < instructions.lastIndex) "Next →" else "Finish") }
                    }
                }
            }

            val ingPane: @Composable (Modifier) -> Unit = { mod ->
                Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "INGREDIENTS (SERVES $targetServings)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(ingredients) { idx, ing ->
                            val checked = checkedIngredients[idx] == true
                            val qty = ing.quantity?.takeIf { it > 0.0 }?.let { it * scale }
                            val text = if (qty != null && (ing.unit?.name != null || ing.food?.name != null)) {
                                listOfNotNull(formatFraction(qty), ing.unit?.name, ing.food?.name, ing.note?.takeIf { it.isNotBlank() }).joinToString(" ")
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
                                Checkbox(checked = checked, onCheckedChange = { checkedIngredients[idx] = it })
                                Text(text = text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                if (ing.food?.id != null && ing.food.name != null) {
                                    TextButton(onClick = {
                                        viewModel.setPantryStatus(ing.food.id, ing.food.name, "low")
                                    }) { Text("Low") }
                                }
                            }
                        }
                    }
                }
            }

            if (isExpanded) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    stepPane(Modifier.weight(1.15f))
                    ingPane(Modifier.weight(0.85f))
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !showIngTabMobile, onClick = { showIngTabMobile = false }, label = { Text("Step ${activeCookStep + 1}") })
                        FilterChip(selected = showIngTabMobile, onClick = { showIngTabMobile = true }, label = { Text("Ingredients (${ingredients.size})") })
                    }
                    if (showIngTabMobile) {
                        ingPane(Modifier.weight(1f).fillMaxWidth())
                    } else {
                        stepPane(Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
            return@Scaffold
        }

        // Standard Recipe Detail View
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

            // The full recipe never downloaded: say why instead of showing empty ingredient/step lists.
            if (!recipe.detailSynced) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Ingredients and steps haven't downloaded",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                detailError ?: "This recipe is only partly saved on this device.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Button(onClick = { viewModel.retryRecipeDetail() }, enabled = !loading) {
                                Text(if (loading) "Retrying..." else "Retry")
                            }
                        }
                    }
                }
            }

            // Action Bar: Add to List / Add to Plan / Start Cook Mode
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = { cookMode = true }) {
                        Icon(Icons.Outlined.LocalFireDepartment, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text("Start Cook Mode")
                    }
                    FilledTonalButton(onClick = { showAddToPlanDialog = true }) {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text("Plan")
                    }
                    OutlinedButton(onClick = { showAddToListDialog = true }) {
                        Icon(Icons.Outlined.ShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text("+ List")
                    }
                }
            }

            // People Scaling Bar (1:1 with RecipeMiseToolbar)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("SERVES", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    OutlinedButton(onClick = { if (targetServings > 1) targetServings-- }) { Text("−") }
                    listOf(1, 2, 4, 8).forEach { s ->
                        FilterChip(
                            selected = targetServings == s,
                            onClick = { targetServings = s },
                            label = { Text("$s") },
                        )
                    }
                    OutlinedButton(onClick = { targetServings++ }) { Text("+") }
                }
            }

            // Ingredients
            item {
                Text(
                    text = "Ingredients (${ingredients.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            itemsIndexed(ingredients) { idx, ing ->
                if (!ing.title.isNullOrBlank()) {
                    Text(
                        text = ing.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = if (idx == 0) 0.dp else 8.dp),
                    )
                }
                val checked = checkedIngredients[idx] == true
                val unscaled = isUnscaled(ing, scale)
                val qty = ing.quantity?.takeIf { it > 0.0 }?.let { it * scale }
                val text = if (qty != null && (ing.unit?.name != null || ing.food?.name != null)) {
                    listOfNotNull(
                        formatFraction(qty),
                        ing.unit?.name,
                        ing.food?.name,
                        ing.note?.takeIf { it.isNotBlank() },
                    ).joinToString(" ")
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
                    Checkbox(checked = checked, onCheckedChange = { checkedIngredients[idx] = it })
                    Text(text = text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    if (unscaled) {
                        AssistChip(
                            onClick = { viewModel.fixUnscaledIngredients(recipe) },
                            leadingIcon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            label = { Text("Fix") },
                        )
                    }
                }
            }

            // Instructions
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
                val detectedSec = detectStepSeconds(step.text)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (!step.title.isNullOrBlank()) "STEP ${idx + 1} · ${step.title}" else "STEP ${idx + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(step.text, style = MaterialTheme.typography.bodyMedium)
                        if (detectedSec != null) {
                            AssistChip(
                                onClick = {
                                    CookTimerService.start(context, detectedSec, "${recipe.name} · Step ${idx + 1}")
                                    activeCookStep = idx
                                    cookMode = true
                                },
                                leadingIcon = { Icon(Icons.Outlined.Timer, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                label = { Text("Start ${detectedSec / 60}m timer") },
                            )
                        }
                    }
                }
            }

            // FDA Nutrition Facts Card (when data exists)
            if (nutrition != null && (!nutrition.calories.isNullOrBlank() || !nutrition.proteinContent.isNullOrBlank())) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Nutrition Facts", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                            HorizontalDivider(thickness = 3.dp)
                            val rows = listOfNotNull(
                                nutrition.calories?.takeIf { it.isNotBlank() }?.let { "Calories" to "$it kcal" },
                                nutrition.proteinContent?.takeIf { it.isNotBlank() }?.let { "Protein" to "${it}g" },
                                nutrition.carbohydrateContent?.takeIf { it.isNotBlank() }?.let { "Total Carbohydrate" to "${it}g" },
                                nutrition.fatContent?.takeIf { it.isNotBlank() }?.let { "Total Fat" to "${it}g" },
                                nutrition.fiberContent?.takeIf { it.isNotBlank() }?.let { "Dietary Fiber" to "${it}g" },
                                nutrition.sugarContent?.takeIf { it.isNotBlank() }?.let { "Total Sugars" to "${it}g" },
                                nutrition.sodiumContent?.takeIf { it.isNotBlank() }?.let { "Sodium" to "${it}mg" },
                            )
                            rows.forEach { (label, valStr) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(valStr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}
