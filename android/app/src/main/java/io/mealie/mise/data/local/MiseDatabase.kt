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
    val totalTime: String?,
    val rating: Float?,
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

@Dao
interface MiseDao {
    @Query("SELECT * FROM cached_recipes ORDER BY name ASC")
    fun observeRecipes(): Flow<List<CachedRecipeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecipes(recipes: List<CachedRecipeEntity>)

    @Query("SELECT * FROM cached_shopping_items ORDER BY checked ASC, display ASC")
    fun observeShoppingItems(): Flow<List<CachedShoppingItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShoppingItems(items: List<CachedShoppingItemEntity>)

    @Query("UPDATE cached_shopping_items SET checked = :checked, pendingSync = 1 WHERE id = :id")
    suspend fun toggleShoppingItemOffline(id: String, checked: Boolean)
}

@Database(
    entities = [CachedRecipeEntity::class, CachedShoppingItemEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class MiseDatabase : RoomDatabase() {
    abstract fun miseDao(): MiseDao
}
