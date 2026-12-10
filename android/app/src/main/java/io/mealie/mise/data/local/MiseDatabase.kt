package io.mealie.mise.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_recipes")
data class CachedRecipeEntity(
    @PrimaryKey val id: String,
    val slug: String,
    val name: String,
    val description: String?,
    val imageVersion: String? = null,
    val totalTime: String?,
    val recipeYield: String? = null,
    val rating: Float?,
    val calories: String? = null,
    val protein: String? = null,
    val ingredientsJson: String? = null,
    val instructionsJson: String? = null,
    val detailSynced: Boolean = false,
    val wantToTry: Boolean = false,
)

@Entity(tableName = "cached_shopping_items")
data class CachedShoppingItemEntity(
    @PrimaryKey val id: String,
    val shoppingListId: String,
    val storeName: String,
    val display: String,
    val checked: Boolean,
    val pendingSync: Boolean = false,
)

@Entity(tableName = "cached_meal_plans")
data class CachedMealPlanEntity(
    @PrimaryKey val id: Int,
    val date: String,
    val entryType: String,
    val title: String,
    val recipeId: String?,
    val recipeSlug: String?,
    val recipeImage: String?,
    val cooked: Boolean = false,
)

@Entity(tableName = "cached_pantry")
data class CachedPantryEntity(
    @PrimaryKey val foodId: String,
    val name: String,
    val status: String,
)

@Dao
interface MiseDao {
    @Query("SELECT * FROM cached_recipes ORDER BY name ASC")
    fun observeRecipes(): Flow<List<CachedRecipeEntity>>

    @Query("SELECT * FROM cached_recipes WHERE slug = :slug LIMIT 1")
    suspend fun getRecipeBySlug(slug: String): CachedRecipeEntity?

    @Query("SELECT * FROM cached_recipes WHERE detailSynced = 0 ORDER BY name ASC")
    suspend fun getUnsyncedDetailRecipes(): List<CachedRecipeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecipes(recipes: List<CachedRecipeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecipe(recipe: CachedRecipeEntity)

    @Query("SELECT * FROM cached_shopping_items ORDER BY checked ASC, storeName ASC, display ASC")
    fun observeShoppingItems(): Flow<List<CachedShoppingItemEntity>>

    @Query("SELECT * FROM cached_shopping_items WHERE pendingSync = 1")
    suspend fun getPendingShoppingItems(): List<CachedShoppingItemEntity>

    @Query("DELETE FROM cached_shopping_items WHERE pendingSync = 0")
    suspend fun clearSyncedShoppingItems()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShoppingItems(items: List<CachedShoppingItemEntity>)

    @Query("UPDATE cached_shopping_items SET checked = :checked, pendingSync = 1 WHERE id = :id")
    suspend fun toggleShoppingItemOffline(id: String, checked: Boolean)

    @Query("UPDATE cached_shopping_items SET pendingSync = 0 WHERE id = :id")
    suspend fun markShoppingItemSynced(id: String)

    @Query("SELECT * FROM cached_meal_plans ORDER BY date ASC, id ASC")
    fun observeMealPlans(): Flow<List<CachedMealPlanEntity>>

    @Query("DELETE FROM cached_meal_plans")
    suspend fun clearMealPlans()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMealPlans(plans: List<CachedMealPlanEntity>)

    @Query("SELECT * FROM cached_pantry ORDER BY status DESC, name ASC")
    fun observePantry(): Flow<List<CachedPantryEntity>>

    @Query("DELETE FROM cached_pantry")
    suspend fun clearPantry()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPantry(items: List<CachedPantryEntity>)
}

@Database(
    entities = [
        CachedRecipeEntity::class,
        CachedShoppingItemEntity::class,
        CachedMealPlanEntity::class,
        CachedPantryEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class MiseDatabase : RoomDatabase() {
    abstract fun miseDao(): MiseDao
}
