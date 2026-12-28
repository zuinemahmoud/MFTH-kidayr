package com.example

import com.example.data.MemoSettings
import com.example.online.OnlineAiClient
import com.example.online.OnlineProviderConfig
import com.example.online.ProviderType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class OnlineProviderConfigTest {

    @Test
    fun onlineModeIsDisabledByDefault() {
        val settings = MemoSettings()
        assertFalse(settings.onlineModeEnabled)
        assertFalse(settings.onlineTtsEnabled)
        assertFalse(settings.onlineSttEnabled)
    }

    @Test
    fun masksApiKeysSafely() {
        val cfg = OnlineProviderConfig(
            name = "Test",
            type = ProviderType.GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            modelName = "custom-model",
            apiKey = "secret-key-1234",
        )
        assertEquals("••••1234", cfg.maskedKey())
    }

    @Test
    fun cascadeReturnsNullWhenNoEnabledProviders() = runTest {
        val disabled = OnlineProviderConfig(
            name = "Off",
            type = ProviderType.OPENAI_COMPATIBLE,
            baseUrl = "https://api.example.com/v1",
            modelName = "my-model",
            apiKey = "abc123456",
            enabled = false,
        )
        val result = OnlineAiClient.chatWithCascade(listOf(disabled), "sys", "bonjour")
        assertNull(result.success)
    }
}
