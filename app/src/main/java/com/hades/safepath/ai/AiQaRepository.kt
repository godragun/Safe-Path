package com.hades.safepath.ai

import com.hades.safepath.data.dao.AiQaCacheDao
import com.hades.safepath.data.entity.AiQaCacheEntity
import com.hades.safepath.util.NetworkMonitor
import kotlinx.coroutines.flow.Flow
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

sealed class AiQaResult {
    data class Success(
        val question: String,
        val answer: String,
        val topic: String,
        val fromCache: Boolean
    ) : AiQaResult()

    data class Error(val message: String) : AiQaResult()
}

@Singleton
class AiQaRepository @Inject constructor(
    private val geminiQaService: GeminiQaService,
    private val cacheDao: AiQaCacheDao,
    private val networkMonitor: NetworkMonitor
) {

    fun observeHistory(): Flow<List<AiQaCacheEntity>> = cacheDao.observeRecent(40)

    val suggestedQuestions: List<String> = listOf(
        "What should I do if flood water is rising near my house?",
        "How do I prepare a go-bag for a family with kids?",
        "What are the first steps after a landslide warning?",
        "Where should I go during a tsunami alert in Sri Lanka?",
        "How can I purify drinking water after a disaster?"
    )

    suspend fun ask(question: String, disasterHint: String? = null): AiQaResult {
        val trimmed = question.trim()
        if (trimmed.length < 3) {
            return AiQaResult.Error("Ask a short emergency question.")
        }

        val key = normalizeKey(trimmed)
        cacheDao.getByKey(key)?.let { cached ->
            return AiQaResult.Success(
                question = cached.question,
                answer = cached.answer,
                topic = cached.topic,
                fromCache = true
            )
        }

        if (!networkMonitor.isOnline()) {
            return AiQaResult.Error(
                "You're offline and this question isn't cached yet. Try a suggested question you've asked before, or reconnect once to save answers for offline use."
            )
        }

        return geminiQaService.ask(trimmed, disasterHint).fold(
            onSuccess = { qa ->
                cacheDao.upsert(
                    AiQaCacheEntity(
                        questionKey = key,
                        question = trimmed,
                        answer = qa.answer,
                        topic = qa.topic,
                        fromNetwork = true
                    )
                )
                cacheDao.deleteOlderThan(System.currentTimeMillis() - CACHE_TTL_MS)
                AiQaResult.Success(
                    question = trimmed,
                    answer = qa.answer,
                    topic = qa.topic,
                    fromCache = false
                )
            },
            onFailure = { e ->
                AiQaResult.Error(e.message ?: "AI could not answer right now.")
            }
        )
    }

    private fun normalizeKey(question: String): String {
        val normalized = question.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    companion object {
        private const val CACHE_TTL_MS = 30L * 24L * 60L * 60L * 1000L // 30 days
    }
}
