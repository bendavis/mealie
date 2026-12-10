package io.mealie.mise.data.api

import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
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
)

@Serializable
data class RecipeSummaryDto(
    val id: String,
    val slug: String,
    val name: String,
    val description: String? = null,
    val image: String? = null,
    val totalTime: String? = null,
    val rating: Float? = null,
    val nutrition: NutritionDto? = null,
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
    val recipeYield: String? = null,
    val recipeServings: Double? = null,
    val rating: Float? = null,
    val nutrition: NutritionDto? = null,
    val recipeIngredient: List<RecipeIngredientDto> = emptyList(),
    val recipeInstructions: List<RecipeInstructionDto> = emptyList(),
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
)

@Serializable
data class ShoppingItemPageDto(
    val items: List<ShoppingItemDto> = emptyList(),
)

@Serializable
data class ShoppingItemUpdateDto(
    val id: String,
    val shoppingListId: String,
    val checked: Boolean,
    val note: String? = null,
    val quantity: Double? = 1.0,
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
data class MarkCookedDto(
    val cooked: Boolean = true,
    val createTimelineEvent: Boolean = true,
    val note: String? = null,
    val rating: Int? = null,
)

@Serializable
data class TokenResponseDto(val access_token: String)

@Serializable
data class AiChatRequestDto(val message: String)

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

    @GET("/api/recipes")
    suspend fun getRecipes(
        @Query("page") page: Int = 1,
        @Query("perPage") perPage: Int = 100,
        @Query("search") search: String? = null,
    ): RecipePageDto

    @GET("/api/recipes/{slug}")
    suspend fun getRecipeDetail(@Path("slug") slug: String): RecipeDetailDto

    @POST("/api/recipes/create/url")
    suspend fun importRecipeUrl(@Body body: ImportUrlRequestDto): String

    @PUT("/api/households/self/recipes/{slug}/want-to-try")
    suspend fun addWantToTry(@Path("slug") slug: String)

    @DELETE("/api/households/self/recipes/{slug}/want-to-try")
    suspend fun removeWantToTry(@Path("slug") slug: String)

    @GET("/api/households/pantry/statuses")
    suspend fun getPantryStatuses(): PantryStatusesDto

    @PUT("/api/households/pantry/{foodId}/status")
    suspend fun setPantryStatus(
        @Path("foodId") foodId: String,
        @Body body: PantryStatusUpdateDto,
    )

    @GET("/api/foods")
    suspend fun getFoods(@Query("perPage") perPage: Int = 300): FoodPageDto

    @GET("/api/households/shopping/lists")
    suspend fun getShoppingLists(@Query("perPage") perPage: Int = 50): ShoppingListPageDto

    @GET("/api/households/shopping/items")
    suspend fun getShoppingItems(@Query("perPage") perPage: Int = 500): ShoppingItemPageDto

    @PUT("/api/households/shopping/items/{itemId}")
    suspend fun updateShoppingItem(
        @Path("itemId") itemId: String,
        @Body body: ShoppingItemUpdateDto,
    )

    @GET("/api/households/mealplans")
    suspend fun getMealPlans(
        @Query("start_date") startDate: String,
        @Query("end_date") endDate: String,
        @Query("perPage") perPage: Int = 100,
    ): MealPlanPageDto

    @POST("/api/households/mealplans/{itemId}/cooked")
    suspend fun markMealPlanCooked(
        @Path("itemId") itemId: Int,
        @Body body: MarkCookedDto,
    )

    @POST("/api/ai/chat")
    suspend fun chatKitchenAssistant(@Body body: AiChatRequestDto): AiChatResponseDto
}
