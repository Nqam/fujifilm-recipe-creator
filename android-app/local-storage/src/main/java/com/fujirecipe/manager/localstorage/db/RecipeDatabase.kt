package com.fujirecipe.manager.localstorage.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "recipes")
data class RecipeEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val cameraModelsCsv: String,
    val category: String,
    val tagsCsv: String,
    val author: String,
    val version: Int,
    val simulation: String,
    val settingsJson: String,
    val previewPath: String,
    val createdAt: String,
    val updatedAt: String,
    val checksum: String,
    val popularity: Int,
    val isFavorite: Boolean,
    val isUserCreated: Boolean
)

@Entity(tableName = "recipe_versions")
data class RecipeVersionEntity(
    @PrimaryKey(autoGenerate = true) val versionRowId: Long = 0,
    val recipeId: String,
    val versionNumber: Int,
    val snapshotJson: String,
    val savedAtTimestamp: Long,
    val note: String
)

@Entity(tableName = "slot_backups")
data class SlotBackupEntity(
    @PrimaryKey(autoGenerate = true) val backupId: Long = 0,
    val slotNumber: Int, // 1..4 (C1..C4)
    val cameraModel: String,
    val cameraSerial: String,
    val slotName: String,
    val rawPropertiesJson: String,
    val decodedSettingsJson: String,
    val createdAtTimestamp: Long
)

@Entity(tableName = "transfer_history")
data class TransferHistoryEntity(
    @PrimaryKey(autoGenerate = true) val transferId: Long = 0,
    val slotNumber: Int,
    val recipeId: String,
    val recipeName: String,
    val cameraModel: String,
    val success: Boolean,
    val verifiedReadBack: Boolean,
    val detailsReport: String,
    val timestamp: Long
)

@Dao
interface RecipeDao {
    @Query("SELECT * FROM recipes ORDER BY isFavorite DESC, popularity DESC, name ASC")
    fun observeAllRecipes(): Flow<List<RecipeEntity>>

    @Query("SELECT * FROM recipes WHERE isUserCreated = 1 ORDER BY updatedAt DESC, name ASC")
    fun observeUserRecipes(): Flow<List<RecipeEntity>>

    @Query("SELECT * FROM recipes")
    suspend fun getAllRecipesOnce(): List<RecipeEntity>

    @Query("SELECT * FROM recipes WHERE id = :id LIMIT 1")
    suspend fun getRecipeById(id: String): RecipeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecipe(entity: RecipeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecipes(entities: List<RecipeEntity>)

    @Query("UPDATE recipes SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("DELETE FROM recipes WHERE id = :id AND isUserCreated = 1")
    suspend fun deleteUserRecipe(id: String)

    // Version history
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVersionSnapshot(version: RecipeVersionEntity)

    @Query("SELECT * FROM recipe_versions WHERE recipeId = :recipeId ORDER BY savedAtTimestamp DESC")
    suspend fun getVersionHistory(recipeId: String): List<RecipeVersionEntity>

    // Slot Backups
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSlotBackup(backup: SlotBackupEntity): Long

    @Query("SELECT * FROM slot_backups ORDER BY createdAtTimestamp DESC LIMIT 20")
    fun observeSlotBackups(): Flow<List<SlotBackupEntity>>

    @Query("SELECT * FROM slot_backups WHERE slotNumber = :slot ORDER BY createdAtTimestamp DESC LIMIT 1")
    suspend fun getLatestSlotBackup(slot: Int): SlotBackupEntity?

    // Transfer History
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransferHistory(entry: TransferHistoryEntity)

    @Query("SELECT * FROM transfer_history ORDER BY timestamp DESC LIMIT 50")
    fun observeTransferHistory(): Flow<List<TransferHistoryEntity>>
}

@Database(
    entities = [
        RecipeEntity::class,
        RecipeVersionEntity::class,
        SlotBackupEntity::class,
        TransferHistoryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class RecipeDatabase : RoomDatabase() {
    abstract fun recipeDao(): RecipeDao

    companion object {
        @Volatile
        private var INSTANCE: RecipeDatabase? = null

        fun getInstance(context: Context): RecipeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RecipeDatabase::class.java,
                    "fuji_recipe_manager.db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
