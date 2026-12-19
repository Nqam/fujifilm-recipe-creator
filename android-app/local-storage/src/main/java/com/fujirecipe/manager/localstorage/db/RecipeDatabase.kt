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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

@Entity(tableName = "deleted_recipes")
data class DeletedRecipeEntity(
    @PrimaryKey val id: String,
    val recipeJson: String,
    val deletedAtTimestamp: Long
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

    @Query("DELETE FROM recipes WHERE isUserCreated = 0 AND id NOT IN (:validIds)")
    suspend fun deleteObsoleteBuiltInRecipes(validIds: List<String>)

    // Version history
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVersionSnapshot(version: RecipeVersionEntity)

    @Query("SELECT * FROM recipe_versions WHERE recipeId = :recipeId ORDER BY savedAtTimestamp DESC")
    suspend fun getVersionHistory(recipeId: String): List<RecipeVersionEntity>

    @Query("DELETE FROM recipe_versions WHERE recipeId = :recipeId")
    suspend fun deleteVersionsForRecipe(recipeId: String)

    // Slot Backups (1 per slot C1..C4)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSlotBackup(backup: SlotBackupEntity): Long

    @Query("DELETE FROM slot_backups WHERE slotNumber = :slot")
    suspend fun deleteSlotBackupsForSlot(slot: Int)

    @Query("SELECT * FROM slot_backups ORDER BY slotNumber ASC, createdAtTimestamp DESC LIMIT 4")
    fun observeSlotBackups(): Flow<List<SlotBackupEntity>>

    @Query("SELECT * FROM slot_backups WHERE slotNumber = :slot ORDER BY createdAtTimestamp DESC LIMIT 1")
    suspend fun getLatestSlotBackup(slot: Int): SlotBackupEntity?

    // Transfer History (last 10)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransferHistory(entry: TransferHistoryEntity)

    @Query("DELETE FROM transfer_history WHERE transferId NOT IN (SELECT transferId FROM transfer_history ORDER BY timestamp DESC LIMIT 10)")
    suspend fun trimTransferHistoryTo10()

    @Query("SELECT * FROM transfer_history ORDER BY timestamp DESC LIMIT 10")
    fun observeTransferHistory(): Flow<List<TransferHistoryEntity>>

    @Query("DELETE FROM slot_backups")
    suspend fun clearAllSlotBackups()

    @Query("DELETE FROM transfer_history")
    suspend fun clearAllTransferHistory()

    // Deleted Recipes Trash (last 10)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDeletedRecipe(entry: DeletedRecipeEntity)

    @Query("SELECT * FROM deleted_recipes ORDER BY deletedAtTimestamp DESC LIMIT 10")
    fun observeDeletedRecipes(): Flow<List<DeletedRecipeEntity>>

    @Query("SELECT * FROM deleted_recipes WHERE id = :id LIMIT 1")
    suspend fun getDeletedRecipeById(id: String): DeletedRecipeEntity?

    @Query("DELETE FROM deleted_recipes WHERE id = :id")
    suspend fun removeDeletedRecipe(id: String)

    @Query("DELETE FROM deleted_recipes WHERE id NOT IN (SELECT id FROM deleted_recipes ORDER BY deletedAtTimestamp DESC LIMIT 10)")
    suspend fun trimDeletedRecipesTo10()
}

@Database(
    entities = [
        RecipeEntity::class,
        RecipeVersionEntity::class,
        SlotBackupEntity::class,
        TransferHistoryEntity::class,
        DeletedRecipeEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class RecipeDatabase : RoomDatabase() {
    abstract fun recipeDao(): RecipeDao

    companion object {
        @Volatile
        private var INSTANCE: RecipeDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `deleted_recipes` (`id` TEXT NOT NULL, `recipeJson` TEXT NOT NULL, `deletedAtTimestamp` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
            }
        }

        fun getInstance(context: Context): RecipeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RecipeDatabase::class.java,
                    "fuji_recipe_manager.db"
                ).addMigrations(MIGRATION_1_2).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
