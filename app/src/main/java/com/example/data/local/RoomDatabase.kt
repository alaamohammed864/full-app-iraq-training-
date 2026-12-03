package com.example.data.local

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

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val itemId: String,
    val itemType: String, // TEXTBOOK, EXAM, QUESTION
    val titleAr: String,
    val subtitleAr: String,
    val gradeCode: String,
    val subjectCode: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "quiz_results")
data class QuizResultEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val titleAr: String,
    val gradeCode: String,
    val branchCode: String,
    val subjectCode: String,
    val subjectAr: String,
    val totalQuestions: Int,
    val correctCount: Int,
    val wrongCount: Int,
    val scorePercent: Int,
    val pointsEarned: Int,
    val completedAt: Long = System.currentTimeMillis(),
    val durationSeconds: Int = 0,
    val difficultyTier: String = "MEDIUM",
    val quizFingerprint: String = "",
    val idempotencyKey: String = "",
    val antiCheatStatus: String = "VERIFIED",
)

@Entity(tableName = "notifications")
data class NotificationEntity(
    @PrimaryKey val id: String,
    val titleAr: String,
    val bodyAr: String,
    val categoryAr: String,
    val timestampLabelAr: String,
    val isRead: Boolean = false,
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val threadId: String,
    val senderNameAr: String,
    val isFromStudent: Boolean,
    val messageAr: String,
    val timeLabelAr: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "active_quiz_sessions")
data class ActiveQuizSessionEntity(
    @PrimaryKey val sessionId: String = "CURRENT_ACTIVE_SESSION",
    val titleAr: String,
    val subjectCode: String,
    val subjectAr: String,
    val branchAr: String,
    val modeLabelAr: String,
    val questionIdsCsv: String,
    val currentIndex: Int,
    val answersJson: String,
    val timeLimitSeconds: Int,
    val remainingSeconds: Int,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "question_attempts")
data class QuestionAttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val questionId: String,
    val subjectCode: String,
    val subjectAr: String,
    val chapterAr: String,
    val topicAr: String,
    val questionType: String,
    val isCorrect: Boolean,
    val gradingStatus: String,
    val studentWrittenAnswer: String,
    val marksEarned: Int,
    val maxMarks: Int,
    val attemptedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "student_auth_records")
data class StudentAuthRecordEntity(
    @PrimaryKey val phoneCanonical: String,
    val fullNameAr: String,
    val governorateAr: String,
    val passwordHash: String,
    val passwordSalt: String,
    val stageCode: String = "PREPARATORY",
    val gradeCode: String = "G06_PRE",
    val branchCode: String = "SCIENTIFIC",
    val academicYear: String = "2026 - 2027 (المنهج الحالي)",
    val avatarUri: String? = null,
    val hideNameOnLeaderboard: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "completed_lessons")
data class CompletedLessonEntity(
    @PrimaryKey val lessonId: String,
    val subjectCode: String,
    val subjectAr: String,
    val titleAr: String,
    val gradeCode: String,
    val completedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "claimed_rewards")
data class ClaimedRewardEntity(
    @PrimaryKey val claimId: String,
    val kind: String, // DAILY, WEEKLY, REWARD
    val xpAwarded: Int,
    val claimedAt: Long = System.currentTimeMillis(),
)

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE itemId = :itemId")
    suspend fun deleteById(itemId: String)

    @Query("DELETE FROM favorites")
    suspend fun clearAll()
}

@Dao
interface QuizResultDao {
    @Query("SELECT * FROM quiz_results ORDER BY completedAt DESC")
    fun observeAll(): Flow<List<QuizResultEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(result: QuizResultEntity)

    @Query("DELETE FROM quiz_results")
    suspend fun clearAll()
}

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications ORDER BY isRead ASC")
    fun observeAll(): Flow<List<NotificationEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<NotificationEntity>)

    @Query("UPDATE notifications SET isRead = 1 WHERE id = :id")
    suspend fun markRead(id: String)

    @Query("UPDATE notifications SET isRead = 1")
    suspend fun markAllRead()

    @Query("DELETE FROM notifications")
    suspend fun clearAll()
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages WHERE threadId = :threadId ORDER BY createdAt ASC, id ASC")
    fun observeThread(threadId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(msg: ChatMessageEntity)

    @Query("SELECT COUNT(*) FROM chat_messages")
    suspend fun count(): Int

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}

@Dao
interface ActiveQuizSessionDao {
    @Query("SELECT * FROM active_quiz_sessions WHERE sessionId = 'CURRENT_ACTIVE_SESSION' LIMIT 1")
    fun observeCurrentSession(): Flow<ActiveQuizSessionEntity?>

    @Query("SELECT * FROM active_quiz_sessions WHERE sessionId = 'CURRENT_ACTIVE_SESSION' LIMIT 1")
    suspend fun getCurrentSession(): ActiveQuizSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: ActiveQuizSessionEntity)

    @Query("DELETE FROM active_quiz_sessions")
    suspend fun clear()
}

@Dao
interface QuestionAttemptDao {
    @Query("SELECT * FROM question_attempts ORDER BY attemptedAt DESC")
    fun observeAll(): Flow<List<QuestionAttemptEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(attempts: List<QuestionAttemptEntity>)

    @Query("SELECT DISTINCT questionId FROM question_attempts WHERE isCorrect = 0")
    fun observeWrongQuestionIds(): Flow<List<String>>

    @Query("DELETE FROM question_attempts")
    suspend fun clearAll()
}

@Dao
interface StudentAuthDao {
    @Query("SELECT * FROM student_auth_records WHERE phoneCanonical = :phone LIMIT 1")
    suspend fun findByPhone(phone: String): StudentAuthRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: StudentAuthRecordEntity)

    @Query("UPDATE student_auth_records SET passwordHash = :hash, passwordSalt = :salt, updatedAt = :updatedAt WHERE phoneCanonical = :phone")
    suspend fun updatePassword(phone: String, hash: String, salt: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM student_auth_records WHERE phoneCanonical = :phone")
    suspend fun deleteByPhone(phone: String)

    @Query("DELETE FROM student_auth_records")
    suspend fun clearAll()
}

@Dao
interface CompletedLessonDao {
    @Query("SELECT * FROM completed_lessons ORDER BY completedAt DESC")
    fun observeAll(): Flow<List<CompletedLessonEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(lesson: CompletedLessonEntity)

    @Query("DELETE FROM completed_lessons WHERE lessonId = :lessonId")
    suspend fun deleteById(lessonId: String)

    @Query("DELETE FROM completed_lessons")
    suspend fun clearAll()
}

@Dao
interface ClaimedRewardDao {
    @Query("SELECT * FROM claimed_rewards ORDER BY claimedAt DESC")
    fun observeAll(): Flow<List<ClaimedRewardEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(claim: ClaimedRewardEntity)

    @Query("DELETE FROM claimed_rewards")
    suspend fun clearAll()
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `active_quiz_sessions` (
                `sessionId` TEXT NOT NULL,
                `titleAr` TEXT NOT NULL,
                `subjectCode` TEXT NOT NULL,
                `subjectAr` TEXT NOT NULL,
                `branchAr` TEXT NOT NULL,
                `modeLabelAr` TEXT NOT NULL,
                `questionIdsCsv` TEXT NOT NULL,
                `currentIndex` INTEGER NOT NULL,
                `answersJson` TEXT NOT NULL,
                `timeLimitSeconds` INTEGER NOT NULL,
                `remainingSeconds` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`sessionId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `question_attempts` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `questionId` TEXT NOT NULL,
                `subjectCode` TEXT NOT NULL,
                `subjectAr` TEXT NOT NULL,
                `chapterAr` TEXT NOT NULL,
                `topicAr` TEXT NOT NULL,
                `questionType` TEXT NOT NULL,
                `isCorrect` INTEGER NOT NULL,
                `gradingStatus` TEXT NOT NULL,
                `studentWrittenAnswer` TEXT NOT NULL,
                `marksEarned` INTEGER NOT NULL,
                `maxMarks` INTEGER NOT NULL,
                `attemptedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `quiz_results` ADD COLUMN `durationSeconds` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `student_auth_records` (
                `phoneCanonical` TEXT NOT NULL,
                `fullNameAr` TEXT NOT NULL,
                `governorateAr` TEXT NOT NULL,
                `passwordHash` TEXT NOT NULL,
                `passwordSalt` TEXT NOT NULL,
                `stageCode` TEXT NOT NULL,
                `gradeCode` TEXT NOT NULL,
                `branchCode` TEXT NOT NULL,
                `academicYear` TEXT NOT NULL,
                `avatarUri` TEXT,
                `hideNameOnLeaderboard` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`phoneCanonical`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `completed_lessons` (
                `lessonId` TEXT NOT NULL,
                `subjectCode` TEXT NOT NULL,
                `subjectAr` TEXT NOT NULL,
                `titleAr` TEXT NOT NULL,
                `gradeCode` TEXT NOT NULL,
                `completedAt` INTEGER NOT NULL,
                PRIMARY KEY(`lessonId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `claimed_rewards` (
                `claimId` TEXT NOT NULL,
                `kind` TEXT NOT NULL,
                `xpAwarded` INTEGER NOT NULL,
                `claimedAt` INTEGER NOT NULL,
                PRIMARY KEY(`claimId`)
            )
            """.trimIndent()
        )
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `quiz_results` ADD COLUMN `difficultyTier` TEXT NOT NULL DEFAULT 'MEDIUM'")
        db.execSQL("ALTER TABLE `quiz_results` ADD COLUMN `quizFingerprint` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `quiz_results` ADD COLUMN `idempotencyKey` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `quiz_results` ADD COLUMN `antiCheatStatus` TEXT NOT NULL DEFAULT 'VERIFIED'")
    }
}

@Database(
    entities = [
        FavoriteEntity::class,
        QuizResultEntity::class,
        NotificationEntity::class,
        ChatMessageEntity::class,
        ActiveQuizSessionEntity::class,
        QuestionAttemptEntity::class,
        StudentAuthRecordEntity::class,
        CompletedLessonEntity::class,
        ClaimedRewardEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class IraqiEduDatabase : RoomDatabase() {
    abstract fun favoriteDao(): FavoriteDao
    abstract fun quizResultDao(): QuizResultDao
    abstract fun notificationDao(): NotificationDao
    abstract fun chatDao(): ChatDao
    abstract fun activeQuizSessionDao(): ActiveQuizSessionDao
    abstract fun questionAttemptDao(): QuestionAttemptDao
    abstract fun studentAuthDao(): StudentAuthDao
    abstract fun completedLessonDao(): CompletedLessonDao
    abstract fun claimedRewardDao(): ClaimedRewardDao

    companion object {
        @Volatile
        private var instance: IraqiEduDatabase? = null

        fun getInstance(context: Context): IraqiEduDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    IraqiEduDatabase::class.java,
                    "iraqi_edu_local.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { instance = it }
            }
        }
    }
}
