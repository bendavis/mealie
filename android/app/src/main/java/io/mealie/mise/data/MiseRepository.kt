package io.mealie.mise.data

import android.content.Context
import androidx.room.Room
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import io.mealie.mise.data.api.AiChatRequestDto
import io.mealie.mise.data.api.ImportUrlRequestDto
import io.mealie.mise.data.api.MealieApiService
import io.mealie.mise.data.api.RecipeIngredientDto
import io.mealie.mise.data.api.RecipeInstructionDto
import io.mealie.mise.data.api.ShoppingItemUpdateDto
import io.mealie.mise.data.local.CachedMealPlanEntity
import io.mealie.mise.data.local.CachedPantryEntity
import io.mealie.mise.data.local.CachedRecipeEntity
import io.mealie.mise.data.local.CachedShoppingItemEntity
import io.mealie.mise.data.local.MiseDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.time.LocalDate
import java.util.concurrent.TimeUnit

class MiseRepository(context: Context) {
    private val prefs = context.getSharedPreferences("mise_prefs", Context.MODE_PRIVATE)
    private val db = Room.databaseBuilder(
        context.applicationContext,
        MiseDatabase::class.java,
        "mise_mealie.db",
    ).fallbackToDestructiveMigration().build()

    private val dao = db.miseDao()
    val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun getServerUrl(): String =
        prefs.getString("server_url", "https://mealie.davis.ninja") ?: "https://mealie.davis.ninja"

    fun getApiToken(): String = prefs.getString("api_token", "") ?: ""

    fun saveCredentials(url: String, token: String) {
        prefs.edit()
            .putString("server_url", url.trim().trimEnd('/'))
            .putString("api_token", token.trim())
            .apply()
    }

    fun recipeImageUrl(recipeId: String?, imageVersion: String?): String? {
        if (recipeId.isNullOrBlank()) return null
        val base = getServerUrl().trimEnd('/')
        val v = imageVersion?.takeIf { it.isNotBlank() }?.let { "?version=$it" } ?: ""
        return "$base/api/media/recipes/$recipeId/images/min-original.webp$v"
    }

    private fun createApi(urlOverride: String? = null, tokenOverride: String? = null): MealieApiService {
        val baseUrl = (urlOverride ?: getServerUrl()).trim().trimEnd('/') + "/"
        val token = tokenOverride ?: getApiToken()
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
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

    suspend fun loginWithPassword(url: String, username: String, password: String): Result<String> = runCatching {
        val cleanUrl = url.trim().trimEnd('/')
        val api = createApi(urlOverride = cleanUrl, tokenOverride = "")
        val res = api.login(username.trim(), password)
        saveCredentials(cleanUrl, res.access_token)
        res.access_token
    }

    fun observeRecipes(): Flow<List<CachedRecipeEntity>> = dao.observeRecipes()
    fun observeShoppingItems(): Flow<List<CachedShoppingItemEntity>> = dao.observeShoppingItems()
    fun observeMealPlans(): Flow<List<CachedMealPlanEntity>> = dao.observeMealPlans()
    fun observePantry(): Flow<List<CachedPantryEntity>> = dao.observePantry()

    fun decodeIngredients(raw: String?): List<RecipeIngredientDto> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<RecipeIngredientDto>>(raw) }.getOrDefault(emptyList())
    }

    fun decodeInstructions(raw: String?): List<RecipeInstructionDto> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<RecipeInstructionDto>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun flushPendingShoppingMutations(): Int {
        val pending = dao.getPendingShoppingItems()
        if (pending.isEmpty()) return 0
        val api = createApi()
        var flushed = 0
        for (item in pending) {
            runCatching {
                api.updateShoppingItem(
                    item.id,
                    ShoppingItemUpdateDto(
                        id = item.id,
                        shoppingListId = item.shoppingListId,
                        checked = item.checked,
                        note = item.display,
                    ),
                )
                dao.markShoppingItemSynced(item.id)
                flushed++
            }
        }
        return flushed
    }

    suspend fun syncAll(): Result<String> = runCatching {
        val api = createApi()
        val flushed = flushPendingShoppingMutations()

        // 1. Paginate through recipes (preserve already-downloaded offline details!)
        var page = 1
        var totalSynced = 0
        while (page <= 40) {
            val res = api.getRecipes(page = page, perPage = 100)
            if (res.items.isEmpty()) break
            val entities = res.items.map { dto ->
                val existing = dao.getRecipeBySlug(dto.slug)
                CachedRecipeEntity(
                    id = dto.id,
                    slug = dto.slug,
                    name = dto.name,
                    description = dto.description,
                    imageVersion = dto.image,
                    totalTime = dto.totalTime,
                    recipeYield = existing?.recipeYield,
                    rating = dto.rating,
                    calories = dto.nutrition?.calories ?: existing?.calories,
                    protein = dto.nutrition?.proteinContent ?: existing?.protein,
                    ingredientsJson = existing?.ingredientsJson,
                    instructionsJson = existing?.instructionsJson,
                    detailSynced = existing?.detailSynced ?: false,
                    wantToTry = existing?.wantToTry ?: false,
                )
            }
            dao.upsertRecipes(entities)
            totalSynced += entities.size
            if (page >= res.total_pages) break
            page++
        }

        // 2. Shopping lists + items (with real store names)
        val listNames = runCatching {
            api.getShoppingLists().items.associate { it.id to (it.name ?: "List") }
        }.getOrDefault(emptyMap())
        val items = api.getShoppingItems(perPage = 500).items
        dao.clearSyncedShoppingItems()
        dao.upsertShoppingItems(
            items.map {
                CachedShoppingItemEntity(
                    id = it.id,
                    shoppingListId = it.shoppingListId,
                    storeName = listNames[it.shoppingListId] ?: "List",
                    display = it.display ?: it.note ?: "Item",
                    checked = it.checked,
                    pendingSync = false,
                )
            },
        )

        // 3. Upcoming 14-day meal plan
        val today = LocalDate.now()
        val plans = runCatching {
            api.getMealPlans(today.toString(), today.plusDays(14).toString()).items
        }.getOrDefault(emptyList())
        dao.clearMealPlans()
        dao.upsertMealPlans(
            plans.map { p ->
                CachedMealPlanEntity(
                    id = p.id,
                    date = p.date,
                    entryType = p.entryType,
                    title = p.recipe?.name ?: p.title ?: "Planned Meal",
                    recipeId = p.recipe?.id ?: p.recipeId,
                    recipeSlug = p.recipe?.slug,
                    recipeImage = p.recipe?.image,
                    cooked = p.cooked,
                )
            },
        )

        // 4. Pantry statuses
        runCatching {
            val statuses = api.getPantryStatuses().statuses
            if (statuses.isNotEmpty()) {
                val foods = api.getFoods(perPage = 300).items.associateBy { it.id }
                dao.clearPantry()
                dao.upsertPantry(
                    statuses.mapNotNull { (foodId, status) ->
                        val foodName = foods[foodId]?.name ?: return@mapNotNull null
                        CachedPantryEntity(foodId = foodId, name = foodName, status = status)
                    },
                )
            }
        }

        val flushNote = if (flushed > 0) " · pushed $flushed offline changes" else ""
        "Synced $totalSynced recipes, ${items.size} list items, ${plans.size} planned meals$flushNote"
    }

    suspend fun loadRecipeDetail(slug: String): CachedRecipeEntity? {
        val cached = dao.getRecipeBySlug(slug)
        if (cached != null && cached.detailSynced) {
            return cached
        }
        return runCatching {
            val detail = createApi().getRecipeDetail(slug)
            val updated = CachedRecipeEntity(
                id = detail.id,
                slug = detail.slug,
                name = detail.name,
                description = detail.description,
                imageVersion = detail.image,
                totalTime = detail.totalTime,
                recipeYield = detail.recipeYield,
                rating = detail.rating,
                calories = detail.nutrition?.calories,
                protein = detail.nutrition?.proteinContent,
                ingredientsJson = json.encodeToString(detail.recipeIngredient),
                instructionsJson = json.encodeToString(detail.recipeInstructions),
                detailSynced = true,
                wantToTry = cached?.wantToTry ?: false,
            )
            dao.upsertRecipe(updated)
            updated
        }.getOrElse { cached }
    }

    suspend fun downloadAllDetailsOffline(onProgress: (done: Int, total: Int) -> Unit): Result<String> = runCatching {
        val unsynced = dao.getUnsyncedDetailRecipes()
        if (unsynced.isEmpty()) return@runCatching "All cached recipes are already downloaded for offline use!"
        val api = createApi()
        var done = 0
        for (rec in unsynced) {
            runCatching {
                val detail = api.getRecipeDetail(rec.slug)
                dao.upsertRecipe(
                    rec.copy(
                        imageVersion = detail.image ?: rec.imageVersion,
                        recipeYield = detail.recipeYield,
                        calories = detail.nutrition?.calories ?: rec.calories,
                        protein = detail.nutrition?.proteinContent ?: rec.protein,
                        ingredientsJson = json.encodeToString(detail.recipeIngredient),
                        instructionsJson = json.encodeToString(detail.recipeInstructions),
                        detailSynced = true,
                    ),
                )
            }
            done++
            onProgress(done, unsynced.size)
        }
        "Downloaded $done full recipes for offline cooking!"
    }

    suspend fun importSharedUrl(url: String): Result<String> = runCatching {
        createApi().importRecipeUrl(ImportUrlRequestDto(url))
    }

    suspend fun markWantToTry(slug: String): Result<Unit> = runCatching {
        createApi().addWantToTry(slug)
    }

    suspend fun toggleShoppingItemOffline(item: CachedShoppingItemEntity, checked: Boolean) {
        dao.toggleShoppingItemOffline(item.id, checked)
        // Best-effort immediate push; stays queued in Room if offline
        runCatching {
            createApi().updateShoppingItem(
                item.id,
                ShoppingItemUpdateDto(
                    id = item.id,
                    shoppingListId = item.shoppingListId,
                    checked = checked,
                    note = item.display,
                ),
            )
            dao.markShoppingItemSynced(item.id)
        }
    }

    suspend fun askKitchenAssistant(prompt: String): Result<String> = runCatching {
        createApi().chatKitchenAssistant(AiChatRequestDto(prompt)).reply
    }
}
