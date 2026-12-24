package io.mealie.mise.data.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class NutritionDto(
    val calories: String? = null,
    val proteinContent: String? = null,
    val carbohydrateContent: String? = null,
    val fatContent: String? = null,
    val fiberContent: String? = null,
    val sodiumContent: String? = null,
    val sugarContent: String? = null,
    val saturatedFatContent: String? = null,
    val cholesterolContent: String? = null,
)

@Serializable
data class TagOrCatDto(
    val id: String? = null,
    val name: String = "",
    val slug: String? = null,
)

@Serializable
data class RecipeSummaryDto(
    val id: String,
    val slug: String,
    val name: String,
    val description: String? = null,
    val image: String? = null,
    val totalTime: String? = null,
    val prepTime: String? = null,
    val performTime: String? = null,
    val rating: Float? = null,
    val nutrition: NutritionDto? = null,
    val recipeCategory: List<TagOrCatDto> = emptyList(),
    val tags: List<TagOrCatDto> = emptyList(),
    val updatedAt: String? = null,
)

@Serializable
data class IngredientFoodDto(val id: String? = null, val name: String? = null)

@Serializable
data class IngredientUnitDto(val id: String? = null, val name: String? = null)

@Serializable
data class RecipeIngredientDto(
    val quantity: Double? = null,
    val unit: IngredientUnitDto? = null,
    val food: IngredientFoodDto? = null,
    val note: String? = null,
    val display: String? = null,
    val originalText: String? = null,
    val title: String? = null,
    val disableAmount: Boolean? = null,
    val referenceId: String? = null,
)

@Serializable
data class RecipeInstructionDto(
    val id: String? = null,
    val title: String? = null,
    val text: String = "",
)

@Serializable
data class RecipeDetailDto(
    val id: String,
    val slug: String,
    val name: String,
    val description: String? = null,
    val image: String? = null,
    val totalTime: String? = null,
    val prepTime: String? = null,
    val performTime: String? = null,
    val recipeYield: String? = null,
    val recipeServings: Double? = null,
    val rating: Float? = null,
    val nutrition: NutritionDto? = null,
    val recipeCategory: List<TagOrCatDto> = emptyList(),
    val tags: List<TagOrCatDto> = emptyList(),
    val recipeIngredient: List<RecipeIngredientDto> = emptyList(),
    val recipeInstructions: List<RecipeInstructionDto> = emptyList(),
    val updatedAt: String? = null,
)

@Serializable
data class RecipePageDto(
    val items: List<RecipeSummaryDto> = emptyList(),
    val total: Int = 0,
    val total_pages: Int = 1,
)

@Serializable
data class ShoppingListDto(
    val id: String,
    val name: String? = null,
)

@Serializable
data class ShoppingListPageDto(
    val items: List<ShoppingListDto> = emptyList(),
)

@Serializable
data class ShoppingItemDto(
    val id: String,
    val shoppingListId: String,
    val checked: Boolean = false,
    val display: String? = null,
    val note: String? = null,
    val quantity: Double? = 1.0,
    val foodId: String? = null,
)

@Serializable
data class ShoppingItemPageDto(
    val items: List<ShoppingItemDto> = emptyList(),
)

@Serializable
data class ShoppingItemCreateDto(
    /** Client-chosen id (the server accepts one), so a retried create can be detected instead of duplicated. */
    val id: String? = null,
    val shoppingListId: String,
    val note: String,
    val foodId: String? = null,
    val quantity: Double = 1.0,
    val checked: Boolean = false,
)

@Serializable
data class AddRecipeToListItemDto(
    val recipeId: String,
    val recipeIncrementQuantity: Double = 1.0,
)

@Serializable
data class MealPlanEntryDto(
    val id: Int,
    val date: String,
    val entryType: String = "dinner",
    val title: String? = null,
    val recipeId: String? = null,
    val cooked: Boolean = false,
    val recipe: RecipeSummaryDto? = null,
)

@Serializable
data class MealPlanPageDto(
    val items: List<MealPlanEntryDto> = emptyList(),
)

@Serializable
data class MealPlanCreateDto(
    val date: String,
    val entryType: String = "dinner",
    val title: String = "",
    val text: String = "",
    val recipeId: String? = null,
)

@Serializable
data class WantToTryItemDto(
    val recipeId: String,
    val slug: String? = null,
    val name: String? = null,
    val wantToTryAt: String? = null,
)

@Serializable
data class FoodItemDto(
    val id: String,
    val name: String,
    val householdsWithIngredientFood: List<String> = emptyList(),
)

@Serializable
data class FoodPageDto(
    val items: List<FoodItemDto> = emptyList(),
)

@Serializable
data class PantryStatusUpdateDto(val status: String)

@Serializable
data class PantryStatusesDto(val statuses: Map<String, String> = emptyMap())

@Serializable
data class PantryProductDto(
    val barcode: String,
    val name: String,
    val brands: String? = null,
    val quantity: String? = null,
)

@Serializable
data class PantryFoodCreateDto(val name: String)

/** The server logs a timeline event only when [note] is non-blank; it takes no rating (see [UserRatingUpdateDto]). */
@Serializable
data class MarkCookedDto(
    val cooked: Boolean = true,
    val note: String = "",
)

@Serializable
data class SelfUserDto(val id: String)

@Serializable
data class UserRatingUpdateDto(val rating: Double)

@Serializable
data class TimelineEventDto(
    val id: String,
    val recipeId: String,
    val subject: String = "",
    val message: String? = null,
    val eventType: String = "info",
    val timestamp: String = "",
)

@Serializable
data class TimelineEventPageDto(
    val items: List<TimelineEventDto> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class TimelineHallOfFameDto(
    val recipeId: String = "",
    val slug: String = "",
    val name: String = "",
    val cookCount: Int = 0,
)

@Serializable
data class TimelineOverdueDto(
    val recipeId: String = "",
    val slug: String = "",
    val name: String = "",
    val daysSinceMade: Int? = null,
)

@Serializable
data class TimelineStatsDto(
    val mealsCookedYtd: Int = 0,
    @SerialName("totalLibraryRecipes") val totalRecipes: Int = 0,
    @SerialName("uniqueRecipesCooked") val distinctRecipesCooked: Int = 0,
    val libraryCoveragePct: Double = 0.0,
    val varietyScorePct: Double = 0.0,
    val avgCostPerServingUsd: Double = 0.0,
    @SerialName("avgCaloriesPerServing") val avgCalories: Double = 0.0,
    val avgProteinG: Double = 0.0,
    @SerialName("topRecipes") val hallOfFame: List<TimelineHallOfFameDto> = emptyList(),
    @SerialName("overdueRecipes") val overdueFavorites: List<TimelineOverdueDto> = emptyList(),
)

@Serializable
data class SmartFillSuggestionDto(
    @SerialName("targetDate") val date: String,
    val recipeId: String,
    val recipeSlug: String,
    val recipeName: String,
    @SerialName("reusedIngredients") val sharedIngredients: List<String> = emptyList(),
    val estimatedSavingsUsd: Double = 0.0,
) {
    /** One-line "why", built from what the server sends (it has no free-text reason). */
    val reason: String
        get() = listOfNotNull(
            sharedIngredients.takeIf { it.isNotEmpty() }?.let { "Uses up ${it.joinToString(", ")}" },
            estimatedSavingsUsd.takeIf { it >= 0.01 }?.let { "saves ~$" + String.format("%.2f", it) },
        ).joinToString(" · ")
}

@Serializable
data class SmartFillOutDto(
    val detectedLeftovers: List<String> = emptyList(),
    val suggestions: List<SmartFillSuggestionDto> = emptyList(),
)

@Serializable
data class ParseIngredientsRequestDto(
    val parser: String = "nlp",
    val ingredients: List<String>,
)

@Serializable
data class ParsedIngredientOutDto(
    val ingredient: RecipeIngredientDto = RecipeIngredientDto(),
)

@Serializable
data class PatchIngredientsDto(
    val recipeIngredient: List<RecipeIngredientDto>,
)

@Serializable
data class TokenResponseDto(val access_token: String)

@Serializable
data class ApiTokenCreateDto(val name: String)

@Serializable
data class ApiTokenCreatedDto(val token: String)

@Serializable
data class AiChatContextDto(
    val view: String = "home",
    val recipeSlug: String? = null,
)

@Serializable
data class AiChatRequestDto(
    val message: String,
    val context: AiChatContextDto = AiChatContextDto(),
)

@Serializable
data class AiChatResponseDto(val reply: String)

@Serializable
data class ImportUrlRequestDto(val url: String)

interface MealieApiService {
    @FormUrlEncoded
    @POST("/api/auth/token")
    suspend fun login(
        @Field("username") username: String,
        @Field("password") password: String,
    ): TokenResponseDto

    /** Mints a long-lived API token for the signed-in user; the login token above expires after TOKEN_TIME. */
    @POST("/api/users/api-tokens")
    suspend fun createApiToken(@Body body: ApiTokenCreateDto): ApiTokenCreatedDto

    @GET("/api/recipes")
    suspend fun getRecipes(
        @Query("page") page: Int = 1,
        @Query("perPage") perPage: Int = 100,
        @Query("search") search: String? = null,
        @Query("orderBy") orderBy: String? = null,
        @Query("orderDirection") orderDirection: String? = null,
    ): RecipePageDto

    @GET("/api/recipes/{slug}")
    suspend fun getRecipeDetail(@Path("slug") slug: String): RecipeDetailDto

    @PATCH("/api/recipes/{slug}")
    suspend fun patchRecipeIngredients(
        @Path("slug") slug: String,
        @Body body: PatchIngredientsDto,
    ): RecipeDetailDto

    @POST("/api/parser/ingredients")
    suspend fun parseIngredients(@Body body: ParseIngredientsRequestDto): List<ParsedIngredientOutDto>

    @POST("/api/recipes/create/url")
    suspend fun importRecipeUrl(@Body body: ImportUrlRequestDto): String

    @GET("/api/households/self/want-to-try")
    suspend fun getWantToTry(): List<WantToTryItemDto>

    @PUT("/api/households/self/recipes/{slug}/want-to-try")
    suspend fun addWantToTry(@Path("slug") slug: String)

    @DELETE("/api/households/self/recipes/{slug}/want-to-try")
    suspend fun removeWantToTry(@Path("slug") slug: String)

    @GET("/api/households/pantry/statuses")
    suspend fun getPantryStatuses(): PantryStatusesDto

    @GET("/api/households/pantry/barcodes/{barcode}")
    suspend fun lookupPantryBarcode(@Path("barcode") barcode: String): PantryProductDto

    @POST("/api/households/pantry/foods")
    suspend fun addPantryFood(@Body food: PantryFoodCreateDto): FoodItemDto

    @PUT("/api/households/pantry/{foodId}/status")
    suspend fun setPantryStatus(
        @Path("foodId") foodId: String,
        @Body body: PantryStatusUpdateDto,
    )

    @GET("/api/foods")
    suspend fun getFoods(@Query("perPage") perPage: Int = -1): FoodPageDto

    @GET("/api/foods/{id}")
    suspend fun getFood(@Path("id") id: String): FoodItemDto

    @GET("/api/households/shopping/lists")
    suspend fun getShoppingLists(@Query("perPage") perPage: Int = 50): ShoppingListPageDto

    @GET("/api/households/shopping/items")
    suspend fun getShoppingItems(@Query("perPage") perPage: Int = -1): ShoppingItemPageDto

    @POST("/api/households/shopping/items")
    suspend fun createShoppingItem(@Body body: ShoppingItemCreateDto)

    /** Raw item (food, unit, label, position, recipe references...) so a PUT can round-trip it unchanged. */
    @GET("/api/households/shopping/items/{itemId}")
    suspend fun getShoppingItemRaw(@Path("itemId") itemId: String): JsonObject

    /** The server resets any field a PUT leaves out, so send the full round-tripped item. */
    @PUT("/api/households/shopping/items/{itemId}")
    suspend fun updateShoppingItemRaw(
        @Path("itemId") itemId: String,
        @Body body: JsonObject,
    )

    @DELETE("/api/households/shopping/items/{itemId}")
    suspend fun deleteShoppingItem(@Path("itemId") itemId: String)

    @POST("/api/households/shopping/lists/{listId}/recipe")
    suspend fun addRecipesToShoppingList(
        @Path("listId") listId: String,
        @Body body: List<AddRecipeToListItemDto>,
    )

    @GET("/api/households/mealplans")
    suspend fun getMealPlans(
        @Query("start_date") startDate: String,
        @Query("end_date") endDate: String,
        @Query("perPage") perPage: Int = 500,
    ): MealPlanPageDto

    @POST("/api/households/mealplans")
    suspend fun createMealPlan(@Body body: MealPlanCreateDto): MealPlanEntryDto

    @DELETE("/api/households/mealplans/{itemId}")
    suspend fun deleteMealPlan(@Path("itemId") itemId: Int)

    /** Raw entry (incl. groupId/userId/recipeScale/timelineEventId) so a PUT can round-trip it unchanged. */
    @GET("/api/households/mealplans/{itemId}")
    suspend fun getMealPlanRaw(@Path("itemId") itemId: Int): JsonObject

    /** Full-replace update (PlanEntryUpdate): send the round-tripped entry with only the date changed. */
    @PUT("/api/households/mealplans/{itemId}")
    suspend fun updateMealPlanRaw(
        @Path("itemId") itemId: Int,
        @Body body: JsonObject,
    ): MealPlanEntryDto

    @GET("/api/users/self")
    suspend fun getSelf(): SelfUserDto

    @POST("/api/users/{userId}/ratings/{slug}")
    suspend fun setRecipeRating(
        @Path("userId") userId: String,
        @Path("slug") slug: String,
        @Body body: UserRatingUpdateDto,
    )

    @POST("/api/households/mealplans/{itemId}/cooked")
    suspend fun markMealPlanCooked(
        @Path("itemId") itemId: Int,
        @Body body: MarkCookedDto,
    )

    @GET("/api/recipes/timeline/events/stats")
    suspend fun getTimelineStats(): TimelineStatsDto

    @GET("/api/recipes/timeline/events")
    suspend fun getTimelineEvents(
        @Query("page") page: Int = 1,
        @Query("perPage") perPage: Int = 40,
        @Query("orderBy") orderBy: String = "timestamp",
        @Query("orderDirection") orderDirection: String = "desc",
    ): TimelineEventPageDto

    @POST("/api/ai/mealplan/smart-fill")
    suspend fun smartFillMealPlan(): SmartFillOutDto

    @POST("/api/ai/chat")
    suspend fun chatKitchenAssistant(@Body body: AiChatRequestDto): AiChatResponseDto

    @DELETE("/api/ai/chat")
    suspend fun resetKitchenAssistant()
}
