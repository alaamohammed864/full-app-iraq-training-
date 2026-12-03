package com.example

import com.example.data.ai.AiTutorService
import com.example.data.local.QuestionAttemptEntity
import com.example.data.local.QuizResultEntity
import com.example.data.repository.TextbookStudyExcerpts
import com.example.data.repository.VerifiedCurriculumQuestions
import com.example.domain.engine.IraqiExamEngine
import com.example.domain.model.AiTutorMode
import com.example.domain.model.ExamMode
import com.example.domain.model.GradingStatus
import com.example.domain.model.QuestionType
import com.example.domain.model.QuizFilterCriteria
import com.example.domain.model.SubjectInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IraqiEduEngineUnitTest {

    @Test
    fun `verified bank covers all 12 Iraqi question types and non auto gradable items have rubrics`() {
        val bank = VerifiedCurriculumQuestions.bank
        val presentTypes = bank.map { it.questionType }.toSet()
        assertEquals(
            "All 12 QuestionType entries should be represented in curriculum bank",
            QuestionType.entries.toSet(),
            presentTypes
        )

        val autoTypes = setOf(QuestionType.MCQ, QuestionType.TRUE_FALSE)
        QuestionType.entries.forEach { qt ->
            if (qt in autoTypes) {
                assertTrue("${qt.name} must be auto-gradable", qt.isAutoGradable)
            } else {
                assertFalse("${qt.name} must require rubric / human review", qt.isAutoGradable)
            }
        }

        bank.filter { !it.isAutoGradable }.forEach { q ->
            assertTrue("Question ${q.id} (${q.questionType}) must define gradingRubricSteps", q.gradingRubricSteps.isNotEmpty())
        }
    }

    @Test
    fun `exam engine prevents duplicate questions across all 11 exam modes`() {
        val bank = VerifiedCurriculumQuestions.bank
        // Intentionally duplicate a question in the input pool to verify strict deduplication
        val doubledPool = bank + bank.take(5)
        val wrongIds = setOf(bank.first().id, bank.last().id)
        val savedIds = setOf(bank[1].id, bank[2].id)

        ExamMode.entries.forEach { mode ->
            val criteria = when (mode) {
                ExamMode.BY_SUBJECT -> QuizFilterCriteria(examMode = mode, subjectCode = "PHYSICS", questionCount = 20)
                ExamMode.BY_CHAPTER -> QuizFilterCriteria(examMode = mode, chapterAr = "المتسعات", questionCount = 20)
                ExamMode.BY_TOPIC -> QuizFilterCriteria(examMode = mode, topicAr = "الإدغام", questionCount = 20)
                ExamMode.MINISTERIAL_YEAR -> QuizFilterCriteria(examMode = mode, year = 2025, questionCount = 20)
                ExamMode.MINISTERIAL_ALL_YEARS -> QuizFilterCriteria(examMode = mode, questionCount = 20)
                ExamMode.BY_ROUND -> QuizFilterCriteria(examMode = mode, roundAr = "الدور الأول", questionCount = 20)
                ExamMode.CUSTOM -> QuizFilterCriteria(
                    examMode = mode,
                    stageCode = "PREPARATORY",
                    gradeCode = "G06_PRE",
                    branchCode = "SCIENTIFIC",
                    subjectCode = "MATHEMATICS",
                    curriculumVersion = "2026",
                    questionType = QuestionType.MATH_PROBLEM,
                    questionCount = 10,
                    timeLimitMinutes = 15,
                    shuffleOrder = true,
                )
                ExamMode.MISTAKE_REVIEW -> QuizFilterCriteria(examMode = mode, questionCount = 10)
                ExamMode.SAVED_QUESTIONS -> QuizFilterCriteria(examMode = mode, questionCount = 10)
                else -> QuizFilterCriteria(examMode = mode, gradeCode = "G06_PRE", branchCode = "SCIENTIFIC", questionCount = 15)
            }

            val result = IraqiExamEngine.buildSessionQuestions(
                bank = doubledPool,
                criteria = criteria,
                wrongQuestionIds = wrongIds,
                savedQuestionIds = savedIds,
                randomSeed = 42L,
            )

            assertTrue("Mode ${mode.name} should return at least 1 matching question", result.isNotEmpty())
            assertEquals("Mode ${mode.name} must never contain duplicate question IDs", result.size, result.distinctBy { it.id }.size)

            if (mode == ExamMode.MISTAKE_REVIEW) {
                assertTrue(result.all { it.id in wrongIds })
            }
            if (mode == ExamMode.SAVED_QUESTIONS) {
                assertTrue(result.all { it.id in savedIds })
            }
            if (mode == ExamMode.MINISTERIAL_YEAR) {
                assertTrue(result.all { it.year == 2025 })
            }
            if (mode == ExamMode.CUSTOM) {
                assertTrue(result.all { it.subjectCode == "MATHEMATICS" && it.questionType == QuestionType.MATH_PROBLEM })
            }
        }
    }

    @Test
    fun `auto grading applies to MCQ and TrueFalse while essays and problems enforce rubric and human review`() {
        val bank = VerifiedCurriculumQuestions.bank
        val mcq = bank.first { it.questionType == QuestionType.MCQ }
        val correctIdx = mcq.options.indexOfFirst { it.isCorrect }

        val autoRecord = IraqiExamEngine.gradeAnswer(
            question = mcq,
            selectedOptionIndex = correctIdx,
        )
        assertEquals(GradingStatus.AUTO_GRADED, autoRecord.gradingStatus)
        assertTrue(autoRecord.isCorrect)
        assertEquals(mcq.maxMarks, autoRecord.marksEarned)

        val essayOrMath = bank.first { !it.isAutoGradable && it.gradingRubricSteps.size >= 2 }
        val rubricSelfChecked = IraqiExamEngine.gradeAnswer(
            question = essayOrMath,
            selectedOptionIndex = null,
            writtenAnswerAr = "خطوة أولى: تطبيق القانون الأساسي ثم التعويض العددي.",
            checkedRubricIndices = setOf(0, 1),
            requestHumanReview = false,
        )
        assertEquals(GradingStatus.RUBRIC_SELF_CHECKED, rubricSelfChecked.gradingStatus)
        assertTrue(rubricSelfChecked.marksEarned > 0)

        val humanPending = IraqiExamEngine.gradeAnswer(
            question = essayOrMath,
            selectedOptionIndex = null,
            writtenAnswerAr = "حل الطالب بانتظار المراجعة",
            checkedRubricIndices = setOf(0),
            requestHumanReview = true,
        )
        assertEquals(GradingStatus.PENDING_HUMAN_REVIEW, humanPending.gradingStatus)
        assertFalse("Human-review pending answer must not be marked officially passed", humanPending.isCorrect)
    }

    @Test
    fun `student analytics computes improvement delta recurring mistakes and smart study plan`() {
        val subjects = listOf(
            SubjectInfo("PHYSICS", "الفيزياء", "Physics", "science"),
            SubjectInfo("CHEMISTRY", "الكيمياء", "Chemistry", "science"),
            SubjectInfo("MATHEMATICS", "الرياضيات", "Mathematics", "calculate"),
        )
        val physicsQ = VerifiedCurriculumQuestions.bank.first { it.subjectCode == "PHYSICS" }
        val chemQ = VerifiedCurriculumQuestions.bank.first { it.subjectCode == "CHEMISTRY" }

        val results = listOf(
            QuizResultEntity(
                id = 1,
                titleAr = "فيزياء 1",
                gradeCode = "G06_PRE",
                branchCode = "SCIENTIFIC",
                subjectCode = "PHYSICS",
                subjectAr = "الفيزياء",
                totalQuestions = 5,
                correctCount = 2,
                wrongCount = 3,
                scorePercent = 40,
                pointsEarned = 50,
                completedAt = 1_000L,
            ),
            QuizResultEntity(
                id = 2,
                titleAr = "فيزياء 2",
                gradeCode = "G06_PRE",
                branchCode = "SCIENTIFIC",
                subjectCode = "PHYSICS",
                subjectAr = "الفيزياء",
                totalQuestions = 5,
                correctCount = 4,
                wrongCount = 1,
                scorePercent = 80,
                pointsEarned = 130,
                completedAt = 2_000L,
            ),
        )

        val attempts = listOf(
            QuestionAttemptEntity(
                questionId = physicsQ.id,
                subjectCode = "PHYSICS",
                subjectAr = "الفيزياء",
                chapterAr = physicsQ.chapterAr,
                topicAr = physicsQ.topicAr,
                questionType = physicsQ.questionType.name,
                isCorrect = false,
                gradingStatus = GradingStatus.AUTO_GRADED.name,
                studentWrittenAnswer = "",
                marksEarned = 0,
                maxMarks = 2,
            ),
            QuestionAttemptEntity(
                questionId = physicsQ.id,
                subjectCode = "PHYSICS",
                subjectAr = "الفيزياء",
                chapterAr = physicsQ.chapterAr,
                topicAr = physicsQ.topicAr,
                questionType = physicsQ.questionType.name,
                isCorrect = false,
                gradingStatus = GradingStatus.AUTO_GRADED.name,
                studentWrittenAnswer = "",
                marksEarned = 0,
                maxMarks = 2,
            ),
            QuestionAttemptEntity(
                questionId = chemQ.id,
                subjectCode = "CHEMISTRY",
                subjectAr = "الكيمياء",
                chapterAr = chemQ.chapterAr,
                topicAr = chemQ.topicAr,
                questionType = chemQ.questionType.name,
                isCorrect = false,
                gradingStatus = GradingStatus.PENDING_HUMAN_REVIEW.name,
                studentWrittenAnswer = "حساب دلتا H",
                marksEarned = 2,
                maxMarks = 4,
            ),
        )

        val report = IraqiExamEngine.analyzeStudentPerformance(
            results = results,
            attempts = attempts,
            subjects = subjects,
            questionBank = VerifiedCurriculumQuestions.bank,
        )

        assertEquals(60, report.overallAveragePercent)
        assertEquals(40, report.overallImprovementDelta)
        assertEquals(1, report.pendingHumanReviewCount)
        assertEquals(2, report.recurringMistakes.first().wrongCount)
        assertEquals(physicsQ.id, report.recurringMistakes.first().questionId)
        assertTrue(report.studyPlan.isNotEmpty())
        val physicsMastery = report.subjectMasteries.first { it.subjectCode == "PHYSICS" }
        assertEquals(40, physicsMastery.improvementDeltaPercent)
    }

    @Test
    fun `ai tutor prompt enforces selected textbook grounding and provenance notice`() {
        val excerpt = TextbookStudyExcerpts.forBookOrSubject("G06_PRE", "PHYSICS", emptyList())
        val prompt = AiTutorService.buildStructuredPrompt(
            mode = AiTutorMode.STEP_BY_STEP_SOLUTION,
            gradeLabelAr = "السادس الإعدادي",
            branchLabelAr = "العلمي",
            selectedBook = excerpt,
            studentPromptAr = "اشرح تأثير إدخال العازل على سعة المتسعة.",
        )

        assertTrue(prompt.contains(excerpt.titleAr))
        assertTrue(prompt.contains(excerpt.verifiedExcerptAr))
        assertTrue(prompt.contains("التمييز الصريح بين النص المستند للكتاب والشرح الإضافي بالذكاء الاصطناعي"))
    }
}
