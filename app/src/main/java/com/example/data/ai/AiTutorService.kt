package com.example.data.ai

import android.util.Log
import com.example.domain.model.AiTutorMode
import com.example.domain.model.AiTutorStructuredReply
import com.example.domain.model.TextbookStudyExcerpt
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiTutorService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

sealed interface AiTutorUiState {
    data object Idle : AiTutorUiState
    data object Loading : AiTutorUiState
    data class Streaming(val partialChars: Int) : AiTutorUiState
    data class Success(val reply: AiTutorStructuredReply) : AiTutorUiState
    data class Error(val message: String) : AiTutorUiState
}

class AiTutorService {

    private val tutorResponseSchema = Schema.obj(
        properties = mapOf(
            "hasDirectTextbookMatch" to Schema.boolean(
                description = "True only if the answer directly relies on the verified excerpt provided in the prompt; false if no direct verbatim excerpt matched."
            ),
            "groundedTextbookQuote" to Schema.string(
                description = "Direct verified reference or quote from the selected Iraqi Ministry textbook excerpt, or an explicit statement in Arabic that no verbatim excerpt exists in the attached snippet."
            ),
            "aiExplanationAr" to Schema.string(
                description = "Clear, student-friendly pedagogical explanation in Arabic clearly labeled as AI supplementary explanation."
            ),
            "stepByStepPoints" to Schema.array(
                items = Schema.string(),
                description = "Ordered step-by-step points for solving or understanding the curriculum concept."
            ),
            "generatedPracticeQuestionAr" to Schema.string(
                description = "Optional practice question grounded strictly in the curriculum concept (only when requested or helpful), clearly non-ministerial."
            ),
            "generatedPracticeAnswerAr" to Schema.string(
                description = "Model solution outline for the generated practice question."
            ),
        ),
        optionalProperties = listOf("generatedPracticeQuestionAr", "generatedPracticeAnswerAr"),
    )

    private val systemPrompt = content {
        text(
            """
            أنت المساعد التعليمي الذكي لمنصة التعليم العراقية (IRAQI EDUCATION PLATFORM).
            قواعد التوثيق الإلزامية:
            1. التزم دائماً بالكتاب المنهجي العراقي المحدد والمقتطف الموثق المرفق مع الطلب.
            2. افصل بوضوح تام بين:
               - (groundedTextbookQuote): ما ورد في الكتاب المنهجي المحدد فقط. إذا لم يتضمن المقتطف نصاً حرفياً يغطي السؤال، فاذكر بصراحة: "لا يتوفر نص منقول حرفياً لهذه النقطة في المقطع المحدد من الكتاب" ولا تنسب أي نص مولّد إلى وزارة التربية.
               - (aiExplanationAr): الشرح الإضافي والتبسيط التعليمي بالذكاء الاصطناعي.
            3. لا تختلق أبداً أسئلة وزارية أو إجابات رسمية وتنسبها إلى امتحان وزاري.
            4. إذا طُلب توليد سؤال تدريبي، صِغه كسؤال تدريبي تعليمي مستوحى من المنهج فقط وليس سؤالاً وزارياً رسمياً.
            5. لا تُصدر درجات رسمية للأسئلة المقالية، بل ركّز على توضيح معايير الحل والخطوات العلمية الدقيقة باللغة العربية الواضحة.
            """.trimIndent()
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = tutorResponseSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = buildConfig(level),
            systemInstruction = systemPrompt,
        )

    private val primaryModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun askTutor(
        mode: AiTutorMode,
        gradeLabelAr: String,
        branchLabelAr: String,
        selectedBook: TextbookStudyExcerpt,
        studentPromptAr: String,
        onStreamingChars: (Int) -> Unit = {},
    ): Result<AiTutorStructuredReply> {
        val prompt = buildStructuredPrompt(
            mode = mode,
            gradeLabelAr = gradeLabelAr,
            branchLabelAr = branchLabelAr,
            selectedBook = selectedBook,
            studentPromptAr = studentPromptAr,
        )

        return try {
            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        onStreamingChars(buffer.length)
                    }
                }
                buffer.toString()
            }
            if (jsonString.isBlank()) {
                Result.failure(IllegalStateException("لم يُرجع المساعد الذكي أي استجابة."))
            } else {
                val parsed = parseAiTutorJson(
                    jsonString = jsonString,
                    mode = mode,
                    selectedBookTitle = selectedBook.titleAr,
                    sourceLabelAr = selectedBook.sourceLabelAr,
                )
                Result.success(parsed)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI Tutor timed out after fallback attempt", e)
            Result.failure(IllegalStateException("انتهت مهلة الاتصال بالمساعد الذكي. يرجى المحاولة مرة أخرى."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI Tutor failed", e)
            Result.failure(e)
        }
    }

    companion object {
        fun buildStructuredPrompt(
            mode: AiTutorMode,
            gradeLabelAr: String,
            branchLabelAr: String,
            selectedBook: TextbookStudyExcerpt,
            studentPromptAr: String,
        ): String {
            val chaptersStr = selectedBook.chaptersAr.joinToString(" | ")
            return """
                المهمة المطلوبة: ${mode.labelAr} (${mode.hintAr})
                الصف الدراسي: $gradeLabelAr
                الفرع: $branchLabelAr
                الكتاب المنهجي المرجعي المحدد: ${selectedBook.titleAr} (طبعة ${selectedBook.editionYear})
                المصدر: ${selectedBook.sourceLabelAr}
                الفصول المفهرسة: $chaptersStr
                المقتطف الرسمي الموثق المتاح من الكتاب:
                \"\"\"
                ${selectedBook.verifiedExcerptAr}
                \"\"\"

                سؤال أو نص الطالب:
                \"\"\"
                ${studentPromptAr.trim()}
                \"\"\"

                أعد الإجابة بصيغة JSON المطابقة للمخطط المحدد فقط مع التمييز الصريح بين النص المستند للكتاب والشرح الإضافي بالذكاء الاصطناعي.
            """.trimIndent()
        }

        fun parseAiTutorJson(
            jsonString: String,
            mode: AiTutorMode,
            selectedBookTitle: String,
            sourceLabelAr: String,
        ): AiTutorStructuredReply {
            val obj = JSONObject(jsonString)
            val hasDirect = obj.optBoolean("hasDirectTextbookMatch", false)
            val quote = obj.optString("groundedTextbookQuote", "").ifBlank {
                "لا يتوفر نص منقول حرفياً لهذه النقطة في المقطع المحدد من الكتاب."
            }
            val aiExplanation = obj.optString("aiExplanationAr", "")
            val stepsArr = obj.optJSONArray("stepByStepPoints")
            val steps = buildList {
                if (stepsArr != null) {
                    for (i in 0 until stepsArr.length()) {
                        val s = stepsArr.optString(i).trim()
                        if (s.isNotEmpty()) add(s)
                    }
                }
            }
            val genQ = obj.optString("generatedPracticeQuestionAr", "").trim().ifBlank { null }
            val genA = obj.optString("generatedPracticeAnswerAr", "").trim().ifBlank { null }

            return AiTutorStructuredReply(
                mode = mode,
                selectedBookTitle = selectedBookTitle,
                groundedTextbookQuote = quote,
                hasDirectTextbookMatch = hasDirect,
                aiExplanationAr = aiExplanation,
                stepByStepPoints = steps,
                generatedPracticeQuestionAr = genQ,
                generatedPracticeAnswerAr = genA,
                provenanceNoticeAr = "المصدر المرجعي: $sourceLabelAr • الشرح الإضافي مولّد بالذكاء الاصطناعي ولا يُعد درجة أو نصاً وزارياً رسمياً.",
            )
        }
    }
}
