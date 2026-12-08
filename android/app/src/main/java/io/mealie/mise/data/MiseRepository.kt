package io.mealie.mise.data

import android.content.Context
import androidx.room.Room
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import io.mealie.mise.data.api.AiChatRequestDto
import io.mealie.mise.data.api.ImportUrlRequestDto
import io.mealie.mise.data.api.MealieApiService
import io.mealie.mise.data.local.CachedRecipeEntity
import io.mealie.mise.data.local.CachedShoppingItemEntity
import io.mealie.mise.data.local.MiseDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit

class MiseRepository(context: Context) {
    private val prefs = context.getSharedPreferences("mise_prefs", Context.MODE_PRIVATE)
    private val db = Room.databaseBuilder(
        context.applicationContext,
        MiseDatabase::class.java,
        "mise_mealie.db",
    ).fallbackToDestructiveMigration().build()

    private val dao = db.miseDao()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun getServerUrl(): String = prefs.getString("server_url", "http://10.0.2.2:9000") ?: "http://10.0.2.2:9000"
    fun getApiToken(): String = prefs.getString("api_token", "") ?: ""

    fun saveCredentials(url: String, token: String) {
        prefs.edit()
            .putString("server_url", url.trim().trimEnd('/'))
            .putString("api_token", token.trim())
            .apply()
    }

    private fun createApi(): MealieApiService {
        val baseUrl = getServerUrl().trimEnd('/') + "/"
        val token = getApiToken()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request().newBuilder().apply {
                    if (token.isNotBlank()) {
                        addHeader("Authorization", "Bearer $token")
                    }
                }.build()
                chain.proceed(req)
            }
            .build()

        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(MealieApiService::class.java)
    }

    fun observeRecipes(): Flow<List<CachedRecipeEntity>> = dao.observeRecipes()
    fun observeShoppingItems(): Flow<List<CachedShoppingItemEntity>> = dao.observeShoppingItems()

    suspend fun syncAll(): Result<String> = runCatching {
        val api = createApi()
        val recipes = api.getRecipes(page = 1, perPage = 100).items
        dao.upsertRecipes(
            recipes.map {
                CachedRecipeEntity(
                    id = it.id,
                    slug = it.slug,
                    name = it.name,
                    description = it.description,
                    totalTime = it.totalTime,
                    rating = it.rating,
                )
            },
        )

        val items = api.getShoppingItems(perPage = 250).items
        dao.upsertShoppingItems(
            items.map {
                CachedShoppingItemEntity(
                    id = it.id,
                    shoppingListId = it.shoppingListId,
                    storeName = "List",
                    display = it.display ?: it.note ?: "Item",
                    checked = it.checked,
                    pendingSync = false,
                )
            },
        )
        "Synced ${recipes.size} recipes and ${items.size} shopping items"
    }

    suspend fun importSharedUrl(url: String): Result<String> = runCatching {
        createApi().importRecipeUrl(ImportUrlRequestDto(url))
    }

    suspend fun markWantToTry(slug: String): Result<Unit> = runCatching {
        createApi().addWantToTry(slug)
    }

    suspend fun toggleShoppingItemOffline(id: String, checked: Boolean) {
        dao.toggleShoppingItemOffline(id, checked)
    }

    suspend fun askKitchenAssistant(prompt: String): Result<String> = runCatching {
        createApi().chatKitchenAssistant(AiChatRequestDto(prompt)).reply
    }
}
