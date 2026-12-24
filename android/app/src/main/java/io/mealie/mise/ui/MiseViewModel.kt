package io.mealie.mise.ui

import android.app.Application
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.mealie.mise.data.MiseRepository
import io.mealie.mise.data.api.FoodItemDto
import io.mealie.mise.data.api.NutritionDto
import io.mealie.mise.data.api.RecipeIngredientDto
import io.mealie.mise.data.api.RecipeInstructionDto
import io.mealie.mise.data.api.SmartFillOutDto
import io.mealie.mise.data.api.TimelineEventDto
import io.mealie.mise.data.api.TimelineStatsDto
import io.mealie.mise.data.local.CachedMealPlanEntity
import io.mealie.mise.data.local.CachedPantryEntity
import io.mealie.mise.data.local.CachedRecipeEntity
import io.mealie.mise.data.local.CachedShoppingItemEntity
import io.mealie.mise.data.local.CachedShoppingListEntity
import io.mealie.mise.ui.theme.MiseAccent
import io.mealie.mise.widget.ShoppingListWidget
import io.mealie.mise.widget.TonightDinnerWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import retrofit2.HttpException

data class ChatMsg(val isUser: Boolean, val text: String)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class MiseViewModel(application: Application) : AndroidViewModel(application) {
    val repo = MiseRepository(application)

    val recipes: StateFlow<List<CachedRecipeEntity>> = repo.observeRecipes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Recipe browser state. Sorting runs once per (library, sort) change; each keystroke only re-filters the
    // already-sorted list against the precomputed searchIndex, debounced and off the main thread.
    val recipeQuery = MutableStateFlow("")
    val recipeQuickFilter = MutableStateFlow<String?>(null)
    val recipeSort = MutableStateFlow(RecipeSort.Name)

    private val sortedRecipes = combine(recipes, recipeSort) { list, sort -> sortRecipes(list, sort) }
        .flowOn(Dispatchers.Default)

    val filteredRecipes: StateFlow<List<CachedRecipeEntity>> = combine(
        sortedRecipes,
        recipeQuery.debounce { if (it.isBlank()) 0L else SEARCH_DEBOUNCE_MS },
        recipeQuickFilter,
    ) { sorted, query, quick -> Triple(sorted, query, quick) }
        .mapLatest { (sorted, query, quick) -> filterRecipes(sorted, query, quick) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val shoppingLists: StateFlow<List<CachedShoppingListEntity>> = repo.observeShoppingLists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val shoppingItems: StateFlow<List<CachedShoppingItemEntity>> = repo.observeShoppingItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val mealPlans: StateFlow<List<CachedMealPlanEntity>> = repo.observeMealPlans()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pantryItems: StateFlow<List<CachedPantryEntity>> = repo.observePantry()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val serverUrl = MutableStateFlow(repo.getServerUrl())
    val apiToken = MutableStateFlow(repo.getApiToken())
    val accent = MutableStateFlow(
        MiseAccent.entries.firstOrNull { it.name == repo.getAccentName() } ?: MiseAccent.Persimmon,
    )
    val darkModePref = MutableStateFlow(repo.getDarkModePref())

    val statusMessage = MutableStateFlow("")

    /** True after the server rejects the saved login, until a sync succeeds again (shown as a banner on Home). */
    val signInExpired = MutableStateFlow(false)
    val syncing = MutableStateFlow(false)
    val offlineDownloadProgress = MutableStateFlow<Pair<Int, Int>?>(null)

    val activeRecipe = MutableStateFlow<CachedRecipeEntity?>(null)
    val loadingDetail = MutableStateFlow(false)

    /** Why the open recipe's full detail could not be downloaded, or null. */
    val detailError = MutableStateFlow<String?>(null)

    val timelineStats = MutableStateFlow<TimelineStatsDto?>(null)
    val timelineEvents = MutableStateFlow<List<TimelineEventDto>>(emptyList())
    val allFoods = MutableStateFlow<List<FoodItemDto>>(emptyList())
    val smartFillResult = MutableStateFlow<SmartFillOutDto?>(null)
    val smartFillLoading = MutableStateFlow(false)

    val chatMessages = MutableStateFlow<List<ChatMsg>>(emptyList())
    val chatLoading = MutableStateFlow(false)

    private var lastAutoSyncMs = 0L
    private var lastDetailPrefetchMs = 0L

    init {
        // Keep the home-screen widgets in step with the app instead of waiting for the periodic worker.
        val app = getApplication<Application>()
        viewModelScope.launch {
            repo.observeShoppingItems().drop(1).debounce(1_000).collect {
                runCatching { ShoppingListWidget().updateAll(app) }
            }
        }
        viewModelScope.launch {
            repo.observeMealPlans().drop(1).debounce(1_000).collect {
                runCatching { TonightDinnerWidget().updateAll(app) }
            }
        }
        if (repo.hasCredentials()) {
            // Cold start: sync unless a sync finished moments ago (e.g. process recreated); the sync itself is an
            // incremental delta, so this is one small page of recipes rather than the whole library.
            autoSyncIfStale(force = false)
        }
    }

    fun onAppForeground() {
        if (repo.hasCredentials()) {
            autoSyncIfStale(force = false)
        }
    }

    private fun autoSyncIfStale(force: Boolean) {
        val now = System.currentTimeMillis()
        val lastSync = maxOf(lastAutoSyncMs, repo.lastSyncCompletedMs())
        if (!force && now - lastSync < AUTO_SYNC_COOLDOWN_MS) return
        if (syncing.value) return
        lastAutoSyncMs = now
        viewModelScope.launch {
            syncing.value = true
            repo.syncAll()
                .also(::trackSignIn)
                .onSuccess {
                    launch { repo.fetchTimelineStats().onSuccess { timelineStats.value = it } }
                    maybePrefetchDetails()
                }
            syncing.value = false
        }
    }

    /** Background top-up of offline details, at most every 30 min and only when something is missing. */
    private fun maybePrefetchDetails() {
        val now = System.currentTimeMillis()
        if (now - lastDetailPrefetchMs < DETAIL_PREFETCH_COOLDOWN_MS) return
        lastDetailPrefetchMs = now
        viewModelScope.launch {
            if (repo.countUnsyncedDetails() > 0) repo.downloadAllDetailsOffline(limit = 25)
        }
    }

    fun setRecipeQuery(q: String) {
        recipeQuery.value = q
    }

    fun toggleRecipeQuickFilter(id: String) {
        recipeQuickFilter.value = if (recipeQuickFilter.value == id) null else id
    }

    fun setRecipeSort(sort: RecipeSort) {
        recipeSort.value = sort
    }

    fun setAccent(newAccent: MiseAccent) {
        accent.value = newAccent
        repo.setAccentName(newAccent.name)
    }

    fun setDarkMode(mode: String) {
        darkModePref.value = mode
        repo.setDarkModePref(mode)
    }

    fun decodeIngredients(recipe: CachedRecipeEntity?): List<RecipeIngredientDto> =
        repo.decodeIngredients(recipe?.ingredientsJson)

    fun decodeInstructions(recipe: CachedRecipeEntity?): List<RecipeInstructionDto> =
        repo.decodeInstructions(recipe?.instructionsJson)

    fun decodeNutrition(recipe: CachedRecipeEntity?): NutritionDto? =
        repo.decodeNutrition(recipe?.nutritionJson)

    fun imageUrl(recipeId: String?, imageVersion: String?): String? =
        repo.recipeImageUrl(recipeId, imageVersion)

    fun saveAndSync(url: String, token: String) {
        repo.saveCredentials(url, token)
        serverUrl.value = repo.getServerUrl()
        apiToken.value = repo.getApiToken()
        syncNow()
    }

    fun loginWithPassword(url: String, email: String, password: String) {
        viewModelScope.launch {
            syncing.value = true
            statusMessage.value = "Signing in..."
            repo.loginWithPassword(url, email, password)
                .onSuccess { token ->
                    serverUrl.value = repo.getServerUrl()
                    apiToken.value = token
                    statusMessage.value = ""
                    lastAutoSyncMs = System.currentTimeMillis()
                    repo.syncAll()
                        .also(::trackSignIn)
                        .onSuccess { statusMessage.value = it }
                        .onFailure { statusMessage.value = "Sync failed: ${repo.describeLoadError(it)}" }
                    launch { repo.fetchTimelineStats().onSuccess { timelineStats.value = it } }
                    maybePrefetchDetails()
                }
                .onFailure { statusMessage.value = "Sign-in failed: ${it.message}" }
            syncing.value = false
        }
    }

    private fun trackSignIn(result: Result<*>) {
        val e = result.exceptionOrNull()
        when {
            e == null -> signInExpired.value = false
            e is HttpException && (e.code() == 401 || e.code() == 403) -> signInExpired.value = true
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            syncing.value = true
            lastAutoSyncMs = System.currentTimeMillis()
            repo.syncAll()
                .also(::trackSignIn)
                .onSuccess { statusMessage.value = it }
                .onFailure {
                    // Only a network failure means "offline"; a rejected login, server error or unreadable reply
                    // needs the user to act, so say what it was.
                    statusMessage.value = if (it is IOException) "Offline — using cached data" else "Sync failed: ${repo.describeLoadError(it)}"
                }
            repo.fetchTimelineStats().onSuccess { timelineStats.value = it }
            syncing.value = false
        }
    }

    /** Settings → full library refresh: re-downloads every recipe summary and prunes server-side deletions. */
    fun fullResync() {
        if (syncing.value) return
        viewModelScope.launch {
            syncing.value = true
            statusMessage.value = "Refreshing full library..."
            lastAutoSyncMs = System.currentTimeMillis()
            repo.fullResync()
                .also(::trackSignIn)
                .onSuccess { statusMessage.value = it }
                .onFailure { statusMessage.value = "Full refresh failed: ${it.message}" }
            repo.fetchTimelineStats().onSuccess { timelineStats.value = it }
            syncing.value = false
        }
    }

    fun downloadAllOffline() {
        viewModelScope.launch {
            syncing.value = true
            offlineDownloadProgress.value = 0 to 1
            repo.downloadAllDetailsOffline { done, total ->
                offlineDownloadProgress.value = done to total
                statusMessage.value = "Caching offline ($done / $total)..."
            }
                .onSuccess { statusMessage.value = it }
                .onFailure { statusMessage.value = "Offline download paused: ${it.message}" }
            offlineDownloadProgress.value = null
            syncing.value = false
        }
    }

    private var openRecipeJob: Job? = null

    fun openRecipe(slug: String, forceRefresh: Boolean = false) {
        openRecipeJob?.cancel()
        openRecipeJob = viewModelScope.launch {
            loadingDetail.value = true
            detailError.value = null
            val load = repo.loadRecipeDetail(slug, forceRefresh)
            activeRecipe.value = load.recipe
            detailError.value = load.error
            loadingDetail.value = false
        }
    }

    fun retryRecipeDetail() {
        activeRecipe.value?.slug?.let { openRecipe(it, forceRefresh = true) }
    }

    fun closeRecipe() {
        // Cancel an in-flight load so a recipe closed while loading doesn't reopen when the load finishes.
        openRecipeJob?.cancel()
        loadingDetail.value = false
        activeRecipe.value = null
        detailError.value = null
    }

    fun prefetchRecipeDetail(slug: String) {
        viewModelScope.launch {
            repo.loadRecipeDetail(slug)
        }
    }

    fun fixUnscaledIngredients(recipe: CachedRecipeEntity) {
        viewModelScope.launch {
            statusMessage.value = "Parsing ingredients..."
            repo.fixUnscaledIngredients(recipe)
                .onSuccess { updated ->
                    activeRecipe.value = updated
                    statusMessage.value = "Parsed ingredients cleanly!"
                }
                .onFailure { statusMessage.value = "Parse failed: ${it.message}" }
        }
    }

    fun importUrl(url: String) {
        viewModelScope.launch {
            statusMessage.value = "Importing recipe..."
            repo.importSharedUrl(url)
                .onSuccess { slug ->
                    statusMessage.value = "Imported: $slug"
                    syncNow()
                }
                .onFailure { statusMessage.value = "Import failed: ${it.message}" }
        }
    }

    fun toggleWantToTry(slug: String, currentlyWantToTry: Boolean) {
        viewModelScope.launch {
            repo.toggleWantToTry(slug, currentlyWantToTry)
                .onSuccess { nowSaved ->
                    if (activeRecipe.value?.slug == slug) {
                        activeRecipe.value = activeRecipe.value?.copy(wantToTry = nowSaved)
                    }
                    statusMessage.value = if (nowSaved) "Added to Want to Try" else "Removed from Want to Try"
                }
        }
    }

    fun addMealPlan(date: String, entryType: String, recipeId: String?, title: String = "") {
        viewModelScope.launch {
            repo.addMealPlan(date, entryType, recipeId, title)
                .onSuccess { statusMessage.value = "Added to Meal Plan ($date)" }
                .onFailure { statusMessage.value = "Could not add to plan: ${it.message}" }
        }
    }

    fun deleteMealPlan(id: Int) {
        viewModelScope.launch {
            repo.deleteMealPlan(id)
        }
    }

    /** Plans a Want to Try queue recipe (drag-drop or 1-tap) and takes it off the queue, like the web planner. */
    fun planFromQueue(recipe: CachedRecipeEntity, date: String, entryType: String = "dinner") {
        viewModelScope.launch {
            repo.addMealPlan(date, entryType, recipe.id, recipe.name)
                .onSuccess {
                    statusMessage.value = "Planned ${recipe.name} for $date"
                    repo.toggleWantToTry(recipe.slug, currentlyWantToTry = true)
                }
                .onFailure { statusMessage.value = "Could not add to plan: ${it.message}" }
        }
    }

    fun moveMealPlan(entry: CachedMealPlanEntity, newDateIso: String) {
        if (entry.date == newDateIso) return
        viewModelScope.launch {
            repo.moveMealPlan(entry, newDateIso)
                .onSuccess { statusMessage.value = "Moved ${entry.title} to $newDateIso" }
                .onFailure { statusMessage.value = "Could not move meal: ${it.message}" }
        }
    }

    /** Fetches meal plans for a range the planner navigated to when it falls outside the synced window. */
    fun ensureMealPlanRange(start: java.time.LocalDate, end: java.time.LocalDate) {
        if (!repo.hasCredentials()) return
        val (winStart, winEnd) = repo.defaultMealPlanWindow()
        if (!start.isBefore(winStart) && !end.isAfter(winEnd)) return
        viewModelScope.launch { repo.syncMealPlanRange(start, end) }
    }

    fun markMealPlanCooked(id: Int, recipeSlug: String?, rating: Int? = null, note: String? = null) {
        viewModelScope.launch {
            repo.markMealPlanCooked(id, recipeSlug, rating, note)
                .onSuccess { logged ->
                    statusMessage.value = if (logged) "Marked cooked and added your note to the Timeline" else "Marked cooked"
                    repo.fetchTimelineStats().onSuccess { timelineStats.value = it }
                }
                .onFailure { statusMessage.value = "Could not mark cooked: ${it.message}" }
        }
    }

    fun runSmartFill() {
        viewModelScope.launch {
            smartFillLoading.value = true
            repo.smartFillMealPlan()
                .onSuccess { smartFillResult.value = it }
                .onFailure { statusMessage.value = "Smart Fill unavailable: ${it.message}" }
            smartFillLoading.value = false
        }
    }

    fun addShoppingItem(listId: String, storeName: String, note: String, foodId: String? = null) {
        if (note.isBlank()) return
        viewModelScope.launch {
            repo.addShoppingItem(listId, storeName, note, foodId)
        }
    }

    fun addRecipeToShoppingList(listId: String, recipeId: String) {
        viewModelScope.launch {
            repo.addRecipeToShoppingList(listId, recipeId)
                .onSuccess { statusMessage.value = "Added ingredients to shopping list!" }
                .onFailure { statusMessage.value = "Could not add to list: ${it.message}" }
        }
    }

    fun toggleShoppingItem(item: CachedShoppingItemEntity, checked: Boolean) {
        viewModelScope.launch {
            repo.toggleShoppingItemOffline(item, checked)
        }
    }

    fun moveShoppingItemStore(item: CachedShoppingItemEntity, targetListId: String, targetStoreName: String) {
        viewModelScope.launch {
            repo.moveShoppingItemStore(item, targetListId, targetStoreName)
        }
    }

    fun deleteShoppingItem(id: String) {
        viewModelScope.launch {
            repo.deleteShoppingItem(id)
        }
    }

    fun clearCheckedItems() {
        viewModelScope.launch {
            shoppingItems.value.filter { it.checked }.forEach { item ->
                repo.deleteShoppingItem(item.id)
            }
        }
    }

    fun setPantryStatus(foodId: String, foodName: String, status: String) {
        viewModelScope.launch {
            repo.setPantryStatus(foodId, foodName, status)
        }
    }

    suspend fun lookupPantryBarcode(barcode: String) = repo.lookupPantryBarcode(barcode)

    suspend fun addPantryFood(name: String) = repo.addPantryFood(name).onSuccess { food ->
        if (allFoods.value.none { it.id == food.id }) allFoods.value += food
    }

    fun loadAllFoods() {
        if (allFoods.value.isNotEmpty()) return
        viewModelScope.launch {
            repo.fetchAllFoods().onSuccess { allFoods.value = it }
        }
    }

    fun loadTimeline() {
        viewModelScope.launch {
            repo.fetchTimelineStats().onSuccess { timelineStats.value = it }
            repo.fetchTimelineEvents().onSuccess { timelineEvents.value = it }
        }
    }

    fun sendChat(prompt: String, viewName: String, recipeSlug: String? = null) {
        val clean = prompt.trim()
        if (clean.isBlank() || chatLoading.value) return
        chatMessages.value = chatMessages.value + ChatMsg(isUser = true, text = clean)
        chatLoading.value = true
        viewModelScope.launch {
            repo.askKitchenAssistant(clean, viewName, recipeSlug)
                .onSuccess { reply ->
                    chatMessages.value = chatMessages.value + ChatMsg(isUser = false, text = reply)
                }
                .onFailure { err ->
                    chatMessages.value = chatMessages.value + ChatMsg(
                        isUser = false,
                        text = "Assistant unavailable: ${err.message}",
                    )
                }
            chatLoading.value = false
        }
    }

    companion object {
        private const val AUTO_SYNC_COOLDOWN_MS = 300_000L
        private const val DETAIL_PREFETCH_COOLDOWN_MS = 30 * 60_000L
        private const val SEARCH_DEBOUNCE_MS = 120L
    }

    fun resetChat() {
        chatMessages.value = emptyList()
        viewModelScope.launch { repo.resetKitchenAssistant() }
    }
}
