package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.NetworkMode
import com.example.domain.model.StudentAccount
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "iraqi_edu_prefs")

class UserPreferencesStore(private val context: Context) {

    private object Keys {
        val NAME = stringPreferencesKey("student_name")
        val EMAIL = stringPreferencesKey("student_email")
        val PHONE = stringPreferencesKey("student_phone")
        val AVATAR_URI = stringPreferencesKey("student_avatar_uri")
        val GOVERNORATE = stringPreferencesKey("governorate")
        val STAGE_CODE = stringPreferencesKey("stage_code")
        val GRADE_CODE = stringPreferencesKey("grade_code")
        val BRANCH_CODE = stringPreferencesKey("branch_code")
        val ACADEMIC_YEAR = stringPreferencesKey("academic_year")
        val IS_LOGGED_IN = booleanPreferencesKey("is_logged_in")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val IS_PLUS = booleanPreferencesKey("is_plus")
        val PLUS_PLAN = stringPreferencesKey("plus_plan")
        val POINTS = intPreferencesKey("total_points")
        val STREAK_DAYS = intPreferencesKey("streak_days")
        val BEST_STREAK_DAYS = intPreferencesKey("best_streak_days")
        val LAST_STUDY_EPOCH_DAY = longPreferencesKey("last_study_epoch_day")
        val HIDE_NAME_LEADERBOARD = booleanPreferencesKey("hide_name_leaderboard")
        val MINOR_PRIVACY_ENABLED = booleanPreferencesKey("minor_privacy_enabled")
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val NETWORK_MODE = stringPreferencesKey("network_mode")
        val SYNC_SERVER_URL = stringPreferencesKey("sync_server_url")
        val AUTH_TOKEN = stringPreferencesKey("auth_token")
        val LAST_SYNCED_AT = stringPreferencesKey("last_synced_at")
        val DISPLAY_ALIAS_AR = stringPreferencesKey("leaderboard_display_alias_ar")
        val AVATAR_PRESET_KEY = stringPreferencesKey("leaderboard_avatar_preset_key")
    }

    val accountFlow: Flow<StudentAccount> = context.dataStore.data.map { prefs ->
        val points = prefs[Keys.POINTS] ?: 180
        val computedRank = (105 - (points / 16)).coerceIn(1, 100)
        val networkModeName = prefs[Keys.NETWORK_MODE] ?: NetworkMode.AUTO.name
        val mode = runCatching { NetworkMode.valueOf(networkModeName) }.getOrDefault(NetworkMode.AUTO)
        val streak = prefs[Keys.STREAK_DAYS] ?: 1
        val bestStreak = (prefs[Keys.BEST_STREAK_DAYS] ?: streak).coerceAtLeast(streak)
        StudentAccount(
            nameAr = prefs[Keys.NAME] ?: "طالب المنصة",
            email = prefs[Keys.EMAIL] ?: "student@iraqiedu.iq",
            governorateAr = prefs[Keys.GOVERNORATE] ?: "بغداد",
            stageCode = prefs[Keys.STAGE_CODE] ?: "PREPARATORY",
            gradeCode = prefs[Keys.GRADE_CODE] ?: "G06_PRE",
            branchCode = prefs[Keys.BRANCH_CODE] ?: "SCIENTIFIC",
            academicYear = prefs[Keys.ACADEMIC_YEAR] ?: "2026 - 2027 (المنهج الحالي)",
            isLoggedIn = prefs[Keys.IS_LOGGED_IN] ?: false,
            hasCompletedOnboarding = prefs[Keys.ONBOARDING_DONE] ?: false,
            isPlusSubscriber = prefs[Keys.IS_PLUS] ?: false,
            plusPlanName = prefs[Keys.PLUS_PLAN] ?: "الخطة المجانية",
            totalPoints = points,
            iraqiRank = computedRank,
            governorateRank = (computedRank / 3).coerceAtLeast(1),
            streakDays = streak,
            darkMode = prefs[Keys.DARK_MODE] ?: false,
            networkMode = mode,
            phoneNumber = prefs[Keys.PHONE] ?: "",
            avatarUri = prefs[Keys.AVATAR_URI]?.ifBlank { null },
            bestStreakDays = bestStreak,
            hideNameOnLeaderboard = prefs[Keys.HIDE_NAME_LEADERBOARD] ?: true,
            isMinorPrivacyEnabled = prefs[Keys.MINOR_PRIVACY_ENABLED] ?: true,
            syncServerUrl = prefs[Keys.SYNC_SERVER_URL] ?: "http://10.0.2.2:8080/",
            authToken = prefs[Keys.AUTH_TOKEN]?.ifBlank { null },
            lastSyncedAtLabel = prefs[Keys.LAST_SYNCED_AT]?.ifBlank { null },
            displayAliasAr = prefs[Keys.DISPLAY_ALIAS_AR] ?: "",
            avatarPresetKey = prefs[Keys.AVATAR_PRESET_KEY] ?: "crest",
        )
    }

    suspend fun login(
        nameAr: String,
        email: String,
        governorateAr: String,
        phoneCanonical: String = "",
        avatarUri: String? = null,
        completedOnboarding: Boolean? = null,
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.NAME] = nameAr.ifBlank { "طالب المنصة" }
            if (email.isNotBlank()) prefs[Keys.EMAIL] = email.trim()
            if (phoneCanonical.isNotBlank()) prefs[Keys.PHONE] = phoneCanonical
            if (governorateAr.isNotBlank()) prefs[Keys.GOVERNORATE] = governorateAr
            if (!avatarUri.isNullOrBlank()) prefs[Keys.AVATAR_URI] = avatarUri
            if (completedOnboarding != null) prefs[Keys.ONBOARDING_DONE] = completedOnboarding
            prefs[Keys.IS_LOGGED_IN] = true
        }
    }

    suspend fun saveAcademicSelection(
        stageCode: String,
        gradeCode: String,
        branchCode: String,
        academicYear: String,
        completedOnboarding: Boolean = true,
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.STAGE_CODE] = stageCode
            prefs[Keys.GRADE_CODE] = gradeCode
            prefs[Keys.BRANCH_CODE] = branchCode
            prefs[Keys.ACADEMIC_YEAR] = academicYear
            prefs[Keys.ONBOARDING_DONE] = completedOnboarding
        }
    }

    suspend fun updateProfile(
        nameAr: String,
        governorateAr: String,
        avatarUri: String? = null,
        clearAvatar: Boolean = false,
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.NAME] = nameAr
            prefs[Keys.GOVERNORATE] = governorateAr
            if (clearAvatar) {
                prefs.remove(Keys.AVATAR_URI)
            } else if (!avatarUri.isNullOrBlank()) {
                prefs[Keys.AVATAR_URI] = avatarUri
            }
        }
    }

    suspend fun updatePrivacySettings(
        hideNameOnLeaderboard: Boolean,
        minorPrivacyEnabled: Boolean,
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.HIDE_NAME_LEADERBOARD] = hideNameOnLeaderboard
            prefs[Keys.MINOR_PRIVACY_ENABLED] = minorPrivacyEnabled
        }
    }

    suspend fun updateLeaderboardIdentity(
        displayAliasAr: String,
        avatarPresetKey: String,
        hideNameOnLeaderboard: Boolean,
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DISPLAY_ALIAS_AR] = displayAliasAr.trim().take(48)
            prefs[Keys.AVATAR_PRESET_KEY] = avatarPresetKey.trim().ifBlank { "crest" }
            prefs[Keys.HIDE_NAME_LEADERBOARD] = hideNameOnLeaderboard
        }
    }

    suspend fun recordStudyActivityToday(nowMillis: Long = System.currentTimeMillis()) {
        val todayEpochDay = nowMillis / 86_400_000L
        context.dataStore.edit { prefs ->
            val lastDay = prefs[Keys.LAST_STUDY_EPOCH_DAY] ?: -1L
            val currentStreak = prefs[Keys.STREAK_DAYS] ?: 0
            val newStreak = when {
                lastDay == todayEpochDay -> currentStreak.coerceAtLeast(1)
                lastDay == todayEpochDay - 1L -> currentStreak + 1
                else -> 1
            }
            prefs[Keys.LAST_STUDY_EPOCH_DAY] = todayEpochDay
            prefs[Keys.STREAK_DAYS] = newStreak
            val best = prefs[Keys.BEST_STREAK_DAYS] ?: 1
            if (newStreak > best) {
                prefs[Keys.BEST_STREAK_DAYS] = newStreak
            }
        }
    }

    suspend fun addPoints(delta: Int) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.POINTS] ?: 180
            prefs[Keys.POINTS] = (current + delta).coerceAtLeast(0)
        }
    }

    suspend fun activatePlus(planName: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.IS_PLUS] = true
            prefs[Keys.PLUS_PLAN] = planName
        }
    }

    suspend fun cancelPlus() {
        context.dataStore.edit { prefs ->
            prefs[Keys.IS_PLUS] = false
            prefs[Keys.PLUS_PLAN] = "الخطة المجانية"
        }
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DARK_MODE] = enabled
        }
    }

    suspend fun setNetworkMode(mode: NetworkMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.NETWORK_MODE] = mode.name
        }
    }

    suspend fun setSyncServerUrl(url: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SYNC_SERVER_URL] = url.trim().ifBlank { "http://10.0.2.2:8080/" }
        }
    }

    suspend fun setAuthToken(token: String?) {
        context.dataStore.edit { prefs ->
            if (token.isNullOrBlank()) prefs.remove(Keys.AUTH_TOKEN)
            else prefs[Keys.AUTH_TOKEN] = token
        }
    }

    suspend fun setLastSyncedAt(label: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_SYNCED_AT] = label
        }
    }

    suspend fun resetProgressOnly() {
        context.dataStore.edit { prefs ->
            prefs[Keys.POINTS] = 0
            prefs[Keys.STREAK_DAYS] = 0
            prefs.remove(Keys.LAST_STUDY_EPOCH_DAY)
        }
    }

    suspend fun logout() {
        context.dataStore.edit { prefs ->
            prefs[Keys.IS_LOGGED_IN] = false
            prefs[Keys.ONBOARDING_DONE] = false
        }
    }

    suspend fun deleteAllData() {
        context.dataStore.edit { prefs ->
            prefs.clear()
        }
    }
}
