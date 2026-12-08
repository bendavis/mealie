package io.mealie.mise.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.mealie.mise.data.MiseRepository
import io.mealie.mise.data.local.CachedRecipeEntity
import io.mealie.mise.data.local.CachedShoppingItemEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MiseViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = MiseRepository(application)

    val recipes: StateFlow<List<CachedRecipeEntity>> = repo.observeRecipes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val shoppingItems: StateFlow<List<CachedShoppingItemEntity>> = repo.observeShoppingItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val serverUrl = MutableStateFlow(repo.getServerUrl())
    val apiToken = MutableStateFlow(repo.getApiToken())
    val statusMessage = MutableStateFlow("")
    val aiReply = MutableStateFlow("")
    val syncing = MutableStateFlow(false)

    fun saveAndSync(url: String, token: String) {
        repo.saveCredentials(url, token)
        serverUrl.value = repo.getServerUrl()
        apiToken.value = repo.getApiToken()
        syncNow()
    }

    fun syncNow() {
        viewModelScope.launch {
            syncing.value = true
            statusMessage.value = "Syncing with Mealie..."
            repo.syncAll()
                .onSuccess { statusMessage.value = it }
                .onFailure { statusMessage.value = "Sync failed: ${it.message}" }
            syncing.value = false
        }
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

    fun toggleShoppingItem(id: String, checked: Boolean) {
        viewModelScope.launch {
            repo.toggleShoppingItemOffline(id, checked)
        }
    }

    fun addWantToTry(slug: String) {
        viewModelScope.launch {
            repo.markWantToTry(slug)
                .onSuccess { statusMessage.value = "Saved to Want to Try Soon" }
                .onFailure { statusMessage.value = "Could not update Want to Try" }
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
