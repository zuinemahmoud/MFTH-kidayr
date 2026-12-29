package com.example

import android.speech.SpeechRecognizer
import com.example.online.NetworkUtils
import com.example.voice.SttErrorClassifier
import com.example.voice.SttErrorKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveAndNetworkResilienceTest {

    @Test
    fun shouldForwardAuthHeaderOnlyOnSameOriginHostAndScheme() {
        val hfOrigin = "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/gemma3-1b-it-int4.litertlm"
        val hfSameHost = "https://huggingface.co/api/resolve-cache/gemma3-1b-it-int4.litertlm"
        val signedCdn = "https://us.aws.cdn.hf.co/xet-bridge-us/abc/model.litertlm?Signature=XYZ"
        val downgradeHttp = "http://huggingface.co/file"

        assertTrue(NetworkUtils.shouldForwardAuthHeader(hfOrigin, hfSameHost))
        assertFalse(NetworkUtils.shouldForwardAuthHeader(hfOrigin, signedCdn))
        assertFalse(NetworkUtils.shouldForwardAuthHeader(hfOrigin, downgradeHttp))
        assertFalse(NetworkUtils.shouldForwardAuthHeader(hfOrigin, "not a url"))
    }

    @Test
    fun sttErrorClassifierMapsLiveModeRecoveryCategories() {
        assertEquals(SttErrorKind.SILENCE, SttErrorClassifier.classify(SpeechRecognizer.ERROR_NO_MATCH))
        assertEquals(SttErrorKind.SILENCE, SttErrorClassifier.classify(SpeechRecognizer.ERROR_SPEECH_TIMEOUT))

        assertEquals(SttErrorKind.BUSY_OR_AUDIO, SttErrorClassifier.classify(SpeechRecognizer.ERROR_RECOGNIZER_BUSY))
        assertEquals(SttErrorKind.BUSY_OR_AUDIO, SttErrorClassifier.classify(SpeechRecognizer.ERROR_AUDIO))
        assertEquals(SttErrorKind.BUSY_OR_AUDIO, SttErrorClassifier.classify(SpeechRecognizer.ERROR_CLIENT))

        assertEquals(SttErrorKind.NETWORK, SttErrorClassifier.classify(SpeechRecognizer.ERROR_NETWORK))
        assertEquals(SttErrorKind.NETWORK, SttErrorClassifier.classify(SpeechRecognizer.ERROR_NETWORK_TIMEOUT))
        assertEquals(SttErrorKind.NETWORK, SttErrorClassifier.classify(SpeechRecognizer.ERROR_SERVER))

        assertEquals(SttErrorKind.LANGUAGE_MISSING, SttErrorClassifier.classify(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED))
        assertEquals(SttErrorKind.LANGUAGE_MISSING, SttErrorClassifier.classify(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE))

        assertEquals(SttErrorKind.PERMISSION, SttErrorClassifier.classify(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))
    }
}
