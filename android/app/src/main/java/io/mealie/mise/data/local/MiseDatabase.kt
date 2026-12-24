package io.mealie.mise.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import android.content.Context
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
    val recipeServings: Double? = null,
    val rating: Float?,
    val calories: String? = null,
    val protein: String? = null,
    val nutritionJson: String? = null,
    val categoriesText: String = "",
    val tagsText: String = "",
    val ingredientsJson: String? = null,
    val instructionsJson: String? = null,
    val detailSynced: Boolean = false,
    val wantToTry: Boolean = false,
    /** Server `updatedAt` (ISO-8601) of the version this row was built from. */
    val updatedAt: String? = null,
    /** Compact lowercase haystack (name, description, categories, tags, ingredient text) for instant search. */
    val searchIndex: String = "",
)

@Entity(tableName = "cached_shopping_lists")
data class CachedShoppingListEntity(
    @PrimaryKey val id: String,
    val name: String,
)

@Entity(tableName = "cached_shopping_items")
data class CachedShoppingItemEntity(
    @PrimaryKey val id: String,
    val shoppingListId: String,
    val storeName: String,
    val display: String,
    val checked: Boolean,
    /** Local edits the server has not seen yet (create, check, move or delete). */
    val pendingSync: Boolean = false,
    /** Made on this device and maybe not on the server yet; [id] is the id the server will be asked to use. */
    @ColumnInfo(defaultValue = "0") val pendingCreate: Boolean = false,
    /** Deleted on this device; hidden from the UI and removed once the server delete goes through. */
    @ColumnInfo(defaultValue = "0") val pendingDelete: Boolean = false,
    val foodId: String? = null,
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

    @Query("SELECT * FROM cached_recipes WHERE detailSynced = 0 ORDER BY name ASC LIMIT :limit")
    suspend fun getUnsyncedDetailRecipes(limit: Int): List<CachedRecipeEntity>

    @Query("SELECT id FROM cached_recipes WHERE wantToTry = 1")
    suspend fun getWantToTryIds(): List<String>

    @Query("SELECT COUNT(*) FROM cached_recipes WHERE detailSynced = 0")
    suspend fun countUnsyncedDetailRecipes(): Int

    @Query("SELECT COUNT(*) FROM cached_recipes")
    suspend fun countRecipes(): Int

    /** Callers must chunk [ids] to <= 900 (SQLite bind-variable limit is 999 on older Android). */
    @Query("SELECT * FROM cached_recipes WHERE id IN (:ids)")
    suspend fun getRecipesByIds(ids: List<String>): List<CachedRecipeEntity>

    @Query("SELECT id FROM cached_recipes")
    suspend fun getAllRecipeIds(): List<String>

    /** Callers must chunk [ids] to <= 900. */
    @Query("DELETE FROM cached_recipes WHERE id IN (:ids)")
    suspend fun deleteRecipesByIds(ids: List<String>)

    @Query("UPDATE cached_recipes SET wantToTry = 0 WHERE wantToTry = 1")
    suspend fun clearAllWantToTry()

    /** Callers must chunk [ids] to <= 900. */
    @Query("UPDATE cached_recipes SET wantToTry = 1 WHERE id IN (:ids)")
    suspend fun markWantToTry(ids: List<String>)

    /** Replaces every local want-to-try flag with the server's set in one transaction (one Flow emission). */
    @Transaction
    suspend fun replaceWantToTry(ids: Collection<String>) {
        clearAllWantToTry()
        ids.chunked(900).forEach { markWantToTry(it) }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecipes(recipes: List<CachedRecipeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecipe(recipe: CachedRecipeEntity)

    @Query("UPDATE cached_recipes SET wantToTry = :wantToTry WHERE slug = :slug")
    suspend fun setWantToTryLocal(slug: String, wantToTry: Boolean)

    @Query("SELECT * FROM cached_shopping_lists ORDER BY name ASC")
    fun observeShoppingLists(): Flow<List<CachedShoppingListEntity>>

    @Query("DELETE FROM cached_shopping_lists")
    suspend fun clearShoppingLists()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShoppingLists(lists: List<CachedShoppingListEntity>)

    @Query("SELECT * FROM cached_shopping_items WHERE pendingDelete = 0 ORDER BY checked ASC, storeName ASC, display ASC")
    fun observeShoppingItems(): Flow<List<CachedShoppingItemEntity>>

    @Query("SELECT * FROM cached_shopping_items WHERE pendingSync = 1")
    suspend fun getPendingShoppingItems(): List<CachedShoppingItemEntity>

    @Query("SELECT * FROM cached_shopping_items WHERE id = :id LIMIT 1")
    suspend fun getShoppingItem(id: String): CachedShoppingItemEntity?

    @Query("SELECT id FROM cached_shopping_items WHERE pendingSync = 1")
    suspend fun getPendingShoppingIds(): List<String>

    @Query("DELETE FROM cached_shopping_items WHERE pendingSync = 0")
    suspend fun clearSyncedShoppingItems()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShoppingItems(items: List<CachedShoppingItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShoppingItem(item: CachedShoppingItemEntity)

    @Query("DELETE FROM cached_shopping_items WHERE id = :id")
    suspend fun deleteShoppingItemLocal(id: String)

    @Query("UPDATE cached_shopping_items SET checked = :checked, pendingSync = 1 WHERE id = :id")
    suspend fun toggleShoppingItemOffline(id: String, checked: Boolean)

    @Query("UPDATE cached_shopping_items SET shoppingListId = :listId, storeName = :storeName, pendingSync = 1 WHERE id = :id")
    suspend fun moveShoppingItemOffline(id: String, listId: String, storeName: String)

    @Query("UPDATE cached_shopping_items SET pendingDelete = 1, pendingSync = 1 WHERE id = :id")
    suspend fun markShoppingItemDeleted(id: String)

    /**
     * Clears the pending flag only if the row still holds the state that was sent, so an edit made while the
     * request was in flight stays queued instead of being marked synced unsent.
     */
    @Query(
        "UPDATE cached_shopping_items SET pendingSync = 0, pendingCreate = 0 " +
            "WHERE id = :id AND shoppingListId = :listId AND checked = :checked AND pendingDelete = 0",
    )
    suspend fun markShoppingItemSynced(id: String, listId: String, checked: Boolean)

    @Query("SELECT * FROM cached_meal_plans ORDER BY date ASC, id ASC")
    fun observeMealPlans(): Flow<List<CachedMealPlanEntity>>

    @Query("DELETE FROM cached_meal_plans")
    suspend fun clearMealPlans()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMealPlans(plans: List<CachedMealPlanEntity>)

    @Query("DELETE FROM cached_meal_plans WHERE id = :id")
    suspend fun deleteMealPlanLocal(id: Int)

    @Query("UPDATE cached_meal_plans SET cooked = :cooked WHERE id = :id")
    suspend fun setMealPlanCookedLocal(id: Int, cooked: Boolean)

    @Query("UPDATE cached_meal_plans SET date = :date WHERE id = :id")
    suspend fun setMealPlanDateLocal(id: Int, date: String)

    @Query("DELETE FROM cached_meal_plans WHERE date >= :startIso AND date <= :endIso")
    suspend fun deleteMealPlansBetween(startIso: String, endIso: String)

    @Query("SELECT * FROM cached_pantry ORDER BY status DESC, name ASC")
    fun observePantry(): Flow<List<CachedPantryEntity>>

    @Query("DELETE FROM cached_pantry")
    suspend fun clearPantry()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPantry(items: List<CachedPantryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPantryItem(item: CachedPantryEntity)

    @Query("DELETE FROM cached_pantry WHERE foodId = :foodId")
    suspend fun deletePantryItemLocal(foodId: String)
}

@Database(
    entities = [
        CachedRecipeEntity::class,
        CachedShoppingListEntity::class,
        CachedShoppingItemEntity::class,
        CachedMealPlanEntity::class,
        CachedPantryEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class MiseDatabase : RoomDatabase() {
    abstract fun miseDao(): MiseDao

    companion object {
        @Volatile
        private var instance: MiseDatabase? = null

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cached_shopping_items ADD COLUMN pendingCreate INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE cached_shopping_items ADD COLUMN pendingDelete INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE cached_shopping_items ADD COLUMN foodId TEXT")
            }
        }

        /**
         * Process-wide singleton so the UI, WorkManager sync and widgets share one connection pool and one
         * invalidation tracker (writes from the background worker re-emit the UI's Flows).
         * v4 adds updatedAt/searchIndex; older caches are dropped and rebuilt by a full sync.
         * v5 adds the shopping offline-queue columns with a real migration so queued edits survive the upgrade.
         */
        fun get(context: Context): MiseDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MiseDatabase::class.java,
                    "mise_mealie.db",
                ).addMigrations(MIGRATION_4_5).fallbackToDestructiveMigration().build().also { instance = it }
            }
    }
}
