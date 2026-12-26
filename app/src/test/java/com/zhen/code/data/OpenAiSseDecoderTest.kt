package com.zhen.code.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiSseDecoderTest {
    @Test
    fun `retry policy honors Retry-After and stops after the third attempt`() {
        assertEquals(12_000L, RetryPolicy.retryDelayMillis(429, 12, 1))
        assertEquals(null, RetryPolicy.retryDelayMillis(429, 12, 3))
        assertEquals(null, RetryPolicy.retryDelayMillis(401, null, 1))
    }
    @Test
    fun `decodes text and provider reasoning fields`() {
        val event = OpenAiSseDecoder.decode(
            """{"choices":[{"delta":{"reasoning_content":"checking","content":"hello"}}]}""",
        )

        assertEquals(
            listOf(StreamChunk.Reasoning("checking"), StreamChunk.Text("hello")),
            event.chunks,
        )
    }

    @Test
    fun `recognizes the end sentinel`() {
        assertTrue(OpenAiSseDecoder.decode("[DONE]").finished)
    }

    @Test
    fun `reports malformed event json explicitly`() {
        try {
            OpenAiSseDecoder.decode("{invalid")
            throw AssertionError("Malformed JSON should fail.")
        } catch (error: ProviderException) {
            assertEquals(ProviderErrorKind.MALFORMED_RESPONSE, error.kind)
        }
    }

    @Test
    fun `classifies streamed authentication and quota errors`() {
        assertStreamErrorKind("""{"error":{"message":"Invalid API key"}}""", ProviderErrorKind.AUTHENTICATION)
        assertStreamErrorKind(
            """{"error":{"message":"insufficient_quota","code":"billing_hard_limit"}}""",
            ProviderErrorKind.QUOTA,
        )
    }

    private fun assertStreamErrorKind(payload: String, expected: ProviderErrorKind) {
        try {
            OpenAiSseDecoder.decode(payload)
            throw AssertionError("A provider error event should fail.")
        } catch (error: ProviderException) {
            assertEquals(expected, error.kind)
        }
    }
}
