package com.example.data.remote

import com.squareup.moshi.Json
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

data class HealthResponse(
    val status: String = "ok",
    @Json(name = "tables_verified") val tablesVerified: Int = 32,
    val counts: Map<String, Int> = emptyMap(),
)

data class AuthRequest(
    val email: String? = null,
    val phone: String? = null,
    val password: String,
    @Json(name = "full_name_ar") val fullNameAr: String? = null,
    @Json(name = "governorate_ar") val governorateAr: String? = null,
    @Json(name = "grade_code") val gradeCode: String? = null,
    @Json(name = "branch_code") val branchCode: String? = null,
)

data class AuthResponse(
    val token: String? = null,
    @Json(name = "user_id") val userId: Int? = null,
    val role: String? = null,
    @Json(name = "display_name_ar") val displayNameAr: String? = null,
    val error: String? = null,
)

data class RemoteQuestionOptionDto(
    @Json(name = "option_label") val optionLabel: String = "",
    @Json(name = "option_text_ar") val optionTextAr: String = "",
    @Json(name = "is_correct") val isCorrect: Int = 0,
)

data class RemoteQuestionDto(
    val id: Int = 0,
    @Json(name = "external_ref") val externalRef: String? = null,
    @Json(name = "grade_code") val gradeCode: String = "",
    @Json(name = "branch_code") val branchCode: String = "",
    @Json(name = "subject_code") val subjectCode: String = "",
    @Json(name = "subject_ar") val subjectAr: String = "",
    @Json(name = "topic_ar") val topicAr: String? = null,
    @Json(name = "exam_year") val examYear: Int? = null,
    @Json(name = "round_ar") val roundAr: String? = null,
    @Json(name = "question_type") val questionType: String = "MCQ",
    @Json(name = "question_text_ar") val questionTextAr: String = "",
    @Json(name = "verification_level") val verificationLevel: String = "NEEDS_REVIEW",
    @Json(name = "source_name") val sourceName: String = "",
    @Json(name = "answer_text_ar") val answerTextAr: String? = null,
    @Json(name = "explanation_ar") val explanationAr: String? = null,
    @Json(name = "is_official_model_answer") val isOfficialModelAnswer: Int? = null,
    val options: List<RemoteQuestionOptionDto> = emptyList(),
)

data class RemoteQuestionsResponse(
    val count: Int = 0,
    val items: List<RemoteQuestionDto> = emptyList(),
)

data class SubscriptionPlanDto(
    @Json(name = "plan_code") val planCode: String = "",
    @Json(name = "title_ar") val titleAr: String = "",
    @Json(name = "duration_days") val durationDays: Int = 30,
    @Json(name = "price_iqd") val priceIqd: Int = 0,
)

data class SubscriptionPlansResponse(
    val items: List<SubscriptionPlanDto> = emptyList(),
)

data class RedeemCodeRequest(val code: String)

data class RedeemCodeResponse(
    val activated: Boolean = false,
    @Json(name = "plan_code") val planCode: String? = null,
    @Json(name = "duration_days") val durationDays: Int = 0,
    @Json(name = "expires_at") val expiresAt: String? = null,
    val error: String? = null,
)

data class LeaderboardItemDto(
    @Json(name = "user_id") val userId: Int = 0,
    @Json(name = "rank_position") val rankPosition: Int = 1,
    @Json(name = "display_name_ar") val displayNameAr: String = "",
    @Json(name = "avatar_key") val avatarKey: String = "crest",
    @Json(name = "governorate_ar") val governorateAr: String = "بغداد",
    @Json(name = "stage_code") val stageCode: String = "PREPARATORY",
    @Json(name = "grade_code") val gradeCode: String = "G06_PRE",
    @Json(name = "grade_ar") val gradeAr: String = "",
    @Json(name = "branch_code") val branchCode: String = "SCIENTIFIC",
    @Json(name = "branch_ar") val branchAr: String = "",
    @Json(name = "subject_code") val subjectCode: String = "ALL",
    @Json(name = "raw_points") val rawPoints: Int = 0,
    @Json(name = "total_points") val totalPoints: Int = 0,
    @Json(name = "accuracy_percent") val accuracyPercent: Double = 0.0,
    @Json(name = "quizzes_completed") val quizzesCompleted: Int = 0,
    @Json(name = "streak_days") val streakDays: Int = 0,
    @Json(name = "suspicion_status") val suspicionStatus: String = "CLEAR",
)

data class LeaderboardResponse(
    val scope: String = "GRADE",
    @Json(name = "cohort_key") val cohortKey: String = "ALL",
    @Json(name = "fairness_rule_ar") val fairnessRuleAr: String = "",
    @Json(name = "is_cross_grade_weighted") val isCrossGradeWeighted: Boolean = false,
    val governorate: String? = null,
    val grade: String? = null,
    val branch: String? = null,
    val subject: String? = null,
    val items: List<LeaderboardItemDto> = emptyList(),
)

data class CompetitionDto(
    val id: Int = 0,
    val code: String = "",
    @Json(name = "title_ar") val titleAr: String = "",
    @Json(name = "description_ar") val descriptionAr: String = "",
    @Json(name = "competition_type") val competitionType: String = "DAILY",
    @Json(name = "period_label_ar") val periodLabelAr: String = "",
    @Json(name = "grade_scope_code") val gradeScopeCode: String = "ALL",
    @Json(name = "difficulty_tier") val difficultyTier: String = "MEDIUM",
    @Json(name = "reward_points") val rewardPoints: Int = 0,
    @Json(name = "participants_count") val participantsCount: Int = 0,
    val joined: Boolean = false,
    @Json(name = "my_points") val myPoints: Int = 0,
    @Json(name = "my_best_accuracy") val myBestAccuracy: Double = 0.0,
)

data class InterGovDto(
    @Json(name = "rank_position") val rankPosition: Int = 1,
    @Json(name = "governorate_ar") val governorateAr: String = "",
    @Json(name = "students_count") val studentsCount: Int = 0,
    @Json(name = "total_points") val totalPoints: Int = 0,
    @Json(name = "avg_accuracy_percent") val avgAccuracyPercent: Double = 0.0,
)

data class InterGradeDto(
    @Json(name = "rank_position") val rankPosition: Int = 1,
    @Json(name = "grade_code") val gradeCode: String = "",
    @Json(name = "grade_ar") val gradeAr: String = "",
    @Json(name = "students_count") val studentsCount: Int = 0,
    @Json(name = "avg_weighted_points") val avgWeightedPoints: Double = 0.0,
    @Json(name = "avg_accuracy_percent") val avgAccuracyPercent: Double = 0.0,
)

data class CompetitionsHubResponse(
    val competitions: List<CompetitionDto> = emptyList(),
    @Json(name = "inter_governorates") val interGovernorates: List<InterGovDto> = emptyList(),
    @Json(name = "inter_grades") val interGrades: List<InterGradeDto> = emptyList(),
)

data class JoinCompetitionRequest(
    @Json(name = "competition_id") val competitionId: Int? = null,
    @Json(name = "competition_code") val competitionCode: String? = null,
)

data class JoinCompetitionResponse(
    val joined: Boolean = true,
    val status: String = "JOINED",
    @Json(name = "title_ar") val titleAr: String = "",
)

data class LeaderboardPrefsRequest(
    @Json(name = "display_alias_ar") val displayAliasAr: String,
    @Json(name = "show_real_name") val showRealName: Boolean,
    @Json(name = "avatar_key") val avatarKey: String,
)

data class LeaderboardPrefsResponse(
    val saved: Boolean = true,
    @Json(name = "display_name_ar") val displayNameAr: String = "",
    @Json(name = "avatar_key") val avatarKey: String = "crest",
)

data class NotificationDto(
    val id: Int = 0,
    @Json(name = "title_ar") val titleAr: String = "",
    @Json(name = "body_ar") val bodyAr: String = "",
    val category: String = "SYSTEM",
    @Json(name = "is_read") val isRead: Int = 0,
    @Json(name = "created_at") val createdAt: String = "",
)

data class NotificationsResponse(val items: List<NotificationDto> = emptyList())

data class ChatMessageDto(
    val id: Int = 0,
    @Json(name = "thread_id") val threadId: String = "",
    @Json(name = "body_ar") val bodyAr: String = "",
    @Json(name = "sender_role") val senderRole: String = "STUDENT",
    @Json(name = "created_at") val createdAt: String = "",
)

data class ChatsResponse(
    @Json(name = "thread_id") val threadId: String = "",
    val items: List<ChatMessageDto> = emptyList(),
)

data class SendChatRequest(@Json(name = "body_ar") val bodyAr: String)

data class QuizSyncRequest(
    val mode: String = "CUSTOM",
    @Json(name = "grade_code") val gradeCode: String,
    @Json(name = "branch_code") val branchCode: String,
    @Json(name = "subject_code") val subjectCode: String? = null,
    @Json(name = "difficulty_tier") val difficultyTier: String = "MEDIUM",
    @Json(name = "quiz_fingerprint") val quizFingerprint: String? = null,
    @Json(name = "attempt_idempotency_key") val attemptIdempotencyKey: String? = null,
    @Json(name = "total_questions") val totalQuestions: Int,
    @Json(name = "correct_count") val correctCount: Int,
    @Json(name = "wrong_count") val wrongCount: Int,
    @Json(name = "skipped_count") val skippedCount: Int = 0,
    @Json(name = "score_percent") val scorePercent: Double,
    @Json(name = "points_earned") val pointsEarned: Int,
    @Json(name = "duration_sec") val durationSec: Int,
    @Json(name = "is_ranked") val isRanked: Boolean = true,
    @Json(name = "device_id") val deviceId: String = "android-app",
    @Json(name = "app_version") val appVersion: String = "1.0",
)

data class QuizSyncResponse(
    @Json(name = "quiz_session_id") val quizSessionId: Int? = null,
    @Json(name = "quiz_result_id") val quizResultId: Int? = null,
    @Json(name = "audit_id") val auditId: Int? = null,
    @Json(name = "total_points") val totalPoints: Int = 0,
    @Json(name = "streak_days") val streakDays: Int = 1,
    @Json(name = "points_awarded") val pointsAwarded: Int = 0,
    @Json(name = "server_computed_points") val serverComputedPoints: Int = 0,
    @Json(name = "verification_status") val verificationStatus: String = "VERIFIED",
    @Json(name = "duplicate_blocked") val duplicateBlocked: Boolean = false,
    @Json(name = "anomaly_flags") val anomalyFlags: List<String> = emptyList(),
    @Json(name = "notice_ar") val noticeAr: String = "",
)

data class OcrRequestPayload(
    @Json(name = "exam_id") val examId: Int? = null,
    @Json(name = "source_path") val sourcePath: String? = null,
)

data class OcrJobDto(
    val id: Int = 0,
    @Json(name = "exam_id") val examId: Int? = null,
    @Json(name = "source_path") val sourcePath: String = "",
    val status: String = "QUEUED",
    val engine: String? = null,
    val confidence: Double = 0.0,
    @Json(name = "created_question_id") val createdQuestionId: Int? = null,
    @Json(name = "created_at") val createdAt: String? = null,
)

data class OcrJobResponse(val job: OcrJobDto)

data class OcrJobListResponse(val items: List<OcrJobDto> = emptyList())

interface IraqiEduApiService {
    @GET("/api/v1/health")
    suspend fun health(): HealthResponse

    @POST("/api/v1/auth/login")
    suspend fun login(@Body request: AuthRequest): AuthResponse

    @POST("/api/v1/auth/register")
    suspend fun register(@Body request: AuthRequest): AuthResponse

    @GET("/api/v1/questions/search")
    suspend fun searchQuestions(
        @Query("grade") gradeCode: String? = null,
        @Query("subject") subjectCode: String? = null,
        @Query("year") year: Int? = null,
        @Query("round") roundCode: String? = null,
        @Query("q") query: String? = null,
        @Query("limit") limit: Int = 50,
    ): RemoteQuestionsResponse

    @GET("/api/v1/questions/published")
    suspend fun getPublishedQuestions(
        @Query("grade") gradeCode: String? = null,
        @Query("subject") subjectCode: String? = null,
        @Query("limit") limit: Int = 50,
    ): RemoteQuestionsResponse

    @GET("/api/v1/subscriptions/plans")
    suspend fun getSubscriptionPlans(): SubscriptionPlansResponse

    @POST("/api/v1/subscriptions/redeem")
    suspend fun redeemSubscriptionCode(
        @Header("Authorization") bearerToken: String,
        @Body request: RedeemCodeRequest,
    ): RedeemCodeResponse

    @GET("/api/v1/leaderboard")
    suspend fun getLeaderboard(
        @Query("scope") scope: String = "GRADE",
        @Query("governorate") governorate: String? = null,
        @Query("stage") stage: String? = null,
        @Query("grade") grade: String? = null,
        @Query("branch") branch: String? = null,
        @Query("subject") subject: String? = null,
    ): LeaderboardResponse

    @GET("/api/v1/competitions")
    suspend fun getCompetitions(
        @Header("Authorization") bearerToken: String? = null,
    ): CompetitionsHubResponse

    @POST("/api/v1/competitions/join")
    suspend fun joinCompetition(
        @Header("Authorization") bearerToken: String,
        @Body request: JoinCompetitionRequest,
    ): JoinCompetitionResponse

    @POST("/api/v1/student/leaderboard-preferences")
    suspend fun updateLeaderboardPreferences(
        @Header("Authorization") bearerToken: String,
        @Body request: LeaderboardPrefsRequest,
    ): LeaderboardPrefsResponse

    @GET("/api/v1/student/notifications")
    suspend fun getStudentNotifications(
        @Header("Authorization") bearerToken: String,
    ): NotificationsResponse

    @GET("/api/v1/student/chats")
    suspend fun getStudentChats(
        @Header("Authorization") bearerToken: String,
    ): ChatsResponse

    @POST("/api/v1/student/chats")
    suspend fun sendStudentChat(
        @Header("Authorization") bearerToken: String,
        @Body request: SendChatRequest,
    ): ChatMessageDto

    @POST("/api/v1/quizzes/sync")
    suspend fun syncQuizResult(
        @Header("Authorization") bearerToken: String,
        @Body request: QuizSyncRequest,
    ): QuizSyncResponse

    @GET("/api/v1/student/ocr-jobs")
    suspend fun getStudentOcrJobs(
        @Header("Authorization") bearerToken: String,
    ): OcrJobListResponse

    @POST("/api/v1/student/ocr-requests")
    suspend fun requestExamOcr(
        @Header("Authorization") bearerToken: String,
        @Body payload: OcrRequestPayload,
    ): OcrJobResponse
}
