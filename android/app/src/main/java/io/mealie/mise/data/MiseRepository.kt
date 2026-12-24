package io.mealie.mise.data

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.room.withTransaction
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import io.mealie.mise.data.api.AddRecipeToListItemDto
import io.mealie.mise.data.api.AiChatContextDto
import io.mealie.mise.data.api.AiChatRequestDto
import io.mealie.mise.data.api.ApiTokenCreateDto
import io.mealie.mise.data.api.FoodItemDto
import io.mealie.mise.data.api.ImportUrlRequestDto
import io.mealie.mise.data.api.MarkCookedDto
import io.mealie.mise.data.api.MealPlanCreateDto
import io.mealie.mise.data.api.MealPlanEntryDto
import io.mealie.mise.data.api.MealieApiService
import io.mealie.mise.data.api.NutritionDto
import io.mealie.mise.data.api.PantryFoodCreateDto
import io.mealie.mise.data.api.PantryProductDto
import io.mealie.mise.data.api.PantryStatusUpdateDto
import io.mealie.mise.data.api.ParseIngredientsRequestDto
import io.mealie.mise.data.api.PatchIngredientsDto
import io.mealie.mise.data.api.RecipeDetailDto
import io.mealie.mise.data.api.RecipeIngredientDto
import io.mealie.mise.data.api.RecipeInstructionDto
import io.mealie.mise.data.api.RecipeSummaryDto
import io.mealie.mise.data.api.ShoppingItemCreateDto
import io.mealie.mise.data.api.SmartFillOutDto
import io.mealie.mise.data.api.TimelineEventDto
import io.mealie.mise.data.api.TimelineStatsDto
import io.mealie.mise.data.api.UserRatingUpdateDto
import io.mealie.mise.data.local.CachedMealPlanEntity
import io.mealie.mise.data.local.CachedPantryEntity
import io.mealie.mise.data.local.CachedRecipeEntity
import io.mealie.mise.data.local.CachedShoppingItemEntity
import io.mealie.mise.data.local.CachedShoppingListEntity
import io.mealie.mise.data.local.MiseDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Outcome of one recipe sync pass. */
/** A recipe row from [MiseRepository.loadRecipeDetail], plus why its full detail could not be downloaded. */
data class RecipeDetailLoad(val recipe: CachedRecipeEntity?, val error: String?)

data class RecipeSyncResult(val changed: Int, val incremental: Boolean, val removed: Int)

class MiseRepository(context: Context) {
    private val prefs = context.getSharedPreferences("mise_prefs", Context.MODE_PRIVATE)
    private val db = MiseDatabase.get(context)

    private val dao = db.miseDao()
    // encodeDefaults: without it a value equal to the Kotlin default (entryType = "dinner", quantity = 1.0) is left
    // out of request bodies and the server applies its own default instead (a "dinner" plan saved as breakfast).
    // explicitNulls = false keeps null optionals out of bodies, since some server fields reject an explicit null.
    @OptIn(ExperimentalSerializationApi::class)
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        explicitNulls = false
        coerceInputValues = true
    }

    fun getServerUrl(): String =
        prefs.getString("server_url", "") ?: ""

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
        val cleanUrl = url.trim().trimEnd('/')
        val serverChanged = cleanUrl != prefs.getString("server_url", null)?.trimEnd('/')
        prefs.edit()
            .putString("server_url", cleanUrl)
            .putString("api_token", token.trim())
            .apply {
                // A different server's recipes are not covered by the old watermark: force a full sync next time.
                if (serverChanged) remove(KEY_LAST_RECIPE_SYNC).remove(KEY_LAST_SYNC_MS)
            }
            .apply()
    }

    /** Wall-clock ms of the last fully successful [syncAll]/[fullResync], or 0. */
    fun lastSyncCompletedMs(): Long = prefs.getLong(KEY_LAST_SYNC_MS, 0L)

    suspend fun countUnsyncedDetails(): Int = withContext(Dispatchers.IO) { dao.countUnsyncedDetailRecipes() }

    fun recipeImageUrl(recipeId: String?, imageVersion: String?): String? {
        if (recipeId.isNullOrBlank()) return null
        val base = getServerUrl().trimEnd('/')
        val v = imageVersion?.takeIf { it.isNotBlank() }?.let { "?version=$it" } ?: ""
        return "$base/api/media/recipes/$recipeId/images/min-original.webp$v"
    }

    /**
     * Reuses one Retrofit service per (server, token) so every call shares OkHttp's connection pool
     * (keep-alive/TLS reuse) instead of building a new client + thread pools per request.
     */
    private fun createApi(urlOverride: String? = null, tokenOverride: String? = null): MealieApiService {
        val baseUrl = (urlOverride ?: getServerUrl()).trim().trimEnd('/') + "/"
        val token = tokenOverride ?: getApiToken()
        val key = "$baseUrl\u0000$token"
        cachedApi?.let { (k, svc) -> if (k == key) return svc }
        val client = sharedHttpClient.newBuilder()
            .addInterceptor { chain ->
                val req = chain.request().newBuilder().apply {
                    if (token.isNotBlank()) {
                        addHeader("Authorization", "Bearer $token")
                    }
                }.build()
                // Ask AI (agent turns run up to 240 s), URL import and the AI ingredient parser outlast the 30 s
                // default; everything else keeps the short timeout so an unreachable server is noticed quickly.
                val path = req.url.encodedPath
                val slow = LONG_RUNNING_PATHS.any { path.startsWith(it) }
                (if (slow) chain.withReadTimeout(LONG_READ_TIMEOUT_S, TimeUnit.SECONDS) else chain).proceed(req)
            }
            .build()

        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(MealieApiService::class.java)
            .also { cachedApi = key to it }
    }

    suspend fun loginWithPassword(url: String, username: String, password: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanUrl = url.trim().trimEnd('/')
                val api = createApi(urlOverride = cleanUrl, tokenOverride = "")
                val session = api.login(username.trim(), password).access_token
                // The login token expires after the server's TOKEN_TIME (48h by default), after which every
                // request fails with 401. Trade it for a long-lived API token so the app stays signed in.
                val token = runCatching {
                    createApi(urlOverride = cleanUrl, tokenOverride = session)
                        .createApiToken(ApiTokenCreateDto("Mise Android (${Build.MODEL})"))
                        .token
                }.onFailure { Log.w(TAG, "Could not create a long-lived API token; using the login token", it) }
                    .getOrDefault(session)
                saveCredentials(cleanUrl, token)
                token
            }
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

    fun buildSearchIndex(
        name: String,
        description: String?,
        categoriesText: String,
        tagsText: String,
        ingredients: List<RecipeIngredientDto>,
    ): String = buildString {
        append(name).append(' ')
        description?.let { append(it).append(' ') }
        append(categoriesText).append(' ').append(tagsText)
        for (ing in ingredients) {
            listOfNotNull(ing.food?.name, ing.note, ing.display, ing.originalText, ing.title)
                .filter { it.isNotBlank() }
                .distinct()
                .forEach { append(' ').append(it) }
        }
    }.lowercase()

    private fun parseInstant(raw: String?): Instant? {
        if (raw.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(raw).toInstant() }
            .recoverCatching { LocalDateTime.parse(raw).toInstant(ZoneOffset.UTC) } // naive server time is UTC
            .getOrNull()
    }

    /** Pushes every queued shopping edit. Callers must hold [shoppingMutex]. */
    private suspend fun flushPendingShoppingLocked(api: MealieApiService): Int =
        dao.getPendingShoppingItems().count { pushShoppingItemLocked(api, it) }

    /**
     * Sends one queued item's create, change or delete. Returns true when the item no longer needs sending.
     * Network and server errors leave it queued for the next sync; a 404 means the item (or its list) is gone
     * on the server, so the local row is dropped instead of retrying forever.
     */
    private suspend fun pushShoppingItemLocked(api: MealieApiService, item: CachedShoppingItemEntity): Boolean =
        runCatching {
            val legacyLocal = item.id.startsWith("local-") // queued before v5; the server picks the id
            when {
                item.pendingDelete -> {
                    val onServer = when {
                        legacyLocal -> false
                        item.pendingCreate -> shoppingItemExists(api, item.id)
                        else -> true
                    }
                    if (onServer) {
                        try {
                            api.deleteShoppingItem(item.id)
                        } catch (e: HttpException) {
                            if (e.code() != 404) throw e
                        }
                    }
                    dao.deleteShoppingItemLocal(item.id)
                }
                legacyLocal -> {
                    api.createShoppingItem(shoppingCreateDto(item, id = null))
                    dao.deleteShoppingItemLocal(item.id)
                }
                item.pendingCreate -> {
                    // A create whose response was lost may already be on the server: never post it twice.
                    if (shoppingItemExists(api, item.id)) {
                        updateShoppingItemFields(api, item.id, item.shoppingListId, item.checked)
                    } else {
                        api.createShoppingItem(shoppingCreateDto(item, id = item.id))
                    }
                    dao.markShoppingItemSynced(item.id, item.shoppingListId, item.checked)
                }
                else -> {
                    updateShoppingItemFields(api, item.id, item.shoppingListId, item.checked)
                    dao.markShoppingItemSynced(item.id, item.shoppingListId, item.checked)
                }
            }
        }.fold(
            onSuccess = { true },
            onFailure = { e ->
                if (e is HttpException && e.code() == 404) {
                    Log.w(TAG, "Shopping item ${item.id} is gone on the server; dropping the local copy")
                    dao.deleteShoppingItemLocal(item.id)
                    true
                } else {
                    Log.w(TAG, "Shopping item ${item.id} stays queued", e)
                    false
                }
            },
        )

    private suspend fun shoppingItemExists(api: MealieApiService, id: String): Boolean =
        try {
            api.getShoppingItemRaw(id)
            true
        } catch (e: HttpException) {
            if (e.code() == 404) false else throw e
        }

    private fun shoppingCreateDto(item: CachedShoppingItemEntity, id: String?) = ShoppingItemCreateDto(
        id = id,
        shoppingListId = item.shoppingListId,
        // With a food the server already shows its name; repeating it as the note displays "basil basil".
        note = if (item.foodId != null) "" else item.display,
        foodId = item.foodId,
        checked = item.checked,
    )

    /** Tries to send one item's queued edit right away; if that fails it stays queued for the next sync. */
    private suspend fun pushShoppingItemNow(id: String) {
        val api = runCatching { createApi() }.getOrNull() ?: return
        shoppingMutex.withLock {
            val row = dao.getShoppingItem(id) ?: return@withLock
            if (row.pendingSync) pushShoppingItemLocked(api, row)
        }
    }

    /**
     * Default sync: incremental recipe delta (usually a single page) + shopping, meal plans and pantry.
     * Falls back to a full pass automatically when there is no local cache or no watermark yet.
     */
    suspend fun syncAll(): Result<String> = syncEverything(forceFullRecipes = false)

    /** Manual full library refresh: re-pages every recipe and drops local recipes deleted on the server. */
    suspend fun fullResync(): Result<String> = syncEverything(forceFullRecipes = true)

    private suspend fun syncEverything(forceFullRecipes: Boolean): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val api = createApi()
            val flushed = shoppingMutex.withLock { flushPendingShoppingLocked(api) }
            val recipes = syncRecipes(api, forceFull = forceFullRecipes)
            syncShopping(api)
            syncDefaultMealPlans(api)
            syncPantry(api)
            prefs.edit().putLong(KEY_LAST_SYNC_MS, System.currentTimeMillis()).apply()

            val flushNote = if (flushed > 0) " · pushed $flushed offline edits" else ""
            val removedNote = if (recipes.removed > 0) " · removed ${recipes.removed}" else ""
            if (recipes.incremental) {
                if (recipes.changed == 0) "Up to date$flushNote" else "Synced ${recipes.changed} updated recipes$flushNote"
            } else {
                "Synced ${recipes.changed} recipes$removedNote$flushNote"
            }
        }
    }

    /**
     * Recipe summaries.
     * - Incremental (local cache + watermark present): orderBy=updated_at desc, stop at the first item strictly
     *   older than the watermark. Typically one request.
     * - Full: page through everything, then prune recipes the server no longer has.
     * The watermark is the newest server `updatedAt` seen (server clock, not device clock) and is only advanced
     * after a pass completes.
     */
    private suspend fun syncRecipes(api: MealieApiService, forceFull: Boolean): RecipeSyncResult {
        // null = fetch failed (keep local flags); empty set = server says nothing is queued.
        val wttIds: Set<String>? = runCatching { api.getWantToTry().map { it.recipeId }.toSet() }.getOrNull()

        val watermark = if (!forceFull && dao.countRecipes() > 0) {
            parseInstant(prefs.getString(KEY_LAST_RECIPE_SYNC, null))
        } else {
            null
        }
        val incremental = watermark != null
        var newest: Instant? = watermark
        val seenIds = if (incremental) null else HashSet<String>(4096)

        var page = 1
        var changed = 0
        var serverTotal = 0
        var completed = false
        while (page <= MAX_RECIPE_PAGES) {
            val res = api.getRecipes(
                page = page,
                perPage = RECIPE_PAGE_SIZE,
                orderBy = "updated_at",
                orderDirection = "desc",
            )
            if (res.items.isEmpty()) {
                completed = true
                break
            }
            var reachedOld = false
            val fresh = if (watermark == null) {
                res.items
            } else {
                res.items.filter { dto ->
                    val t = parseInstant(dto.updatedAt)
                    // Unknown timestamps are treated as changed; only a known-older item ends the delta.
                    if (t != null && t.isBefore(watermark)) {
                        reachedOld = true
                        false
                    } else {
                        true
                    }
                }
            }
            for (dto in fresh) {
                val t = parseInstant(dto.updatedAt) ?: continue
                if (newest == null || t.isAfter(newest)) newest = t
            }
            if (fresh.isNotEmpty()) changed += mergeRecipeSummaries(fresh, wttIds)
            seenIds?.addAll(res.items.map { it.id })
            serverTotal = res.total
            if (reachedOld || page >= res.total_pages) {
                completed = true
                break
            }
            page++
        }

        // Only touch the table when the queue actually changed, so an idle sync doesn't re-emit 3k rows.
        if (wttIds != null && wttIds != dao.getWantToTryIds().toSet()) dao.replaceWantToTry(wttIds)

        var removed = 0
        // Prune only after a pass that provably saw every server recipe; a page-boundary shift during
        // pagination must never delete a recipe locally (delta sync would never bring it back).
        if (!incremental && completed && !seenIds.isNullOrEmpty() && serverTotal > 0 && seenIds.size >= serverTotal) {
            val stale = dao.getAllRecipeIds().filterNot { it in seenIds }
            stale.chunked(SQL_CHUNK).forEach { dao.deleteRecipesByIds(it) }
            removed = stale.size
        }

        if (completed) {
            prefs.edit().apply {
                if (newest != null) putString(KEY_LAST_RECIPE_SYNC, newest.toString()) else remove(KEY_LAST_RECIPE_SYNC)
            }.apply()
        }
        return RecipeSyncResult(changed = changed, incremental = incremental, removed = removed)
    }

    /**
     * One batched read + one upsert per page (no per-recipe queries), in a single transaction.
     * Rows identical to what's stored are skipped so a no-op sync doesn't invalidate the recipe Flow.
     * Returns the number of rows actually written.
     */
    private suspend fun mergeRecipeSummaries(items: List<RecipeSummaryDto>, wttIds: Set<String>?): Int =
        db.withTransaction {
            val existingById = HashMap<String, CachedRecipeEntity>(items.size * 2)
            items.map { it.id }.chunked(SQL_CHUNK).forEach { ids ->
                dao.getRecipesByIds(ids).forEach { existingById[it.id] = it }
            }
            val entities = items.map { dto ->
                val existing = existingById[dto.id]
                // Server copy changed since our detail was cached: keep the old detail for offline use but mark it
                // for re-download so ingredients/instructions don't go stale forever.
                val serverChanged = existing != null && existing.updatedAt != null && dto.updatedAt != null &&
                    parseInstant(existing.updatedAt) != parseInstant(dto.updatedAt)
                val categoriesText = dto.recipeCategory.joinToString(", ") { it.name }
                val tagsText = dto.tags.joinToString(", ") { it.name }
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
                    categoriesText = categoriesText,
                    tagsText = tagsText,
                    ingredientsJson = existing?.ingredientsJson,
                    instructionsJson = existing?.instructionsJson,
                    detailSynced = (existing?.detailSynced ?: false) && !serverChanged,
                    wantToTry = wttIds?.contains(dto.id) ?: (existing?.wantToTry ?: false),
                    updatedAt = dto.updatedAt ?: existing?.updatedAt,
                    searchIndex = buildSearchIndex(
                        dto.name,
                        dto.description,
                        categoriesText,
                        tagsText,
                        decodeIngredients(existing?.ingredientsJson),
                    ),
                )
            }
            val changedRows = entities.filter { it != existingById[it.id] }
            if (changedRows.isNotEmpty()) dao.upsertRecipes(changedRows)
            changedRows.size
        }

    /**
     * Replaces the cached list with the server's, except rows with queued edits: the server copy of those is
     * older than the local one, so overwriting them would undo the edit (or resurrect a queued delete).
     */
    private suspend fun syncShopping(api: MealieApiService) = shoppingMutex.withLock {
        // Send anything queued since the last flush first, so the snapshot below already includes it.
        flushPendingShoppingLocked(api)
        val lists = runCatching { api.getShoppingLists().items }.getOrDefault(emptyList())
        val listNames = lists.associate { it.id to (it.name ?: "List") }
        val items = api.getShoppingItems().items
        db.withTransaction {
            val pendingIds = dao.getPendingShoppingIds().toSet()
            if (lists.isNotEmpty()) {
                dao.clearShoppingLists()
                dao.upsertShoppingLists(lists.map { CachedShoppingListEntity(it.id, it.name ?: "List") })
            }
            dao.clearSyncedShoppingItems()
            dao.upsertShoppingItems(
                items.filter { it.id !in pendingIds }.map {
                    CachedShoppingItemEntity(
                        id = it.id,
                        shoppingListId = it.shoppingListId,
                        storeName = listNames[it.shoppingListId] ?: "List",
                        display = it.display ?: it.note ?: "Item",
                        checked = it.checked,
                        pendingSync = false,
                        foodId = it.foodId,
                    )
                },
            )
        }
    }

    /** Shopping-only refresh (used after adding items) so a list edit never re-walks the recipe library. */
    suspend fun refreshShopping(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            syncShopping(createApi())
        }
    }

    /** Meal plan: full current month + full next month, padded by a week so month-grid edge days are populated. */
    private suspend fun syncDefaultMealPlans(api: MealieApiService) {
        val (planStart, planEnd) = defaultMealPlanWindow()
        runCatching { api.getMealPlans(planStart.toString(), planEnd.toString()).items }
            .onSuccess { plans ->
                db.withTransaction {
                    dao.deleteMealPlansBetween(planStart.toString(), planEnd.toString())
                    dao.upsertMealPlans(plans.map { it.toEntity() })
                }
            }
    }

    private suspend fun syncPantry(api: MealieApiService) {
        pantryMutex.withLock {
            runCatching {
                val statuses = api.getPantryStatuses().statuses
                val foods = if (statuses.isEmpty()) emptyMap() else api.getFoods().items.associateBy { it.id }
                val items = statuses.map { (foodId, status) ->
                    val food = foods[foodId] ?: api.getFood(foodId)
                    CachedPantryEntity(foodId = foodId, name = food.name, status = status)
                }
                db.withTransaction {
                    dao.clearPantry()
                    dao.upsertPantry(items)
                }
            }
        }
    }

    /** Applies a full recipe payload onto [base] (or a fresh row), refreshing the search index. */
    private fun detailToEntity(detail: RecipeDetailDto, base: CachedRecipeEntity?): CachedRecipeEntity {
        val categoriesText = detail.recipeCategory.joinToString(", ") { it.name }
        val tagsText = detail.tags.joinToString(", ") { it.name }
        return CachedRecipeEntity(
            id = detail.id,
            slug = detail.slug,
            name = detail.name,
            description = detail.description,
            imageVersion = detail.image ?: base?.imageVersion,
            totalTime = detail.totalTime ?: detail.performTime ?: base?.totalTime,
            recipeYield = detail.recipeYield,
            recipeServings = detail.recipeServings,
            rating = detail.rating ?: base?.rating,
            calories = detail.nutrition?.calories ?: base?.calories,
            protein = detail.nutrition?.proteinContent ?: base?.protein,
            nutritionJson = detail.nutrition?.let { json.encodeToString(it) } ?: base?.nutritionJson,
            categoriesText = categoriesText,
            tagsText = tagsText,
            ingredientsJson = json.encodeToString(detail.recipeIngredient),
            instructionsJson = json.encodeToString(detail.recipeInstructions),
            detailSynced = true,
            wantToTry = base?.wantToTry ?: false,
            updatedAt = detail.updatedAt ?: base?.updatedAt,
            searchIndex = buildSearchIndex(detail.name, detail.description, categoriesText, tagsText, detail.recipeIngredient),
        )
    }

    /**
     * Returns the cached row when its detail is already downloaded, otherwise fetches it. A failed fetch keeps the
     * cached row (possibly summary-only) and reports why in [RecipeDetailLoad.error], so the screen can say so.
     */
    suspend fun loadRecipeDetail(slug: String, forceRefresh: Boolean = false): RecipeDetailLoad =
        withContext(Dispatchers.IO) {
            val cached = dao.getRecipeBySlug(slug)
            if (!forceRefresh && cached != null && cached.detailSynced) {
                return@withContext RecipeDetailLoad(cached, null)
            }
            runCatching {
                val detail = createApi().getRecipeDetail(slug)
                db.withTransaction {
                    // Re-read inside the transaction so a concurrent want-to-try toggle isn't overwritten.
                    val current = dao.getRecipeBySlug(slug) ?: cached
                    detailToEntity(detail, current).also { dao.upsertRecipe(it) }
                }
            }.fold(
                onSuccess = { RecipeDetailLoad(it, null) },
                onFailure = {
                    Log.w(TAG, "Recipe detail download failed for $slug", it)
                    RecipeDetailLoad(cached, describeLoadError(it))
                },
            )
        }

    fun describeLoadError(e: Throwable): String = when (e) {
        is HttpException -> when (e.code()) {
            401, 403 -> "The server rejected the saved login (HTTP ${e.code()}). Sign in again in Settings."
            404 -> "The server has no recipe at this address (HTTP 404). Pull to sync, then reopen it."
            else -> "The server returned HTTP ${e.code()}."
        }
        is SerializationException -> "The app could not read the server's reply: ${e.message}"
        is IOException -> "Could not reach the server: ${e.message ?: e.javaClass.simpleName}"
        else -> e.message ?: e.javaClass.simpleName
    }

    /**
     * Caches full details for recipes that don't have them yet: 4 requests in flight at a time, written back
     * in transactions of 20 (each re-reading the rows first so concurrent syncs/toggles aren't clobbered).
     */
    suspend fun downloadAllDetailsOffline(
        limit: Int = Int.MAX_VALUE,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val unsynced = if (limit == Int.MAX_VALUE) dao.getUnsyncedDetailRecipes() else dao.getUnsyncedDetailRecipes(limit)
            if (unsynced.isEmpty()) return@runCatching "All cached recipes are ready offline"
            val api = createApi()
            val gate = Semaphore(DETAIL_CONCURRENCY)
            val done = AtomicInteger(0)
            var saved = 0
            for (chunk in unsynced.chunked(DETAIL_WRITE_BATCH)) {
                val fetched: List<RecipeDetailDto> = coroutineScope {
                    chunk.map { rec ->
                        async {
                            val detail = gate.withPermit { runCatching { api.getRecipeDetail(rec.slug) }.getOrNull() }
                            onProgress(done.incrementAndGet(), unsynced.size)
                            detail
                        }
                    }.awaitAll().filterNotNull()
                }
                if (fetched.isEmpty()) continue
                db.withTransaction {
                    val current = dao.getRecipesByIds(fetched.map { it.id }).associateBy { it.id }
                    val rows = fetched.mapNotNull { d -> current[d.id]?.let { detailToEntity(d, it) } }
                    dao.upsertRecipes(rows)
                    saved += rows.size
                }
            }
            "Downloaded $saved full recipes for offline use"
        }
    }

    suspend fun fixUnscaledIngredients(recipe: CachedRecipeEntity): Result<CachedRecipeEntity> = ioCatching {
        val api = createApi()
        val orig = decodeIngredients(recipe.ingredientsJson)
        val rawLines = orig.map { (it.originalText ?: it.note ?: it.display ?: "").trim() }
        var parsed: List<RecipeIngredientDto>? = null
        for (parser in listOf("openai", "nlp", "brute")) {
            val attempt = ioCatching {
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
            updatedAt = saved.updatedAt ?: recipe.updatedAt,
            searchIndex = buildSearchIndex(
                recipe.name,
                recipe.description,
                recipe.categoriesText,
                recipe.tagsText,
                saved.recipeIngredient,
            ),
        )
        dao.upsertRecipe(updated)
        updated
    }

    suspend fun importSharedUrl(url: String): Result<String> = ioCatching {
        createApi().importRecipeUrl(ImportUrlRequestDto(url.trim()))
    }

    suspend fun toggleWantToTry(slug: String, currentlyWantToTry: Boolean): Result<Boolean> = ioCatching {
        val next = !currentlyWantToTry
        dao.setWantToTryLocal(slug, next)
        if (next) createApi().addWantToTry(slug) else createApi().removeWantToTry(slug)
        next
    }

    suspend fun addMealPlan(date: String, entryType: String, recipeId: String?, title: String = ""): Result<Unit> = ioCatching {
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
    suspend fun syncMealPlanRange(start: LocalDate, end: LocalDate): Result<Int> = ioCatching {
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
    suspend fun moveMealPlan(entry: CachedMealPlanEntity, newDateIso: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (entry.date == newDateIso) return@withContext Result.success(Unit)
        dao.setMealPlanDateLocal(entry.id, newDateIso)
        runCatching {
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

    suspend fun deleteMealPlan(id: Int): Result<Unit> = ioCatching {
        dao.deleteMealPlanLocal(id)
        createApi().deleteMealPlan(id)
    }

    /** Returns true when a timeline entry was written (the server only logs one for a non-blank note). */
    suspend fun markMealPlanCooked(id: Int, recipeSlug: String?, rating: Int? = null, note: String? = null): Result<Boolean> =
        ioCatching {
            val api = createApi()
            api.markMealPlanCooked(id, MarkCookedDto(cooked = true, note = note?.trim().orEmpty()))
            dao.setMealPlanCookedLocal(id, true)
            // The cooked endpoint ignores ratings, so save the stars as the user's rating of the recipe.
            if (rating != null && rating > 0 && !recipeSlug.isNullOrBlank()) {
                api.setRecipeRating(api.getSelf().id, recipeSlug, UserRatingUpdateDto(rating.toDouble()))
            }
            !note.isNullOrBlank()
        }

    suspend fun smartFillMealPlan(): Result<SmartFillOutDto> = ioCatching {
        createApi().smartFillMealPlan()
    }

    suspend fun addShoppingItem(listId: String, storeName: String, note: String, foodId: String? = null): Result<Unit> = ioCatching {
        // The id is made here and sent with the create, so a retry after a lost response can tell the item
        // already exists instead of adding it twice.
        val id = UUID.randomUUID().toString()
        dao.upsertShoppingItem(
            CachedShoppingItemEntity(
                id = id,
                shoppingListId = listId,
                storeName = storeName,
                display = note.trim(),
                checked = false,
                pendingSync = true,
                pendingCreate = true,
                foodId = foodId,
            ),
        )
        pushShoppingItemNow(id)
        refreshShopping()
        Unit
    }

    suspend fun addRecipeToShoppingList(listId: String, recipeId: String): Result<Unit> = ioCatching {
        createApi().addRecipesToShoppingList(listId, listOf(AddRecipeToListItemDto(recipeId = recipeId)))
        refreshShopping()
        Unit
    }

    /**
     * Changes an item's list and checked state. The server resets every field a PUT leaves out (food, unit,
     * label, quantity, position), so read the full item and send it back with only these two fields changed.
     */
    private suspend fun updateShoppingItemFields(api: MealieApiService, id: String, listId: String, checked: Boolean) {
        val raw = api.getShoppingItemRaw(id)
        val body = JsonObject(raw + mapOf("shoppingListId" to JsonPrimitive(listId), "checked" to JsonPrimitive(checked)))
        api.updateShoppingItemRaw(id, body)
    }

    suspend fun toggleShoppingItemOffline(item: CachedShoppingItemEntity, checked: Boolean) = withContext(Dispatchers.IO) {
        dao.toggleShoppingItemOffline(item.id, checked)
        pushShoppingItemNow(item.id)
    }

    suspend fun moveShoppingItemStore(item: CachedShoppingItemEntity, targetListId: String, targetStoreName: String) = withContext(Dispatchers.IO) {
        dao.moveShoppingItemOffline(item.id, targetListId, targetStoreName)
        pushShoppingItemNow(item.id)
    }

    /** Hides the item now and keeps a tombstone until the server delete succeeds, so a sync can't bring it back. */
    suspend fun deleteShoppingItem(id: String) = withContext(Dispatchers.IO) {
        dao.markShoppingItemDeleted(id)
        pushShoppingItemNow(id)
    }

    suspend fun setPantryStatus(foodId: String, foodName: String, status: String): Result<Unit> = ioCatching {
        pantryMutex.withLock {
            if (status == "out") {
                dao.deletePantryItemLocal(foodId)
            } else {
                dao.upsertPantryItem(CachedPantryEntity(foodId = foodId, name = foodName, status = status))
            }
            createApi().setPantryStatus(foodId, PantryStatusUpdateDto(status))
        }
    }

    suspend fun fetchAllFoods(): Result<List<FoodItemDto>> = ioCatching {
        createApi().getFoods().items
    }

    suspend fun lookupPantryBarcode(barcode: String): Result<PantryProductDto> = ioCatching {
        createApi().lookupPantryBarcode(barcode)
    }

    suspend fun addPantryFood(name: String): Result<FoodItemDto> = ioCatching {
        pantryMutex.withLock {
            val food = createApi().addPantryFood(PantryFoodCreateDto(name))
            dao.upsertPantryItem(CachedPantryEntity(foodId = food.id, name = food.name, status = "in_stock"))
            food
        }
    }

    suspend fun fetchTimelineStats(): Result<TimelineStatsDto> = ioCatching {
        createApi().getTimelineStats()
    }

    suspend fun fetchTimelineEvents(): Result<List<TimelineEventDto>> = ioCatching {
        createApi().getTimelineEvents(page = 1, perPage = 40).items
    }

    suspend fun askKitchenAssistant(prompt: String, view: String, recipeSlug: String?): Result<String> = ioCatching {
        createApi().chatKitchenAssistant(
            AiChatRequestDto(
                message = prompt,
                context = AiChatContextDto(view = view, recipeSlug = recipeSlug),
            ),
        ).reply
    }

    suspend fun resetKitchenAssistant() = withContext(Dispatchers.IO) {
        runCatching { createApi().resetKitchenAssistant() }
    }

    private suspend inline fun <T> ioCatching(crossinline block: suspend () -> T): Result<T> =
        withContext(Dispatchers.IO) { runCatching { block() } }

    companion object {
        private const val TAG = "MiseRepository"
        private const val LONG_READ_TIMEOUT_S = 300
        private val LONG_RUNNING_PATHS = listOf("/api/ai/", "/api/recipes/create/", "/api/parser/")
        private val pantryMutex = Mutex()
        /** Process-wide: the UI and the background sync worker each build their own repository. */
        private val shoppingMutex = Mutex()
        private const val KEY_LAST_RECIPE_SYNC = "last_recipe_sync_iso"
        private const val KEY_LAST_SYNC_MS = "last_sync_completed_ms"
        private const val RECIPE_PAGE_SIZE = 100
        private const val MAX_RECIPE_PAGES = 200 // 20k recipes
        private const val SQL_CHUNK = 900 // < SQLite's 999 bind-variable limit on API 26-30
        private const val DETAIL_CONCURRENCY = 4
        private const val DETAIL_WRITE_BATCH = 20

        private val sharedHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        }

        @Volatile
        private var cachedApi: Pair<String, MealieApiService>? = null
    }
}
