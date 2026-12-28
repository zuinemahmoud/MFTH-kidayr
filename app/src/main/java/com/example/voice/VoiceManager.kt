package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.ModelDownloadListener
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

enum class OfflinePackStatus {
    CHECKING,
    READY,
    MISSING_CAN_DOWNLOAD,
    UNAVAILABLE_ON_DEVICE,
    DOWNLOADING,
    UNKNOWN_LEGACY_API,
}

data class VoiceUiState(
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val partialTranscript: String = "",
    val rmsDb: Float = 0f,
    val onDeviceSttAvailable: Boolean = false,
    val frenchPackStatus: OfflinePackStatus = OfflinePackStatus.CHECKING,
    val downloadProgress: Int? = null,
    val ttsReady: Boolean = false,
    val offlineTtsAvailable: Boolean = false,
    val activeVoiceName: String = "",
    val statusMessage: String? = null,
)

class VoiceManager(
    private val context: Context,
    private val onFinalTranscript: (String) -> Unit,
) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsEnabled: Boolean = true
    private var speechRate: Float = 1.0f
    private var currentLang: String = "fr"
    @Volatile private var activeUtterances: Int = 0
    var onSpeakingFinished: (() -> Unit)? = null

    private val _uiState = MutableStateFlow(VoiceUiState())
    val uiState: StateFlow<VoiceUiState> = _uiState.asStateFlow()

    init {
        checkOnDeviceSpeechSupport(currentLang)
        initTts(currentLang)
    }

    fun setLanguage(lang: String) {
        currentLang = if (lang.lowercase().startsWith("ar")) "ar" else "fr"
        checkOnDeviceSpeechSupport(currentLang)
        initTts(currentLang)
    }

    fun updateTtsSettings(enabled: Boolean, rate: Float) {
        ttsEnabled = enabled
        speechRate = rate.coerceIn(0.6f, 1.5f)
        textToSpeech?.setSpeechRate(speechRate)
        if (!enabled && _uiState.value.isSpeaking) {
            stopSpeaking()
        }
    }

    fun checkOnDeviceSpeechSupport(lang: String = currentLang) {
        val langCode = if (lang.lowercase().startsWith("ar")) "ar" else "fr"
        val localeStr = if (langCode == "ar") "ar-SA" else "fr-FR"
        val available = SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        if (!available) {
            _uiState.update {
                it.copy(
                    onDeviceSttAvailable = false,
                    frenchPackStatus = OfflinePackStatus.UNAVAILABLE_ON_DEVICE,
                    statusMessage = "La reconnaissance vocale hors ligne Android n’est pas disponible sur cet appareil.",
                )
            }
            return
        }

        _uiState.update { it.copy(onDeviceSttAvailable = true) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val checker = SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeStr)
                }
                checker.checkRecognitionSupport(
                    intent,
                    executor,
                    object : RecognitionSupportCallback {
                        override fun onSupportResult(recognitionSupport: RecognitionSupport) {
                            val installed = recognitionSupport.installedOnDeviceLanguages
                            val supported = recognitionSupport.supportedOnDeviceLanguages
                            val pending = recognitionSupport.pendingOnDeviceLanguages
                            val hasLangInstalled = installed.any { it.startsWith(langCode, ignoreCase = true) }
                            val canDownloadLang = supported.any { it.startsWith(langCode, ignoreCase = true) }
                            val isPending = pending.any { it.startsWith(langCode, ignoreCase = true) }

                            val status = when {
                                hasLangInstalled -> OfflinePackStatus.READY
                                isPending -> OfflinePackStatus.DOWNLOADING
                                canDownloadLang -> OfflinePackStatus.MISSING_CAN_DOWNLOAD
                                else -> OfflinePackStatus.UNAVAILABLE_ON_DEVICE
                            }
                            _uiState.update {
                                it.copy(
                                    frenchPackStatus = status,
                                    statusMessage = when (status) {
                                        OfflinePackStatus.READY -> null
                                        OfflinePackStatus.DOWNLOADING -> "Téléchargement du pack vocal hors ligne en cours…"
                                        OfflinePackStatus.MISSING_CAN_DOWNLOAD -> "Pack vocal hors ligne non installé. Tu peux le télécharger depuis les réglages."
                                        else -> "Aucun pack hors ligne détecté par Android pour $langCode."
                                    },
                                )
                            }
                            checker.destroy()
                        }

                        override fun onError(error: Int) {
                            _uiState.update {
                                it.copy(
                                    frenchPackStatus = OfflinePackStatus.UNKNOWN_LEGACY_API,
                                    statusMessage = "Impossible de vérifier le pack vocal (code $error).",
                                )
                            }
                            checker.destroy()
                        }
                    },
                )
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        frenchPackStatus = OfflinePackStatus.UNKNOWN_LEGACY_API,
                        statusMessage = "Vérification du pack vocal impossible : ${e.localizedMessage}",
                    )
                }
            }
        } else {
            _uiState.update {
                it.copy(
                    frenchPackStatus = OfflinePackStatus.UNKNOWN_LEGACY_API,
                    statusMessage = "Vérifie dans les paramètres système que la saisie vocale hors ligne est téléchargée.",
                )
            }
        }
    }

    fun triggerFrenchPackDownload() {
        val langCode = currentLang
        val localeStr = if (langCode == "ar") "ar-SA" else "fr-FR"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && _uiState.value.onDeviceSttAvailable) {
            try {
                val downloader = SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeStr)
                }
                _uiState.update { it.copy(frenchPackStatus = OfflinePackStatus.DOWNLOADING, downloadProgress = 0) }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    downloader.triggerModelDownload(
                        intent,
                        executor,
                        object : ModelDownloadListener {
                            override fun onProgress(completedPercent: Int) {
                                _uiState.update { it.copy(downloadProgress = completedPercent) }
                            }

                            override fun onSuccess() {
                                _uiState.update {
                                    it.copy(
                                        frenchPackStatus = OfflinePackStatus.READY,
                                        downloadProgress = null,
                                        statusMessage = "Pack vocal hors ligne installé.",
                                    )
                                }
                                downloader.destroy()
                            }

                            override fun onScheduled() {
                                _uiState.update {
                                    it.copy(
                                        frenchPackStatus = OfflinePackStatus.DOWNLOADING,
                                        statusMessage = "Téléchargement planifié par le système.",
                                    )
                                }
                                downloader.destroy()
                            }

                            override fun onError(error: Int) {
                                _uiState.update {
                                    it.copy(
                                        frenchPackStatus = OfflinePackStatus.MISSING_CAN_DOWNLOAD,
                                        downloadProgress = null,
                                        statusMessage = "Échec du téléchargement du pack vocal (code $error).",
                                    )
                                }
                                downloader.destroy()
                            }
                        },
                    )
                } else {
                    downloader.triggerModelDownload(intent)
                    _uiState.update {
                        it.copy(
                            statusMessage = "Demande de téléchargement du pack vocal envoyée à Android.",
                        )
                    }
                    downloader.destroy()
                }
            } catch (e: Exception) {
                openVoiceInputSettings()
            }
        } else {
            openVoiceInputSettings()
        }
    }

    fun openVoiceInputSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        }
    }

    fun openTtsSettings() {
        runCatching {
            val intent = Intent("com.android.settings.TTS_SETTINGS").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        }
    }

    private fun initTts(lang: String = currentLang) {
        val langCode = if (lang.lowercase().startsWith("ar")) "ar" else "fr"
        val isAr = langCode == "ar"
        val targetLocale = if (isAr) Locale.forLanguageTag("ar") else Locale.FRANCE
        runCatching {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        }
        textToSpeech = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val tts = textToSpeech ?: return@TextToSpeech
                tts.setSpeechRate(speechRate)
                val voices = tts.voices.orEmpty()
                val offlineVoice = voices
                    .filter { it.locale.language.equals(langCode, ignoreCase = true) && !it.isNetworkConnectionRequired }
                    .sortedWith(
                        compareByDescending<Voice> { it.locale.country.equals(if (isAr) "SA" else "FR", ignoreCase = true) }
                            .thenByDescending { it.quality }
                    )
                    .firstOrNull()

                if (offlineVoice != null) {
                    tts.voice = offlineVoice
                    _uiState.update {
                        it.copy(
                            ttsReady = true,
                            offlineTtsAvailable = true,
                            activeVoiceName = if (isAr) "${offlineVoice.locale.displayName} (دون إنترنت)" else "${offlineVoice.locale.displayName} (hors ligne)",
                        )
                    }
                } else {
                    val langResult = tts.setLanguage(targetLocale)
                    val ok = langResult != TextToSpeech.LANG_MISSING_DATA && langResult != TextToSpeech.LANG_NOT_SUPPORTED
                    _uiState.update {
                        it.copy(
                            ttsReady = ok,
                            offlineTtsAvailable = false,
                            activeVoiceName = if (ok) {
                                if (isAr) "صوت عربي للنظام" else "Voix française système"
                            } else {
                                if (isAr) "لا يوجد صوت عربي دون إنترنت" else "Aucune voix hors ligne"
                            },
                        )
                    }
                }

                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        activeUtterances++
                        _uiState.update { it.copy(isSpeaking = true) }
                    }

                    override fun onDone(utteranceId: String?) {
                        activeUtterances = (activeUtterances - 1).coerceAtLeast(0)
                        if (activeUtterances == 0) {
                            _uiState.update { it.copy(isSpeaking = false) }
                            onSpeakingFinished?.invoke()
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        activeUtterances = (activeUtterances - 1).coerceAtLeast(0)
                        if (activeUtterances == 0) {
                            _uiState.update { it.copy(isSpeaking = false) }
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        activeUtterances = (activeUtterances - 1).coerceAtLeast(0)
                        if (activeUtterances == 0) {
                            _uiState.update { it.copy(isSpeaking = false) }
                        }
                    }
                })
            } else {
                _uiState.update {
                    it.copy(
                        ttsReady = false,
                        offlineTtsAvailable = false,
                        activeVoiceName = if (isAr) "تحويل النص إلى كلام غير متاح" else "Synthèse vocale indisponible",
                    )
                }
            }
        }
    }

    fun startListening() {
        // Rule: Microphone muted while app speaks; tapping interrupts TTS and begins listening.
        stopSpeaking()
        val isAr = currentLang == "ar"
        val localeStr = if (isAr) "ar-SA" else "fr-FR"

        if (!_uiState.value.onDeviceSttAvailable) {
            _uiState.update {
                it.copy(
                    statusMessage = if (isAr) {
                        "التعرف على الصوت دون إنترنت غير مثبت على هذا الجهاز. استخدم لوحة المفاتيح أدناه."
                    } else {
                        "La dictée hors ligne Android n’est pas installée sur cet appareil. Utilise le clavier ci-dessous."
                    }
                )
            }
            return
        }

        stopListening()

        try {
            val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _uiState.update { it.copy(isListening = true, partialTranscript = "", statusMessage = null) }
                }

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {
                    _uiState.update { it.copy(rmsDb = rmsdB.coerceIn(-2f, 12f)) }
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    _uiState.update { it.copy(isListening = false, rmsDb = 0f) }
                }

                override fun onError(error: Int) {
                    val msg = if (isAr) {
                        when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "لم أفهم جيداً، حاول التكرار."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "لم يتم اكتشاف أي صوت."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "إذن الميكروفون مفقود."
                            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                            -> "حزمة اللغة العربية دون إنترنت غير مثبتة. ثبّتها من الإعدادات."
                            else -> "خطأ في الإملاء دون إنترنت (الرمز $error)."
                        }
                    } else {
                        when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "Je n’ai pas bien compris, essaie de répéter."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Aucune voix détectée."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Autorisation micro manquante."
                            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                            -> "Pack hors ligne français manquant. Installe-le dans les réglages."
                            else -> "Erreur de dictée hors ligne (code $error)."
                        }
                    }
                    _uiState.update { it.copy(isListening = false, partialTranscript = "", rmsDb = 0f, statusMessage = msg) }
                }

                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    _uiState.update { it.copy(isListening = false, partialTranscript = "", rmsDb = 0f) }
                    if (text.isNotEmpty()) {
                        onFinalTranscript(text)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        _uiState.update { it.copy(partialTranscript = partial) }
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeStr)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            }
            speechRecognizer = recognizer
            recognizer.startListening(intent)
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    isListening = false,
                    statusMessage = if (isAr) {
                        "تعذر تشغيل الميكروفون: ${e.localizedMessage}"
                    } else {
                        "Impossible de démarrer le micro : ${e.localizedMessage}"
                    },
                )
            }
        }
    }

    fun stopListening() {
        runCatching {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
        _uiState.update { it.copy(isListening = false, partialTranscript = "", rmsDb = 0f) }
    }

    fun speak(text: String) {
        if (!ttsEnabled || !_uiState.value.ttsReady) return
        // Always stop listening while speaking so the mic never records Mémo's own voice.
        if (_uiState.value.isListening) stopListening()

        val tts = textToSpeech ?: return
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, android.media.AudioManager.STREAM_MUSIC)
        }
        val cleanText = text.replace("•", "").replace("\n", ". ").trim()
        if (cleanText.isEmpty()) return
        tts.speak(cleanText, TextToSpeech.QUEUE_FLUSH, params, UUID.randomUUID().toString())
    }

    /**
     * Appends a single finished sentence during LLM streaming so speech begins immediately
     * without waiting for the full response to finish generating.
     */
    fun speakQueued(sentence: String) {
        if (!ttsEnabled || !_uiState.value.ttsReady) return
        if (_uiState.value.isListening) stopListening()

        val tts = textToSpeech ?: return
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, android.media.AudioManager.STREAM_MUSIC)
        }
        val cleanText = sentence
            .replace(Regex("[*_`#]+"), "")
            .replace("•", "")
            .replace("\n", " ")
            .trim()
        if (cleanText.isEmpty()) return
        tts.speak(cleanText, TextToSpeech.QUEUE_ADD, params, UUID.randomUUID().toString())
    }

    fun stopSpeaking() {
        activeUtterances = 0
        runCatching { textToSpeech?.stop() }
        _uiState.update { it.copy(isSpeaking = false) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun release() {
        stopListening()
        stopSpeaking()
        runCatching { textToSpeech?.shutdown() }
        textToSpeech = null
        executor.shutdown()
    }
}
