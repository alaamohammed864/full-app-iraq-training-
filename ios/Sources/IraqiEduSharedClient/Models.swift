import Foundation

// Shared DTO models matching /contracts/openapi/v1/api-spec.yaml (ISO-8601 UTC + snake_case)

public enum LeaderboardScope: String, Codable, CaseIterable, Sendable {
    case grade = "GRADE"
    case branch = "BRANCH"
    case subject = "SUBJECT"
    case stage = "STAGE"
    case governorate = "GOVERNORATE"
    case iraq = "IRAQ"
}

public struct StudentAuthRequest: Codable, Sendable {
    public let fullNameAr: String?
    public let phone: String
    public let password: String
    public let governorate: String?
    public let stageCode: String?
    public let gradeCode: String?
    public let branchCode: String?

    enum CodingKeys: String, CodingKey {
        case fullNameAr = "full_name_ar"
        case phone
        case password
        case governorate
        case stageCode = "stage_code"
        case gradeCode = "grade_code"
        case branchCode = "branch_code"
    }
}

public struct StudentAuthResponse: Codable, Sendable {
    public let token: String
    public let user: StudentProfileDto
}

public struct StudentProfileDto: Codable, Sendable {
    public let id: Int
    public let fullNameAr: String
    public let governorate: String
    public let stageCode: String
    public let gradeCode: String
    public let branchCode: String
    public let totalPoints: Int
    public let isPlusSubscriber: Bool

    enum CodingKeys: String, CodingKey {
        case id
        case fullNameAr = "full_name_ar"
        case governorate
        case stageCode = "stage_code"
        case gradeCode = "grade_code"
        case branchCode = "branch_code"
        case totalPoints = "total_points"
        case isPlusSubscriber = "is_plus_subscriber"
    }
}

public struct QuizSyncRequest: Codable, Sendable {
    public let gradeCode: String
    public let branchCode: String
    public let subjectCode: String
    public let totalQuestions: Int
    public let correctCount: Int
    public let wrongCount: Int
    public let scorePercent: Double
    public let pointsEarned: Int
    public let durationSec: Int
    public let difficultyTier: String
    public let idempotencyKey: String
    public let quizFingerprint: String
    public let streakDays: Int

    enum CodingKeys: String, CodingKey {
        case gradeCode = "grade_code"
        case branchCode = "branch_code"
        case subjectCode = "subject_code"
        case totalQuestions = "total_questions"
        case correctCount = "correct_count"
        case wrongCount = "wrong_count"
        case scorePercent = "score_percent"
        case pointsEarned = "points_earned"
        case durationSec = "duration_sec"
        case difficultyTier = "difficulty_tier"
        case idempotencyKey = "idempotency_key"
        case quizFingerprint = "quiz_fingerprint"
        case streakDays = "streak_days"
    }
}

public struct QuizSyncResponse: Codable, Sendable {
    public let saved: Bool
    public let verificationStatus: String
    public let awardedPoints: Int
    public let duplicateBlocked: Bool
    public let anomalyFlags: [String]
    public let noticeAr: String

    enum CodingKeys: String, CodingKey {
        case saved
        case verificationStatus = "verification_status"
        case awardedPoints = "awarded_points"
        case duplicateBlocked = "duplicate_blocked"
        case anomalyFlags = "anomaly_flags"
        case noticeAr = "notice_ar"
    }
}

public struct LeaderboardEntryDto: Codable, Identifiable, Sendable {
    public var id: String { "\(rank)_\(displayNameAr)" }
    public let rank: Int
    public let displayNameAr: String
    public let governorate: String
    public let gradeCode: String
    public let branchCode: String
    public let points: Int
    public let weightedPoints: Int
    public let accuracyPercent: Int
    public let avatarKey: String
    public let isCurrentUser: Bool

    enum CodingKeys: String, CodingKey {
        case rank
        case displayNameAr = "display_name_ar"
        case governorate
        case gradeCode = "grade_code"
        case branchCode = "branch_code"
        case points
        case weightedPoints = "weighted_points"
        case accuracyPercent = "accuracy_percent"
        case avatarKey = "avatar_key"
        case isCurrentUser = "is_current_user"
    }
}

public struct LeaderboardResponse: Codable, Sendable {
    public let scope: String
    public let cohortSummaryAr: String
    public let fairnessRuleAr: String
    public let items: [LeaderboardEntryDto]
    public let currentUser: LeaderboardEntryDto?

    enum CodingKeys: String, CodingKey {
        case scope
        case cohortSummaryAr = "cohort_summary_ar"
        case fairnessRuleAr = "fairness_rule_ar"
        case items
        case currentUser = "current_user"
    }
}
