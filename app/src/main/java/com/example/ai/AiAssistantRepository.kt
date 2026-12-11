package com.example.ai

import android.util.Log
import com.example.data.local.AiLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "AiAssistantRepo"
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

data class AiTurnMessage(
    val id: String,
    val role: String, // "user" or "model"
    val text: String,
    val suggestedCommands: List<CommandSafetyReport> = emptyList(),
    val isError: Boolean = false
)

sealed class AiStreamEvent {
    data object Loading : AiStreamEvent()
    data class Streaming(val partialText: String) : AiStreamEvent()
    data class Completed(val fullText: String, val commands: List<CommandSafetyReport>) : AiStreamEvent()
    data class Error(val message: String) : AiStreamEvent()
}

class AiAssistantRepository {

    private fun buildSystemInstruction(language: AiLanguage): Content {
        val langGuide = when (language) {
            AiLanguage.ENGLISH -> "Respond clearly in English."
            AiLanguage.BENGALI -> "Respond clearly in Bengali (বাংলা), keeping shell commands in standard ASCII bash syntax."
            AiLanguage.BILINGUAL -> "Respond in the same language as the user (English or Bengali / বাংলা). Keep all shell commands in standard ASCII bash syntax."
        }
        return content {
            text(
                """
                You are Dristy Terminal AI, a senior Linux systems engineer, DevOps architect, and SSH assistant.
                Capabilities:
                - Convert natural language goals into accurate Linux/macOS/Ubuntu/Debian/RHEL shell commands.
                - Explain shell commands flag-by-flag.
                - Diagnose terminal errors, Nginx/Apache configs, Docker containers, systemd services, and server logs.
                - $langGuide
                Rules:
                - Put executable commands inside ```bash fenced code blocks so the user can review and confirm before running.
                - Never ask the user for SSH passwords or private keys.
                - Explicitly warn when a command modifies system state, restarts services, or deletes files.
                """.trimIndent()
            )
        }
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        language: AiLanguage
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = buildSystemInstruction(language),
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
    )

    private val primaryEnglish by lazy { createModel("gemini-4-hydrogen", ThinkingLevel.LOW, AiLanguage.ENGLISH) }
    private val fallbackEnglish by lazy { createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, AiLanguage.ENGLISH) }

    private val primaryBengali by lazy { createModel("gemini-4-hydrogen", ThinkingLevel.LOW, AiLanguage.BENGALI) }
    private val fallbackBengali by lazy { createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, AiLanguage.BENGALI) }

    private val primaryBilingual by lazy { createModel("gemini-4-hydrogen", ThinkingLevel.LOW, AiLanguage.BILINGUAL) }
    private val fallbackBilingual by lazy { createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, AiLanguage.BILINGUAL) }

    private fun modelsFor(language: AiLanguage): Pair<GenerativeModel, GenerativeModel> = when (language) {
        AiLanguage.ENGLISH -> primaryEnglish to fallbackEnglish
        AiLanguage.BENGALI -> primaryBengali to fallbackBengali
        AiLanguage.BILINGUAL -> primaryBilingual to fallbackBilingual
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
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

    fun sendPromptStream(
        userPrompt: String,
        history: List<AiTurnMessage>,
        language: AiLanguage,
        serverContextSummary: String? = null
    ): Flow<AiStreamEvent> = flow {
        emit(AiStreamEvent.Loading)
        val redactedPrompt = DangerCommandAnalyzer.redactSensitiveMaterial(userPrompt)
        val contextPrefix = serverContextSummary?.takeIf { it.isNotBlank() }?.let {
            "Active server context (metadata only, no secrets): ${DangerCommandAnalyzer.redactSensitiveMaterial(it)}\n\n"
        }.orEmpty()
        val finalPrompt = contextPrefix + redactedPrompt

        val chatHistory = history
            .filter { !it.isError && it.text.isNotBlank() }
            .takeLast(12)
            .map { turn ->
                content(turn.role) {
                    text(DangerCommandAnalyzer.redactSensitiveMaterial(turn.text))
                }
            }

        val (primary, fallback) = modelsFor(language)

        suspend fun streamFrom(model: GenerativeModel): String {
            val chat = model.startChat(history = chatHistory)
            val accumulated = StringBuilder()
            chat.sendMessageStream(finalPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    emit(AiStreamEvent.Streaming(accumulated.toString()))
                }
            }
            return accumulated.toString()
        }

        try {
            val fullText = try {
                withTimeout(PRIMARY_TIMEOUT_MS) { streamFrom(primary) }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
                withTimeout(FALLBACK_TIMEOUT_MS) { streamFrom(fallback) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) throw e
                Log.w(TAG, "Primary model transient failure; falling back", e)
                withTimeout(FALLBACK_TIMEOUT_MS) { streamFrom(fallback) }
            }

            if (fullText.isBlank()) {
                emit(AiStreamEvent.Error("Gemini returned an empty response. Please try again."))
            } else {
                val commands = DangerCommandAnalyzer.extractCommandsFromMarkdown(fullText)
                emit(AiStreamEvent.Completed(fullText, commands))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI Assistant timed out after fallback", e)
            emit(AiStreamEvent.Error("AI request timed out. Check your connection and try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI Assistant error", e)
            emit(AiStreamEvent.Error(e.localizedMessage ?: "AI request failed."))
        }
    }
}
