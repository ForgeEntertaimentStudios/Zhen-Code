package com.zhen.code.data

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.produceIn
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Interceptor

class OpenAiCompatibleProvider {
    private val httpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.SECONDS)
        .build()

    private class TransientRetryInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            var response = chain.proceed(chain.request())
            var attempt = 1
            while (true) {
                val retryAfter = response.header("Retry-After")?.toLongOrNull()
                val delayMillis = RetryPolicy.retryDelayMillis(response.code, retryAfter, attempt)
                if (delayMillis == null) return response
                response.close()
                Thread.sleep(delayMillis)
                response = chain.proceed(chain.request())
                attempt++
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun stream(
        config: ProviderConfig,
        apiKey: String,
        turns: List<ChatTurn>,
    ): Flow<StreamChunk> = flow {
        val responseEvents = callbackFlow {
            val url = buildChatUrl(config.endpoint)
            if (config.model.isBlank()) {
                close(ProviderException(ProviderErrorKind.INVALID_CONFIGURATION, "Selecciona un modelo."))
                return@callbackFlow
            }

            val requestJson = buildJsonObject {
                put("model", config.model)
                put("stream", true)
                putJsonArray("messages") {
                    turns.forEach { turn ->
                        add(buildJsonObject {
                            put("role", turn.role)
                            put("content", turn.content)
                        })
                    }
                }
            }
                val client = httpClient.newBuilder()
                .connectTimeout(config.connectTimeoutSeconds.coerceAtLeast(1).toLong(), TimeUnit.SECONDS)
                .callTimeout(config.generationTimeoutSeconds.coerceAtLeast(0).toLong(), TimeUnit.SECONDS)
                    .addInterceptor(TransientRetryInterceptor())
                .build()
            val requestBuilder = Request.Builder()
                .url(url)
                .header("Accept", "text/event-stream")
                .post(requestJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            if (apiKey.isNotBlank()) requestBuilder.header("Authorization", "Bearer $apiKey")
            val request = requestBuilder.build()
            val call = client.newCall(request)

            call.enqueue(object : Callback {
                override fun onFailure(call: Call, error: IOException) {
                    close(classifyTransportError(error))
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        if (!response.isSuccessful) {
                            close(classifyHttpError(response.code, response.body?.string().orEmpty()))
                            return
                        }
                        val source = response.body?.source()
                        if (source == null) {
                            close(ProviderException(ProviderErrorKind.MALFORMED_RESPONSE, "El proveedor devolvió una respuesta vacía."))
                            return
                        }

                        try {
                            var eventData = StringBuilder()
                            var receivedDone = false
                            while (!source.exhausted()) {
                                val line = source.readUtf8Line() ?: break
                                if (line.isEmpty()) {
                                    if (eventData.isNotEmpty()) {
                                        val event = OpenAiSseDecoder.decode(eventData.toString())
                                        event.chunks.forEach { chunk -> trySendBlocking(chunk).getOrThrow() }
                                        if (event.finished) {
                                            receivedDone = true
                                            break
                                        }
                                        eventData = StringBuilder()
                                    }
                                } else if (line.startsWith(":")) {
                                    trySendBlocking(StreamChunk.Heartbeat).getOrThrow()
                                } else if (line.startsWith("data:")) {
                                    if (eventData.isNotEmpty()) eventData.append('\n')
                                    eventData.append(line.substringAfter("data:").trimStart())
                                }
                            }
                            if (!receivedDone) {
                                close(
                                    ProviderException(
                                        ProviderErrorKind.STREAM_INTERRUPTED,
                                        "El stream terminó antes del evento [DONE]. La respuesta parcial se conservó.",
                                    ),
                                )
                            } else {
                                close()
                            }
                        } catch (error: Exception) {
                            close(
                                if (error is ProviderException) error
                                else classifyTransportError(error as? IOException ?: IOException(error)),
                            )
                        }
                    }
                }
            })
            awaitClose { call.cancel() }
        }

        coroutineScope {
            val events = responseEvents.produceIn(this)
            var waitingForInitialResponse = true
            try {
                while (true) {
                    val timeoutSeconds = if (waitingForInitialResponse) {
                        config.initialResponseTimeoutSeconds
                    } else {
                        config.streamIdleTimeoutSeconds
                    }.coerceAtLeast(0)
                    val result = if (timeoutSeconds == 0) {
                        events.receiveCatching()
                    } else {
                        withTimeoutOrNull(timeoutSeconds * 1_000L) {
                            events.receiveCatching()
                        } ?: throw ProviderException(
                            ProviderErrorKind.TIMEOUT,
                            if (waitingForInitialResponse) {
                                "El proveedor no inició la respuesta dentro del tiempo configurado."
                            } else {
                                "El stream quedó inactivo durante el tiempo configurado. El texto recibido se conserva."
                            },
                        )
                    }
                    val chunk = result.getOrNull()
                    if (chunk == null) {
                        result.exceptionOrNull()?.let { throw it }
                        break
                    }
                    emit(chunk)
                    waitingForInitialResponse = false
                }
            } finally {
                events.cancel()
            }
        }
    }

    private fun buildChatUrl(endpoint: String): String {
        val clean = endpoint.trim().trimEnd('/')
        val uri = runCatching { java.net.URI(clean) }.getOrNull()
            ?: throw ProviderException(ProviderErrorKind.INVALID_CONFIGURATION, "La URL del proveedor no es válida.")
        if (
            uri.scheme != "https" ||
            uri.host.isNullOrBlank() ||
            uri.userInfo != null ||
            uri.rawQuery != null ||
            uri.rawFragment != null
        ) {
            throw ProviderException(
                ProviderErrorKind.INVALID_CONFIGURATION,
                "El endpoint debe usar HTTPS, incluir un host y no contener credenciales, consultas ni fragmentos en la URL.",
            )
        }
        return if (clean.endsWith("/chat/completions")) clean else "$clean/chat/completions"
    }

    private fun classifyHttpError(status: Int, body: String): ProviderException {
        val description = if (body.isBlank()) null else runCatching {
            val root = Json.parseToJsonElement(body) as? kotlinx.serialization.json.JsonObject
            val error = root?.get("error") as? kotlinx.serialization.json.JsonObject
            (error?.get("message") as? kotlinx.serialization.json.JsonPrimitive)?.content
        }.getOrNull()?.take(500)
        val kind = when {
            status == 401 || status == 403 -> ProviderErrorKind.AUTHENTICATION
            status == 404 -> ProviderErrorKind.MODEL_NOT_FOUND
            status == 429 -> OpenAiSseDecoder.classifyProviderError(description ?: "rate limit")
            status >= 500 -> ProviderErrorKind.SERVICE_UNAVAILABLE
            else -> ProviderErrorKind.MALFORMED_RESPONSE
        }
        val fallback = when (kind) {
            ProviderErrorKind.AUTHENTICATION -> "El proveedor rechazó las credenciales."
            ProviderErrorKind.MODEL_NOT_FOUND -> "El endpoint o el modelo no existe."
            ProviderErrorKind.RATE_LIMIT -> "El proveedor limitó las solicitudes. Inténtalo más tarde."
            ProviderErrorKind.QUOTA -> "El proveedor indica que se agotó la cuota."
            ProviderErrorKind.SERVICE_UNAVAILABLE -> "El proveedor no está disponible temporalmente (HTTP $status)."
            else -> "El proveedor rechazó la solicitud (HTTP $status)."
        }
        return ProviderException(kind, description?.takeIf(String::isNotBlank) ?: fallback)
    }

    private fun classifyTransportError(error: IOException): ProviderException {
        val kind = when (error) {
            is UnknownHostException -> ProviderErrorKind.DNS
            is SocketTimeoutException -> ProviderErrorKind.TIMEOUT
            is ConnectException -> ProviderErrorKind.CONNECTION
            else -> ProviderErrorKind.STREAM_INTERRUPTED
        }
        val message = when (kind) {
            ProviderErrorKind.DNS -> "No se pudo resolver el host del proveedor. Comprueba tu conexión o la URL."
            ProviderErrorKind.TIMEOUT -> "La conexión agotó el tiempo configurado. El contenido recibido se conserva."
            ProviderErrorKind.CONNECTION -> "No se pudo conectar con el proveedor."
            else -> "El stream se interrumpió: ${error.message ?: "error de red"}. El contenido recibido se conserva."
        }
        return ProviderException(kind, message, error)
    }
}
