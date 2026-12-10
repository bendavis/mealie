package io.mealie.mise.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.mealie.mise.data.MiseRepository
import io.mealie.mise.data.api.RecipeIngredientDto
import io.mealie.mise.data.api.RecipeInstructionDto
import io.mealie.mise.data.local.CachedMealPlanEntity
import io.mealie.mise.data.local.CachedPantryEntity
import io.mealie.mise.data.local.CachedRecipeEntity
import io.mealie.mise.data.local.CachedShoppingItemEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MiseViewModel(application: Application) : AndroidViewModel(application) {
    val repo = MiseRepository(application)

    val recipes: StateFlow<List<CachedRecipeEntity>> = repo.observeRecipes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val shoppingItems: StateFlow<List<CachedShoppingItemEntity>> = repo.observeShoppingItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val mealPlans: StateFlow<List<CachedMealPlanEntity>> = repo.observeMealPlans()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pantryItems: StateFlow<List<CachedPantryEntity>> = repo.observePantry()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val serverUrl = MutableStateFlow(repo.getServerUrl())
    val apiToken = MutableStateFlow(repo.getApiToken())
    val statusMessage = MutableStateFlow("")
    val aiReply = MutableStateFlow("")
    val syncing = MutableStateFlow(false)
    val offlineDownloadProgress = MutableStateFlow<Pair<Int, Int>?>(null)

    val activeRecipe = MutableStateFlow<CachedRecipeEntity?>(null)
    val loadingDetail = MutableStateFlow(false)

    fun decodeIngredients(recipe: CachedRecipeEntity?): List<RecipeIngredientDto> =
        repo.decodeIngredients(recipe?.ingredientsJson)

    fun decodeInstructions(recipe: CachedRecipeEntity?): List<RecipeInstructionDto> =
        repo.decodeInstructions(recipe?.instructionsJson)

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
                    statusMessage.value = "Signed in! Syncing library..."
                    repo.syncAll()
                        .onSuccess { statusMessage.value = it }
                        .onFailure { statusMessage.value = "Sync failed: ${it.message}" }
                }
                .onFailure { statusMessage.value = "Sign-in failed: ${it.message}" }
            syncing.value = false
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            syncing.value = true
            statusMessage.value = "Syncing with Mealie..."
            repo.syncAll()
                .onSuccess { statusMessage.value = it }
                .onFailure { statusMessage.value = "Offline mode — showing cached data (${it.message})" }
            syncing.value = false
        }
    }

    fun downloadAllOffline() {
        viewModelScope.launch {
            syncing.value = true
            offlineDownloadProgress.value = 0 to 1
            repo.downloadAllDetailsOffline { done, total ->
                offlineDownloadProgress.value = done to total
                statusMessage.value = "Downloading offline recipes ($done / $total)..."
            }
                .onSuccess { statusMessage.value = it }
                .onFailure { statusMessage.value = "Offline download interrupted: ${it.message}" }
            offlineDownloadProgress.value = null
            syncing.value = false
        }
    }

    fun openRecipe(slug: String) {
        viewModelScope.launch {
            loadingDetail.value = true
            activeRecipe.value = repo.loadRecipeDetail(slug)
            loadingDetail.value = false
        }
    }

    fun closeRecipe() {
        activeRecipe.value = null
    }

    fun importUrl(url: String) {
        viewModelScope.launch {
            statusMessage.value = "Importing recipe..."
            repo.importSharedUrl(url)
                .onSuccess { slug ->
                    statusMessage.value = "Imported recipe: $slug"
                    syncNow()
                }
                .onFailure { statusMessage.value = "Import failed: ${it.message}" }
        }
    }

    fun toggleShoppingItem(item: CachedShoppingItemEntity, checked: Boolean) {
        viewModelScope.launch {
            repo.toggleShoppingItemOffline(item, checked)
        }
    }

    fun addWantToTry(slug: String) {
        viewModelScope.launch {
            repo.markWantToTry(slug)
                .onSuccess { statusMessage.value = "Saved to Want to Try Soon" }
                .onFailure { statusMessage.value = "Could not update Want to Try (offline?)" }
        }
    }

    fun askAi(prompt: String) {
        if (prompt.isBlank()) return
        viewModelScope.launch {
            aiReply.value = "Thinking..."
            repo.askKitchenAssistant(prompt)
                .onSuccess { aiReply.value = it }
                .onFailure { aiReply.value = "Assistant unavailable: ${it.message}" }
        }
    }
}
