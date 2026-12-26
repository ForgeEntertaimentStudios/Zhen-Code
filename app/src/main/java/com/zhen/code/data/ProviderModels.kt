package com.zhen.code.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.random.Random

data class ProviderConfig(
    val endpoint: String = "https://api.openai.com/v1",
    val model: String = "gpt-4o-mini",
    val connectTimeoutSeconds: Int = 20,
    val initialResponseTimeoutSeconds: Int = 120,
    val streamIdleTimeoutSeconds: Int = 0,
    val generationTimeoutSeconds: Int = 0,
)

data class ChatTurn(val role: String, val content: String)

sealed interface StreamChunk {
    data class Text(val value: String) : StreamChunk
    data class Reasoning(val value: String) : StreamChunk
    data object Heartbeat : StreamChunk
}

enum class ProviderErrorKind {
    CONNECTION,
    DNS,
    AUTHENTICATION,
    RATE_LIMIT,
    QUOTA,
    MODEL_NOT_FOUND,
    SERVICE_UNAVAILABLE,
    TIMEOUT,
    MALFORMED_RESPONSE,
    STREAM_INTERRUPTED,
    INVALID_CONFIGURATION,
}

class ProviderException(
    val kind: ProviderErrorKind,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

data class DecodedEvent(
    val chunks: List<StreamChunk> = emptyList(),
    val finished: Boolean = false,
)

object RetryPolicy {
    fun retryDelayMillis(status: Int, retryAfterSeconds: Long?, attempt: Int): Long? {
        if (status !in setOf(429, 500, 502, 503, 504) || attempt >= 3) return null
        return retryAfterSeconds?.coerceIn(1L, 300L)?.times(1_000L)
            ?: (500L * attempt + Random.nextLong(0L, 750L))
    }
}

object OpenAiSseDecoder {
    private val json = Json { ignoreUnknownKeys = true }

    fun decode(data: String): DecodedEvent {
        if (data == "[DONE]") return DecodedEvent(finished = true)

        try {
            val root = json.parseToJsonElement(data).jsonObject
            root["error"]?.let { error ->
                val providerError = error as? JsonObject
                val message = providerError?.get("message")?.jsonPrimitive?.contentOrNull
                    ?: "El proveedor devolvió un error durante el stream."
                val code = providerError?.get("code")?.jsonPrimitive?.contentOrNull
                    ?: providerError?.get("type")?.jsonPrimitive?.contentOrNull
                throw ProviderException(
                    classifyProviderError(message, code),
                    message,
                )
            }
            val choices = root["choices"] as? JsonArray ?: return DecodedEvent()
            val delta = choices.firstOrNull()
                ?.jsonObject?.get("delta")?.jsonObject ?: return DecodedEvent()
            val chunks = buildList {
                (delta["reasoning_content"] ?: delta["reasoning"])?.asText()?.takeIf(String::isNotEmpty)?.let {
                    add(StreamChunk.Reasoning(it))
                }
                delta["content"]?.asText()?.takeIf(String::isNotEmpty)?.let {
                    add(StreamChunk.Text(it))
                }
            }

            return DecodedEvent(chunks = chunks)
        } catch (error: ProviderException) {
            throw error
        } catch (error: Exception) {
            throw ProviderException(
                ProviderErrorKind.MALFORMED_RESPONSE,
                "La respuesta del proveedor no contiene un evento JSON válido.",
                error,
            )
        }
    }

    internal fun classifyProviderError(message: String, code: String? = null): ProviderErrorKind {
        val diagnostic = "${code.orEmpty()} $message".lowercase()
        return when {
            listOf("quota", "billing", "credit balance").any { it in diagnostic } -> ProviderErrorKind.QUOTA
            listOf("rate limit", "rate_limit", "too many requests").any { it in diagnostic } ->
                ProviderErrorKind.RATE_LIMIT
            listOf("invalid api key", "invalid_api_key", "incorrect api key", "unauthorized", "authentication").any {
                it in diagnostic
            } -> ProviderErrorKind.AUTHENTICATION
            listOf("model_not_found", "model not found", "unknown model").any { it in diagnostic } ->
                ProviderErrorKind.MODEL_NOT_FOUND
            else -> ProviderErrorKind.SERVICE_UNAVAILABLE
        }
    }

    private fun kotlinx.serialization.json.JsonElement.asText(): String? {
        val primitive = this as? kotlinx.serialization.json.JsonPrimitive
        if (primitive != null) return primitive.contentOrNull
        val parts = (this as? JsonArray)?.mapNotNull { item ->
            (item as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull
        }
        return parts?.joinToString("")
    }
}
