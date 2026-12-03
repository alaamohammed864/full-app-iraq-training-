package com.example.domain.engine

import com.example.data.local.QuestionAttemptEntity
import com.example.data.local.QuizResultEntity
import com.example.domain.model.AnsweredQuestionRecord
import com.example.domain.model.ExamMode
import com.example.domain.model.GradingStatus
import com.example.domain.model.QuizFilterCriteria
import com.example.domain.model.QuizQuestion
import com.example.domain.model.RecurringMistakeItem
import com.example.domain.model.SmartStudyPlanItem
import com.example.domain.model.StudentAnalyticsReport
import com.example.domain.model.SubjectInfo
import com.example.domain.model.SubjectMastery
import kotlin.math.roundToInt
import kotlin.random.Random

object IraqiExamEngine {

    /**
     * Filters questions across all 10 educational criteria and all 11 exam modes,
     * ensuring strictly zero duplicate question IDs in any generated quiz session.
     */
    fun buildSessionQuestions(
        bank: List<QuizQuestion>,
        criteria: QuizFilterCriteria,
        wrongQuestionIds: Set<String> = emptySet(),
        savedQuestionIds: Set<String> = emptySet(),
        randomSeed: Long? = null,
    ): List<QuizQuestion> {
        val distinctBank = bank.distinctBy { it.id }

        val modePool = when (criteria.examMode) {
            ExamMode.MISTAKE_REVIEW -> {
                distinctBank.filter { it.id in wrongQuestionIds }
            }
            ExamMode.SAVED_QUESTIONS -> {
                distinctBank.filter { it.id in savedQuestionIds }
            }
            ExamMode.MINISTERIAL_YEAR -> {
                distinctBank.filter { q ->
                    (criteria.year == null || q.year == criteria.year)
                }
            }
            ExamMode.MINISTERIAL_ALL_YEARS -> {
                distinctBank.filter { it.year != null }
            }
            ExamMode.BY_ROUND -> {
                distinctBank.filter { q ->
                    criteria.roundAr.isNullOrBlank() ||
                        criteria.roundAr == "الكل" ||
                        q.roundAr?.contains(criteria.roundAr) == true
                }
            }
            else -> distinctBank
        }

        val filtered = modePool.filter { q ->
            val stageOk = criteria.stageCode.isNullOrBlank() || criteria.stageCode == "ALL" || q.stageCode == criteria.stageCode
            val gradeOk = criteria.gradeCode.isNullOrBlank() || criteria.gradeCode == "ALL" || q.gradeCode == criteria.gradeCode
            val branchOk = criteria.branchCode.isNullOrBlank() || criteria.branchCode == "ALL" ||
                q.branchCode == criteria.branchCode || q.branchCode == "GENERAL" || criteria.branchCode == "GENERAL" ||
                (criteria.branchCode == "SCIENTIFIC" && q.branchCode in setOf("BIOLOGICAL", "APPLIED", "SCIENTIFIC"))
            val subjectOk = criteria.subjectCode.isNullOrBlank() || criteria.subjectCode == "ALL" || q.subjectCode == criteria.subjectCode
            val curriculumOk = criteria.curriculumVersion.isNullOrBlank() || criteria.curriculumVersion == "الكل" ||
                q.curriculumVersion.contains(criteria.curriculumVersion.take(4))
            val chapterOk = criteria.chapterAr.isNullOrBlank() || criteria.chapterAr == "الكل" ||
                q.chapterAr.contains(criteria.chapterAr)
            val topicOk = criteria.topicAr.isNullOrBlank() || criteria.topicAr == "الكل" ||
                q.topicAr.contains(criteria.topicAr)
            val yearOk = criteria.year == null || q.year == criteria.year
            val roundOk = criteria.roundAr.isNullOrBlank() || criteria.roundAr == "الكل" ||
                q.roundAr?.contains(criteria.roundAr) == true
            val typeOk = criteria.questionType == null || q.questionType == criteria.questionType

            stageOk && gradeOk && branchOk && subjectOk && curriculumOk &&
                chapterOk && topicOk && yearOk && roundOk && typeOk
        }

        // Fallback gracefully ONLY for General/Random/Subject/AllYears modes when strict grade+branch filter narrows to 0,
        // while keeping Mistake Review / Saved Questions / Explicit Chapter+Topic+Type honest (empty -> EmptyState).
        val effectivePool = if (
            filtered.isEmpty() &&
            criteria.examMode !in setOf(ExamMode.MISTAKE_REVIEW, ExamMode.SAVED_QUESTIONS, ExamMode.CUSTOM) &&
            criteria.questionType == null &&
            criteria.chapterAr.isNullOrBlank() &&
            criteria.topicAr.isNullOrBlank()
        ) {
            modePool.filter { q ->
                val subjOk = criteria.subjectCode.isNullOrBlank() || criteria.subjectCode == "ALL" || q.subjectCode == criteria.subjectCode
                val yearOk = criteria.year == null || q.year == criteria.year
                subjOk && yearOk
            }
        } else {
            filtered
        }

        val unique = effectivePool.distinctBy { it.id }
        val ordered = if (criteria.shuffleOrder) {
            val rng = randomSeed?.let { Random(it) } ?: Random.Default
            unique.shuffled(rng)
        } else {
            unique
        }
        return ordered.take(criteria.questionCount.coerceAtLeast(1))
    }

    /**
     * Auto-grades MCQ and True/False strictly; for essays, definitions, reasoning, math/chemistry problems,
     * comparisons, diagram labeling, tables, and multi-part questions, enforces structured rubric criteria
     * and marks human/teacher review as required for official scoring (never AI-only official grades).
     */
    fun gradeAnswer(
        question: QuizQuestion,
        selectedOptionIndex: Int?,
        writtenAnswerAr: String = "",
        checkedRubricIndices: Set<Int> = emptySet(),
        requestHumanReview: Boolean = false,
    ): AnsweredQuestionRecord {
        if (question.isAutoGradable) {
            val chosen = selectedOptionIndex?.let { question.options.getOrNull(it) }
            val isCorrect = chosen?.isCorrect == true
            return AnsweredQuestionRecord(
                question = question,
                selectedOptionIndex = selectedOptionIndex,
                isCorrect = isCorrect,
                writtenAnswerAr = writtenAnswerAr,
                checkedRubricIndices = emptySet(),
                gradingStatus = GradingStatus.AUTO_GRADED,
                marksEarned = if (isCorrect) question.maxMarks else 0,
                maxMarks = question.maxMarks,
            )
        }

        // Rubric-based / Human-review path
        val totalRubrics = question.gradingRubricSteps.size
        return if (totalRubrics > 0 && selectedOptionIndex == null) {
            val ratio = checkedRubricIndices.size.toFloat() / totalRubrics.toFloat()
            val earned = (question.maxMarks * ratio).roundToInt().coerceIn(0, question.maxMarks)
            val status = if (requestHumanReview || writtenAnswerAr.isNotBlank()) {
                GradingStatus.RUBRIC_SELF_CHECKED
            } else {
                GradingStatus.PENDING_HUMAN_REVIEW
            }
            val passedProvisional = !requestHumanReview && ratio >= 0.6f
            AnsweredQuestionRecord(
                question = question,
                selectedOptionIndex = null,
                isCorrect = passedProvisional,
                writtenAnswerAr = writtenAnswerAr,
                checkedRubricIndices = checkedRubricIndices,
                gradingStatus = if (requestHumanReview) GradingStatus.PENDING_HUMAN_REVIEW else status,
                marksEarned = earned,
                maxMarks = question.maxMarks,
            )
        } else {
            val chosen = selectedOptionIndex?.let { question.options.getOrNull(it) }
            val isCorrect = chosen?.isCorrect == true
            AnsweredQuestionRecord(
                question = question,
                selectedOptionIndex = selectedOptionIndex,
                isCorrect = isCorrect,
                writtenAnswerAr = writtenAnswerAr,
                checkedRubricIndices = checkedRubricIndices,
                gradingStatus = GradingStatus.RUBRIC_SELF_CHECKED,
                marksEarned = if (isCorrect) question.maxMarks else 0,
                maxMarks = question.maxMarks,
            )
        }
    }

    /**
     * Comprehensive analytics: subject mastery, improvement delta over time,
     * recurring wrong questions/chapters, and a prioritized Smart Study Plan.
     */
    fun analyzeStudentPerformance(
        results: List<QuizResultEntity>,
        attempts: List<QuestionAttemptEntity>,
        subjects: List<SubjectInfo>,
        questionBank: List<QuizQuestion>,
    ): StudentAnalyticsReport {
        val bankById = questionBank.associateBy { it.id }

        val subjectMasteries = subjects.filter { it.code != "OTHER" }.map { subj ->
            val subResults = results.filter { it.subjectCode == subj.code }.sortedBy { it.completedAt }
            val avg = if (subResults.isEmpty()) 0 else subResults.map { it.scorePercent }.average().roundToInt()
            val latest = subResults.lastOrNull()?.scorePercent ?: 0
            val earliest = subResults.firstOrNull()?.scorePercent ?: 0
            val delta = if (subResults.size >= 2) latest - earliest else 0

            val subWrongAttempts = attempts.filter { it.subjectCode == subj.code && !it.isCorrect }
            val weakTopics = subWrongAttempts
                .groupBy { it.topicAr.ifBlank { it.chapterAr } }
                .entries
                .sortedByDescending { it.value.size }
                .take(2)
                .map { "${it.key} (${it.value.size} أخطاء)" }
                .ifEmpty {
                    when {
                        subResults.isEmpty() -> listOf("لم يتم إجراء اختبار بعد")
                        avg < 70 -> listOf("مراجعة المفاهيم الأساسية", "حل اختبارات إضافية")
                        else -> listOf("أداء متقدم — حافظ على المراجعة")
                    }
                }

            val recommendedChapters = subWrongAttempts
                .map { it.chapterAr }
                .distinct()
                .take(2)

            SubjectMastery(
                subjectCode = subj.code,
                subjectNameAr = subj.nameAr,
                quizzesCount = subResults.size,
                averageScorePercent = avg,
                weakTopicsAr = weakTopics,
                latestScorePercent = latest,
                improvementDeltaPercent = delta,
                recommendedChaptersAr = recommendedChapters,
            )
        }

        val overallAvg = if (results.isEmpty()) 0 else results.map { it.scorePercent }.average().roundToInt()
        val sortedAll = results.sortedBy { it.completedAt }
        val overallDelta = if (sortedAll.size >= 2) {
            sortedAll.last().scorePercent - sortedAll.first().scorePercent
        } else 0

        val recurringMistakes = attempts
            .filter { !it.isCorrect }
            .groupBy { it.questionId }
            .entries
            .sortedByDescending { it.value.size }
            .take(6)
            .map { (qid, list) ->
                val sample = list.first()
                val preview = bankById[qid]?.questionTextAr ?: "سؤال (${sample.topicAr})"
                RecurringMistakeItem(
                    questionId = qid,
                    subjectCode = sample.subjectCode,
                    subjectAr = sample.subjectAr,
                    chapterAr = sample.chapterAr,
                    topicAr = sample.topicAr,
                    wrongCount = list.size,
                    questionPreviewAr = preview,
                )
            }

        val pendingReviewCount = attempts.count {
            it.gradingStatus == GradingStatus.PENDING_HUMAN_REVIEW.name
        }

        val weakTopicsSummary = recurringMistakes
            .map { "${it.subjectAr}: ${it.topicAr}" }
            .distinct()
            .take(5)

        val studyPlan = buildSmartStudyPlan(subjectMasteries, recurringMistakes)

        return StudentAnalyticsReport(
            overallAveragePercent = overallAvg,
            overallImprovementDelta = overallDelta,
            totalAutoGradedAttempts = attempts.count { it.gradingStatus == GradingStatus.AUTO_GRADED.name },
            pendingHumanReviewCount = pendingReviewCount,
            subjectMasteries = subjectMasteries,
            recurringMistakes = recurringMistakes,
            weakTopicsSummaryAr = weakTopicsSummary,
            studyPlan = studyPlan,
        )
    }

    private fun buildSmartStudyPlan(
        masteries: List<SubjectMastery>,
        mistakes: List<RecurringMistakeItem>,
    ): List<SmartStudyPlanItem> {
        val dayLabels = listOf("اليوم 1", "اليوم 2", "اليوم 3", "اليوم 4", "اليوم 5")
        val plan = mutableListOf<SmartStudyPlanItem>()

        // Prioritize subjects with recurring mistakes or low scores first
        val prioritySubjects = masteries
            .sortedWith(
                compareBy<SubjectMastery>(
                    { if (it.quizzesCount == 0) 1 else 0 },
                    { it.averageScorePercent },
                )
            )

        prioritySubjects.take(5).forEachIndexed { idx, mastery ->
            val matchingMistake = mistakes.firstOrNull { it.subjectCode == mastery.subjectCode }
            val focusChapter = matchingMistake?.chapterAr
                ?: mastery.recommendedChaptersAr.firstOrNull()
                ?: "الوحدة الأولى — الأساسيات"
            val priority = when {
                matchingMistake != null || (mastery.quizzesCount > 0 && mastery.averageScorePercent < 60) -> "أولوية عالية"
                mastery.quizzesCount == 0 -> "تقييم مبدئي"
                else -> "تثبيت المستوى"
            }
            val action = when {
                matchingMistake != null -> "مراجعة أخطاء: ${matchingMistake.topicAr}"
                mastery.quizzesCount == 0 -> "إجراء اختبار تشخيصي لـ ${mastery.subjectNameAr}"
                else -> "مراجعة سريعة + 10 أسئلة وزارية"
            }
            val rationale = when {
                matchingMistake != null -> "تكرر الخطأ ${matchingMistake.wrongCount} مرة في هذا الموضوع."
                mastery.quizzesCount == 0 -> "لم تسجل اختبارات في هذه المادة حتى الآن."
                mastery.improvementDeltaPercent > 0 -> "أداؤك يتحسن (+${mastery.improvementDeltaPercent}%)؛ واصل التمرين."
                else -> "معدل المادة ${mastery.averageScorePercent}% ويستفيد من تمرين مركز."
            }
            plan.add(
                SmartStudyPlanItem(
                    dayLabelAr = dayLabels.getOrElse(idx) { "اليوم ${idx + 1}" },
                    subjectCode = mastery.subjectCode,
                    subjectAr = mastery.subjectNameAr,
                    focusChapterAr = focusChapter,
                    actionTitleAr = action,
                    rationaleAr = rationale,
                    durationMinutes = if (priority == "أولوية عالية") 40 else 25,
                    priorityLabelAr = priority,
                )
            )
        }
        return plan
    }
}
