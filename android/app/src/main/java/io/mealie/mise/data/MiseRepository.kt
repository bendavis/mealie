package io.mealie.mise.data

import android.content.Context
import androidx.room.Room
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import io.mealie.mise.data.api.AddRecipeToListItemDto
import io.mealie.mise.data.api.AiChatContextDto
import io.mealie.mise.data.api.AiChatRequestDto
import io.mealie.mise.data.api.FoodItemDto
import io.mealie.mise.data.api.ImportUrlRequestDto
import io.mealie.mise.data.api.MarkCookedDto
import io.mealie.mise.data.api.MealPlanCreateDto
import io.mealie.mise.data.api.MealPlanEntryDto
import io.mealie.mise.data.api.MealieApiService
import io.mealie.mise.data.api.NutritionDto
import io.mealie.mise.data.api.PantryStatusUpdateDto
import io.mealie.mise.data.api.ParseIngredientsRequestDto
import io.mealie.mise.data.api.PatchIngredientsDto
import io.mealie.mise.data.api.RecipeIngredientDto
import io.mealie.mise.data.api.RecipeInstructionDto
import io.mealie.mise.data.api.ShoppingItemCreateDto
import io.mealie.mise.data.api.ShoppingItemUpdateDto
import io.mealie.mise.data.api.SmartFillOutDto
import io.mealie.mise.data.api.TimelineEventDto
import io.mealie.mise.data.api.TimelineStatsDto
import io.mealie.mise.data.local.CachedMealPlanEntity
import io.mealie.mise.data.local.CachedPantryEntity
import io.mealie.mise.data.local.CachedRecipeEntity
import io.mealie.mise.data.local.CachedShoppingItemEntity
import io.mealie.mise.data.local.CachedShoppingListEntity
import io.mealie.mise.data.local.MiseDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.time.LocalDate
import java.util.UUID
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

    fun getAccentName(): String = prefs.getString("accent_name", "Persimmon") ?: "Persimmon"
    fun setAccentName(name: String) {
        prefs.edit().putString("accent_name", name).apply()
    }

    fun getDarkModePref(): String = prefs.getString("dark_mode", "system") ?: "system"
    fun setDarkModePref(mode: String) {
        prefs.edit().putString("dark_mode", mode).apply()
    }

    fun hasCredentials(): Boolean = getServerUrl().isNotBlank() && getApiToken().isNotBlank()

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
            .readTimeout(30, TimeUnit.SECONDS)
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
    fun observeShoppingLists(): Flow<List<CachedShoppingListEntity>> = dao.observeShoppingLists()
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

    fun decodeNutrition(raw: String?): NutritionDto? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<NutritionDto>(raw) }.getOrNull()
    }

    suspend fun flushPendingShoppingMutations(): Int {
        val pending = dao.getPendingShoppingItems()
        if (pending.isEmpty()) return 0
        val api = createApi()
        var flushed = 0
        for (item in pending) {
            runCatching {
                if (item.id.startsWith("local-")) {
                    api.createShoppingItem(
                        ShoppingItemCreateDto(
                            shoppingListId = item.shoppingListId,
                            note = item.display,
                            checked = item.checked,
                        ),
                    )
                    dao.deleteShoppingItemLocal(item.id)
                } else {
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
                }
                flushed++
            }
        }
        return flushed
    }

    suspend fun syncAll(): Result<String> = runCatching {
        val api = createApi()
        val flushed = flushPendingShoppingMutations()

        // 0. Want-to-try IDs
        val wttIds = runCatching {
            api.getWantToTry().map { it.recipeId }.toSet()
        }.getOrDefault(emptySet())

        // 1. Paginate through recipes (preserving already-downloaded offline details)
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
                    totalTime = dto.totalTime ?: dto.performTime,
                    recipeYield = existing?.recipeYield,
                    recipeServings = existing?.recipeServings,
                    rating = dto.rating,
                    calories = dto.nutrition?.calories ?: existing?.calories,
                    protein = dto.nutrition?.proteinContent ?: existing?.protein,
                    nutritionJson = dto.nutrition?.let { json.encodeToString(it) } ?: existing?.nutritionJson,
                    categoriesText = dto.recipeCategory.joinToString(", ") { it.name },
                    tagsText = dto.tags.joinToString(", ") { it.name },
                    ingredientsJson = existing?.ingredientsJson,
                    instructionsJson = existing?.instructionsJson,
                    detailSynced = existing?.detailSynced ?: false,
                    wantToTry = dto.id in wttIds || (wttIds.isEmpty() && existing?.wantToTry == true),
                )
            }
            dao.upsertRecipes(entities)
            totalSynced += entities.size
            if (page >= res.total_pages) break
            page++
        }

        // 2. Shopping lists + items (with real store names)
        val lists = runCatching { api.getShoppingLists().items }.getOrDefault(emptyList())
        if (lists.isNotEmpty()) {
            dao.clearShoppingLists()
            dao.upsertShoppingLists(lists.map { CachedShoppingListEntity(it.id, it.name ?: "List") })
        }
        val listNames = lists.associate { it.id to (it.name ?: "List") }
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

        // 3. Meal plan: full current month + full next month, padded by a week on each side so the
        //    month grid's leading/trailing days are populated too.
        val (planStart, planEnd) = defaultMealPlanWindow()
        runCatching { api.getMealPlans(planStart.toString(), planEnd.toString()).items }
            .onSuccess { plans ->
                dao.deleteMealPlansBetween(planStart.toString(), planEnd.toString())
                dao.upsertMealPlans(plans.map { it.toEntity() })
            }

        // 4. Pantry statuses
        runCatching {
            val statuses = api.getPantryStatuses().statuses
            if (statuses.isNotEmpty()) {
                val foods = api.getFoods(perPage = 500).items.associateBy { it.id }
                dao.clearPantry()
                dao.upsertPantry(
                    statuses.mapNotNull { (foodId, status) ->
                        val foodName = foods[foodId]?.name ?: return@mapNotNull null
                        CachedPantryEntity(foodId = foodId, name = foodName, status = status)
                    },
                )
            }
        }

        val flushNote = if (flushed > 0) " · pushed $flushed offline edits" else ""
        "Synced $totalSynced recipes$flushNote"
    }

    suspend fun loadRecipeDetail(slug: String, forceRefresh: Boolean = false): CachedRecipeEntity? {
        val cached = dao.getRecipeBySlug(slug)
        if (!forceRefresh && cached != null && cached.detailSynced) {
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
                totalTime = detail.totalTime ?: detail.performTime,
                recipeYield = detail.recipeYield,
                recipeServings = detail.recipeServings,
                rating = detail.rating,
                calories = detail.nutrition?.calories,
                protein = detail.nutrition?.proteinContent,
                nutritionJson = detail.nutrition?.let { json.encodeToString(it) },
                categoriesText = detail.recipeCategory.joinToString(", ") { it.name },
                tagsText = detail.tags.joinToString(", ") { it.name },
                ingredientsJson = json.encodeToString(detail.recipeIngredient),
                instructionsJson = json.encodeToString(detail.recipeInstructions),
                detailSynced = true,
                wantToTry = cached?.wantToTry ?: false,
            )
            dao.upsertRecipe(updated)
            updated
        }.getOrElse { cached }
    }

    suspend fun downloadAllDetailsOffline(
        limit: Int = Int.MAX_VALUE,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result<String> = runCatching {
        val unsynced = dao.getUnsyncedDetailRecipes().take(limit)
        if (unsynced.isEmpty()) return@runCatching "All cached recipes are ready offline"
        val api = createApi()
        var done = 0
        for (rec in unsynced) {
            runCatching {
                val detail = api.getRecipeDetail(rec.slug)
                dao.upsertRecipe(
                    rec.copy(
                        imageVersion = detail.image ?: rec.imageVersion,
                        recipeYield = detail.recipeYield,
                        recipeServings = detail.recipeServings,
                        calories = detail.nutrition?.calories ?: rec.calories,
                        protein = detail.nutrition?.proteinContent ?: rec.protein,
                        nutritionJson = detail.nutrition?.let { json.encodeToString(it) } ?: rec.nutritionJson,
                        ingredientsJson = json.encodeToString(detail.recipeIngredient),
                        instructionsJson = json.encodeToString(detail.recipeInstructions),
                        detailSynced = true,
                    ),
                )
            }
            done++
            onProgress(done, unsynced.size)
        }
        "Downloaded $done full recipes for offline use"
    }

    suspend fun fixUnscaledIngredients(recipe: CachedRecipeEntity): Result<CachedRecipeEntity> = runCatching {
        val api = createApi()
        val orig = decodeIngredients(recipe.ingredientsJson)
        val rawLines = orig.map { (it.originalText ?: it.note ?: it.display ?: "").trim() }
        var parsed: List<RecipeIngredientDto>? = null
        for (parser in listOf("openai", "nlp", "brute")) {
            val attempt = runCatching {
                api.parseIngredients(ParseIngredientsRequestDto(parser = parser, ingredients = rawLines))
            }.getOrNull()
            if (attempt != null && attempt.size == orig.size) {
                parsed = attempt.map { it.ingredient }
                break
            }
        }
        val fixed = parsed ?: error("Could not parse ingredients")
        val merged = orig.mapIndexed { idx, old ->
            val p = fixed[idx]
            old.copy(
                quantity = p.quantity ?: old.quantity ?: 0.0,
                unit = p.unit ?: old.unit,
                food = p.food ?: old.food,
                note = p.note ?: "",
                originalText = old.originalText ?: rawLines[idx],
                disableAmount = false,
            )
        }
        val saved = api.patchRecipeIngredients(recipe.slug, PatchIngredientsDto(merged))
        val updated = recipe.copy(
            ingredientsJson = json.encodeToString(saved.recipeIngredient),
            detailSynced = true,
        )
        dao.upsertRecipe(updated)
        updated
    }

    suspend fun importSharedUrl(url: String): Result<String> = runCatching {
        createApi().importRecipeUrl(ImportUrlRequestDto(url.trim()))
    }

    suspend fun toggleWantToTry(slug: String, currentlyWantToTry: Boolean): Result<Boolean> = runCatching {
        val next = !currentlyWantToTry
        dao.setWantToTryLocal(slug, next)
        if (next) createApi().addWantToTry(slug) else createApi().removeWantToTry(slug)
        next
    }

    suspend fun addMealPlan(date: String, entryType: String, recipeId: String?, title: String = ""): Result<Unit> = runCatching {
        val created = createApi().createMealPlan(
            MealPlanCreateDto(date = date, entryType = entryType, title = title, recipeId = recipeId),
        )
        dao.upsertMealPlans(
            listOf(
                CachedMealPlanEntity(
                    id = created.id,
                    date = created.date,
                    entryType = created.entryType,
                    title = created.recipe?.name ?: created.title ?: title,
                    recipeId = created.recipe?.id ?: created.recipeId,
                    recipeSlug = created.recipe?.slug,
                    recipeImage = created.recipe?.image,
                    cooked = created.cooked,
                ),
            ),
        )
    }

    /** First of this month − 7 days through end of next month + 7 days. */
    fun defaultMealPlanWindow(today: LocalDate = LocalDate.now()): Pair<LocalDate, LocalDate> {
        val start = today.withDayOfMonth(1).minusDays(7)
        val end = today.plusMonths(1).let { it.withDayOfMonth(it.lengthOfMonth()) }.plusDays(7)
        return start to end
    }

    /** Refreshes one date range (e.g. a month the user navigated to) without touching other cached days. */
    suspend fun syncMealPlanRange(start: LocalDate, end: LocalDate): Result<Int> = runCatching {
        val plans = createApi().getMealPlans(start.toString(), end.toString()).items
        dao.deleteMealPlansBetween(start.toString(), end.toString())
        dao.upsertMealPlans(plans.map { it.toEntity() })
        plans.size
    }

    /**
     * Moves a planned meal to another day. Room is updated first so the calendar reacts instantly;
     * PUT /api/households/mealplans/{id} is a full replace (PlanEntryUpdate), so the server copy is
     * fetched raw, only its date is changed (endDate cleared), and it is sent back.
     * On failure the local date is reverted.
     */
    suspend fun moveMealPlan(entry: CachedMealPlanEntity, newDateIso: String): Result<Unit> {
        if (entry.date == newDateIso) return Result.success(Unit)
        dao.setMealPlanDateLocal(entry.id, newDateIso)
        return runCatching {
            val api = createApi()
            val raw = api.getMealPlanRaw(entry.id)
            val updated = buildJsonObject {
                raw.forEach { (k, v) -> put(k, v) }
                put("date", JsonPrimitive(newDateIso))
                // Every drop target here is a single day, so (like the web planner) the moved entry
                // becomes a single-day entry: end_date must be null or exactly date + 6.
                if ("endDate" in raw) put("endDate", JsonNull)
                if ("end_date" in raw) put("end_date", JsonNull)
            }
            val saved = api.updateMealPlanRaw(entry.id, updated)
            dao.upsertMealPlans(listOf(saved.toEntity()))
            Unit
        }.onFailure {
            dao.setMealPlanDateLocal(entry.id, entry.date)
        }
    }

    private fun MealPlanEntryDto.toEntity(fallbackTitle: String = "Planned Meal"): CachedMealPlanEntity =
        CachedMealPlanEntity(
            id = id,
            date = date,
            entryType = entryType,
            title = recipe?.name ?: title?.takeIf { it.isNotBlank() } ?: fallbackTitle,
            recipeId = recipe?.id ?: recipeId,
            recipeSlug = recipe?.slug,
            recipeImage = recipe?.image,
            cooked = cooked,
        )

    suspend fun deleteMealPlan(id: Int): Result<Unit> = runCatching {
        dao.deleteMealPlanLocal(id)
        createApi().deleteMealPlan(id)
    }

    suspend fun markMealPlanCooked(id: Int, rating: Int? = null, note: String? = null): Result<Unit> = runCatching {
        dao.setMealPlanCookedLocal(id, true)
        createApi().markMealPlanCooked(id, MarkCookedDto(cooked = true, createTimelineEvent = true, note = note, rating = rating))
    }

    suspend fun smartFillMealPlan(): Result<SmartFillOutDto> = runCatching {
        createApi().smartFillMealPlan()
    }

    suspend fun addShoppingItem(listId: String, storeName: String, note: String, foodId: String? = null): Result<Unit> = runCatching {
        val tempId = "local-${UUID.randomUUID()}"
        dao.upsertShoppingItem(
            CachedShoppingItemEntity(
                id = tempId,
                shoppingListId = listId,
                storeName = storeName,
                display = note.trim(),
                checked = false,
                pendingSync = true,
            ),
        )
        runCatching {
            createApi().createShoppingItem(
                ShoppingItemCreateDto(shoppingListId = listId, note = note.trim(), foodId = foodId),
            )
            dao.deleteShoppingItemLocal(tempId)
            syncAll()
        }
    }

    suspend fun addRecipeToShoppingList(listId: String, recipeId: String): Result<Unit> = runCatching {
        createApi().addRecipesToShoppingList(listId, listOf(AddRecipeToListItemDto(recipeId = recipeId)))
        syncAll()
    }

    suspend fun toggleShoppingItemOffline(item: CachedShoppingItemEntity, checked: Boolean) {
        dao.toggleShoppingItemOffline(item.id, checked)
        if (!item.id.startsWith("local-")) {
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
    }

    suspend fun moveShoppingItemStore(item: CachedShoppingItemEntity, targetListId: String, targetStoreName: String) {
        dao.moveShoppingItemOffline(item.id, targetListId, targetStoreName)
        if (!item.id.startsWith("local-")) {
            runCatching {
                createApi().updateShoppingItem(
                    item.id,
                    ShoppingItemUpdateDto(
                        id = item.id,
                        shoppingListId = targetListId,
                        checked = item.checked,
                        note = item.display,
                    ),
                )
                dao.markShoppingItemSynced(item.id)
            }
        }
    }

    suspend fun deleteShoppingItem(id: String) {
        dao.deleteShoppingItemLocal(id)
        if (!id.startsWith("local-")) {
            runCatching { createApi().deleteShoppingItem(id) }
        }
    }

    suspend fun setPantryStatus(foodId: String, foodName: String, status: String): Result<Unit> = runCatching {
        if (status == "out") {
            dao.deletePantryItemLocal(foodId)
        } else {
            dao.upsertPantryItem(CachedPantryEntity(foodId = foodId, name = foodName, status = status))
        }
        createApi().setPantryStatus(foodId, PantryStatusUpdateDto(status))
    }

    suspend fun fetchAllFoods(): Result<List<FoodItemDto>> = runCatching {
        createApi().getFoods(perPage = 500).items
    }

    suspend fun fetchTimelineStats(): Result<TimelineStatsDto> = runCatching {
        createApi().getTimelineStats()
    }

    suspend fun fetchTimelineEvents(): Result<List<TimelineEventDto>> = runCatching {
        createApi().getTimelineEvents(page = 1, perPage = 40).items
    }

    suspend fun askKitchenAssistant(prompt: String, view: String, recipeSlug: String?): Result<String> = runCatching {
        createApi().chatKitchenAssistant(
            AiChatRequestDto(
                message = prompt,
                context = AiChatContextDto(view = view, recipeSlug = recipeSlug),
            ),
        ).reply
    }

    suspend fun resetKitchenAssistant() {
        runCatching { createApi().resetKitchenAssistant() }
    }
}
