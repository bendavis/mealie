package io.mealie.mise.data.api

import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class RecipeSummaryDto(
    val id: String,
    val slug: String,
    val name: String,
    val description: String? = null,
    val totalTime: String? = null,
    val rating: Float? = null,
)

@Serializable
data class RecipePageDto(
    val items: List<RecipeSummaryDto> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class ShoppingItemDto(
    val id: String,
    val shoppingListId: String,
    val checked: Boolean = false,
    val display: String? = null,
    val note: String? = null,
)

@Serializable
data class ShoppingItemPageDto(
    val items: List<ShoppingItemDto> = emptyList(),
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
data class AiChatRequestDto(val message: String)

@Serializable
data class AiChatResponseDto(val reply: String)

@Serializable
data class ImportUrlRequestDto(val url: String)

interface MealieApiService {
    @GET("/api/recipes")
    suspend fun getRecipes(
        @Query("page") page: Int = 1,
        @Query("perPage") perPage: Int = 50,
        @Query("search") search: String? = null,
    ): RecipePageDto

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

    @GET("/api/households/shopping/items")
    suspend fun getShoppingItems(@Query("perPage") perPage: Int = 250): ShoppingItemPageDto

    @POST("/api/households/mealplans/{itemId}/cooked")
    suspend fun markMealPlanCooked(
        @Path("itemId") itemId: Int,
        @Body body: MarkCookedDto,
    )

    @POST("/api/ai/chat")
    suspend fun chatKitchenAssistant(@Body body: AiChatRequestDto): AiChatResponseDto
}
