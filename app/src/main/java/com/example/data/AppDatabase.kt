package com.example.data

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

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val clientName: String,
    val fiverrOrderNo: String,
    val amountUsd: Double,
    val status: String,
    val isArchived: Boolean,
    val originalFileName: String,
    val originalFilePath: String,
    val isDocxTextOnly: Boolean,
    val docxExtractedText: String,
    val selectedSheet: String,
    val instructions: String,
    val workMode: String,
    val selectedWorkersCsv: String,
    val aiProviderMode: String,
    val reportLanguage: String,
    val includeMyName: Boolean,
    val includeMyLogo: Boolean,
    val includeMyPicture: Boolean,
    val useClientCompany: Boolean,
    val clientCompanyName: String,
    val outputFormatsCsv: String,
    val chartPaletteName: String,
    val dashboardTemplateName: String = "AUTO",
    val domain: String,
    val rowCount: Int,
    val colCount: Int,
    val qualityScore: Int,
    val lastStep: String,
    val aiNarrative: String,
    val aiUsedProvider: String,
    val deliveryMessage: String,
    val includeMlLab: Boolean = false,
    val includeAiAutoFix: Boolean = true,
    val includeAiSummary: Boolean = false,
    val includeDataPreviewInPdf: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
    val completedAt: Long?
)

@Entity(tableName = "changes")
data class ChangeEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val worker: String,
    val type: String,
    val description: String,
    val descriptionEn: String,
    val beforeValue: String,
    val afterValue: String,
    val reverted: Boolean,
    val sortOrder: Int
)

@Entity(tableName = "warnings")
data class WarningEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val worker: String,
    val severity: String,
    val message: String,
    val fixable: Boolean,
    val fixed: Boolean,
    val fixKey: String
)

@Entity(tableName = "prompts")
data class PromptEntity(
    @PrimaryKey val id: String,
    val title: String,
    val promptText: String,
    val languageCode: String,
    val category: String,
    val createdAt: Long
)

@Entity(tableName = "smart_memory")
data class SmartMemoryEntity(
    @PrimaryKey val clientKey: String,
    val clientDisplayName: String,
    val preferredReportLanguage: String,
    val preferredFormatsCsv: String,
    val preferredWorkMode: String,
    val preferredIncludeName: Boolean,
    val preferredIncludeLogo: Boolean,
    val preferredCompanyName: String,
    val lastInstructions: String,
    val orderCount: Int,
    val updatedAt: Long
)

@Entity(tableName = "error_logs")
data class ErrorLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val whereOccurred: String,
    val whatHappened: String,
    val whatToDo: String,
    val timestamp: Long
)

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    fun observeAllProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    suspend fun getProjectById(id: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProjectById(id: String)

    @Query("UPDATE projects SET isArchived = :archived, status = :status, updatedAt = :now WHERE id = :id")
    suspend fun updateArchiveState(id: String, archived: Boolean, status: String, now: Long)

    @Query("UPDATE projects SET amountUsd = :amount, updatedAt = :now WHERE id = :id")
    suspend fun updateAmount(id: String, amount: Double, now: Long)
}

@Dao
interface ChangeDao {
    @Query("SELECT * FROM changes WHERE projectId = :projectId ORDER BY sortOrder ASC")
    fun observeChanges(projectId: String): Flow<List<ChangeEntity>>

    @Query("SELECT * FROM changes WHERE projectId = :projectId ORDER BY sortOrder ASC")
    suspend fun getChangesForProject(projectId: String): List<ChangeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(changes: List<ChangeEntity>)

    @Query("UPDATE changes SET reverted = :reverted WHERE id = :id")
    suspend fun setReverted(id: String, reverted: Boolean)

    @Query("DELETE FROM changes WHERE projectId = :projectId")
    suspend fun deleteForProject(projectId: String)
}

@Dao
interface WarningDao {
    @Query("SELECT * FROM warnings WHERE projectId = :projectId")
    fun observeWarnings(projectId: String): Flow<List<WarningEntity>>

    @Query("SELECT * FROM warnings WHERE projectId = :projectId")
    suspend fun getWarningsForProject(projectId: String): List<WarningEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(warnings: List<WarningEntity>)

    @Query("UPDATE warnings SET fixed = :fixed WHERE id = :id")
    suspend fun setFixed(id: String, fixed: Boolean)

    @Query("DELETE FROM warnings WHERE projectId = :projectId")
    suspend fun deleteForProject(projectId: String)
}

@Dao
interface PromptDao {
    @Query("SELECT * FROM prompts ORDER BY createdAt DESC")
    fun observePrompts(): Flow<List<PromptEntity>>

    @Query("SELECT COUNT(*) FROM prompts")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPrompt(prompt: PromptEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(prompts: List<PromptEntity>)

    @Query("DELETE FROM prompts WHERE id = :id")
    suspend fun deletePrompt(id: String)
}

@Dao
interface SmartMemoryDao {
    @Query("SELECT * FROM smart_memory ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<SmartMemoryEntity>>

    @Query("SELECT * FROM smart_memory WHERE clientKey = :key LIMIT 1")
    suspend fun findByClient(key: String): SmartMemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: SmartMemoryEntity)

    @Query("DELETE FROM smart_memory")
    suspend fun clearAll()
}

@Dao
interface ErrorLogDao {
    @Query("SELECT * FROM error_logs ORDER BY timestamp DESC LIMIT 100")
    fun observeLogs(): Flow<List<ErrorLogEntity>>

    @Insert
    suspend fun insert(log: ErrorLogEntity)

    @Query("DELETE FROM error_logs")
    suspend fun clearAll()
}

@Database(
    entities = [
        ProjectEntity::class,
        ChangeEntity::class,
        WarningEntity::class,
        PromptEntity::class,
        SmartMemoryEntity::class,
        ErrorLogEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AbbasDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun changeDao(): ChangeDao
    abstract fun warningDao(): WarningDao
    abstract fun promptDao(): PromptDao
    abstract fun smartMemoryDao(): SmartMemoryDao
    abstract fun errorLogDao(): ErrorLogDao

    companion object {
        @Volatile
        private var INSTANCE: AbbasDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE projects ADD COLUMN includeMlLab INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE projects ADD COLUMN includeAiAutoFix INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE projects ADD COLUMN includeAiSummary INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE projects ADD COLUMN includeDataPreviewInPdf INTEGER NOT NULL DEFAULT 1")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE projects ADD COLUMN dashboardTemplateName TEXT NOT NULL DEFAULT 'AUTO'")
            }
        }

        fun getInstance(context: Context): AbbasDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AbbasDatabase::class.java,
                    "abbas_data_studio.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
