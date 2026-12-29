package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import com.example.data.SttEngineMode
import com.example.domain.AppDiagnostics
import com.example.domain.DiagLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

enum class OfflinePackStatus {
    CHECKING,
    READY,
    MISSING_CAN_DOWNLOAD,
    UNAVAILABLE_ON_DEVICE,
    DOWNLOADING,
    UNKNOWN_LEGACY_API,
}

data class TtsVoiceItem(
    val name: String,
    val displayName: String,
    val localeTag: String,
    val localeDisplay: String,
    val languageCode: String,
    val quality: Int,
    val isOffline: Boolean,
    val isInstalled: Boolean,
    val isSelected: Boolean,
)

data class SttPackInfo(
    val langCode: String,
    val localeTag: String,
    val labelFr: String,
    val labelAr: String,
    val status: OfflinePackStatus,
    val progress: Int? = null,
)

data class VoiceUiState(
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val partialTranscript: String = "",
    val rmsDb: Float = 0f,
    val nativeSttAvailable: Boolean = false,
    val onDeviceSttAvailable: Boolean = false,
    val activeSttModeLabel: String = "Android Natif",
    val frenchPackStatus: OfflinePackStatus = OfflinePackStatus.CHECKING,
    val downloadProgress: Int? = null,
    val ttsReady: Boolean = false,
    val offlineTtsAvailable: Boolean = false,
    val activeVoiceName: String = "",
    val selectedVoiceId: String? = null,
    val availableVoices: List<TtsVoiceItem> = emptyList(),
    val sttPacks: List<SttPackInfo> = defaultSttPacks(),
    val statusMessage: String? = null,
    val autoBargeInActive: Boolean = false,
)

private fun defaultSttPacks(): List<SttPackInfo> = listOf(
    SttPackInfo("fr", "fr-FR", "Français", "الفرنسية", OfflinePackStatus.CHECKING),
    SttPackInfo("ar", "ar-SA", "Arabe", "العربية", OfflinePackStatus.CHECKING),
    SttPackInfo("en", "en-US", "Anglais", "الإنجليزية", OfflinePackStatus.CHECKING),
)

class VoiceManager(
    private val context: Context,
    private val onFinalTranscript: (String) -> Unit,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsEnabled: Boolean = true
    private var speechRate: Float = 1.05f
    private var speechPitch: Float = 1.0f
    private var preferredVoiceName: String? = null
    private var currentLang: String = "fr"
    private var sttMode: SttEngineMode = SttEngineMode.AUTO
    private val activeUtterances = AtomicInteger(0)
    @Volatile private var isReleased: Boolean = false
    private var lastListenStartMs: Long = 0L
    private var retriedNativeFallback: Boolean = false

    private val bargeInMonitor = AutoBargeInMonitor(appContext)
    @Volatile private var bargeInAutoEnabled: Boolean = true
    @Volatile private var bargeInSensitivity: Float = 0.65f
    @Volatile private var allowActiveBargeIn: Boolean = false

    var onSpeakingFinished: (() -> Unit)? = null
    var onBargeInDetected: (() -> Unit)? = null

    private val _uiState = MutableStateFlow(VoiceUiState())
    val uiState: StateFlow<VoiceUiState> = _uiState.asStateFlow()

    init {
        val nativeOk = SpeechRecognizer.isRecognitionAvailable(appContext)
        val onDeviceOk = SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        _uiState.update {
            it.copy(
                nativeSttAvailable = nativeOk,
                onDeviceSttAvailable = onDeviceOk,
                activeSttModeLabel = if (nativeOk) "Android Natif" else "Indisponible",
            )
        }
        AppDiagnostics.log(
            "STT",
            "Init STT: natif=$nativeOk, hors-ligne=$onDeviceOk",
            if (nativeOk || onDeviceOk) DiagLevel.INFO else DiagLevel.WARN,
        )
        // Single pass updates both sttPacks and frenchPackStatus for currentLang without busy conflicts
        checkAllSttPacks()
        initTts(currentLang)
    }

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { if (!isReleased) block() }
        }
    }

    fun setLanguage(lang: String) {
        val next = if (lang.lowercase().startsWith("ar")) "ar" else "fr"
        if (next == currentLang && _uiState.value.ttsReady) return
        currentLang = next
        checkOnDeviceSpeechSupport(currentLang)
        if (_uiState.value.ttsReady && textToSpeech != null) {
            applyBestVoiceForLanguage(currentLang)
        } else {
            initTts(currentLang)
        }
    }

    fun updateSttEngineMode(mode: SttEngineMode) {
        sttMode = mode
        val label = when (mode) {
            SttEngineMode.AUTO -> "Auto (Android Natif / Hors ligne)"
            SttEngineMode.ANDROID_NATIVE -> "Android Natif"
            SttEngineMode.ANDROID_OFFLINE -> "Android Hors ligne"
            SttEngineMode.VOSK -> "Vosk Hors ligne"
        }
        _uiState.update { it.copy(activeSttModeLabel = label) }
        AppDiagnostics.updateSttEngine(label)
    }

    fun updateTtsSettings(
        enabled: Boolean,
        rate: Float,
        pitch: Float = speechPitch,
        selectedVoiceName: String? = preferredVoiceName,
    ) {
        ttsEnabled = enabled
        speechRate = rate.coerceIn(0.6f, 1.6f)
        speechPitch = pitch.coerceIn(0.75f, 1.35f)
        val voiceChanged = selectedVoiceName != preferredVoiceName
        preferredVoiceName = selectedVoiceName
        textToSpeech?.setSpeechRate(speechRate)
        textToSpeech?.setPitch(speechPitch)
        if (voiceChanged && _uiState.value.ttsReady) {
            applyBestVoiceForLanguage(currentLang)
        }
        if (!enabled && _uiState.value.isSpeaking) {
            stopSpeaking()
        }
    }

    fun updateBargeInSettings(enabled: Boolean, sensitivity: Float, allowActive: Boolean) {
        bargeInAutoEnabled = enabled
        bargeInSensitivity = sensitivity.coerceIn(0.2f, 1.0f)
        allowActiveBargeIn = allowActive
        if (!enabled || !allowActive) {
            stopBargeInMonitor()
        }
    }

    private fun startBargeInIfAllowed() {
        if (!bargeInAutoEnabled || !allowActiveBargeIn || isReleased) return
        if (bargeInMonitor.isRunning()) return
        bargeInMonitor.start(bargeInSensitivity) {
            runOnMain {
                if (isReleased || !_uiState.value.isSpeaking) return@runOnMain
                AppDiagnostics.log("STT", "Interruption vocale auto détectée")
                _uiState.update { it.copy(autoBargeInActive = false) }
                onBargeInDetected?.invoke()
            }
        }
        _uiState.update { it.copy(autoBargeInActive = bargeInMonitor.isRunning()) }
    }

    private fun stopBargeInMonitor() {
        if (bargeInMonitor.isRunning()) {
            bargeInMonitor.stop()
        }
        _uiState.update { it.copy(autoBargeInActive = false) }
    }

    fun checkAllSttPacks() {
        listOf("fr" to "fr-FR", "ar" to "ar-SA", "en" to "en-US").forEach { (lang, locale) ->
            checkSingleSttPack(lang, locale)
        }
    }

    private fun checkSingleSttPack(langCode: String, localeStr: String) {
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)) {
            updatePackItem(langCode, OfflinePackStatus.UNAVAILABLE_ON_DEVICE)
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            updatePackItem(langCode, OfflinePackStatus.UNKNOWN_LEGACY_API)
            return
        }
        runOnMain {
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
                            val hasLangInstalled = recognitionSupport.installedOnDeviceLanguages
                                .any { it.startsWith(langCode, ignoreCase = true) }
                            val canDownloadLang = recognitionSupport.supportedOnDeviceLanguages
                                .any { it.startsWith(langCode, ignoreCase = true) }
                            val isPending = recognitionSupport.pendingOnDeviceLanguages
                                .any { it.startsWith(langCode, ignoreCase = true) }
                            val status = when {
                                hasLangInstalled -> OfflinePackStatus.READY
                                isPending -> OfflinePackStatus.DOWNLOADING
                                canDownloadLang -> OfflinePackStatus.MISSING_CAN_DOWNLOAD
                                else -> OfflinePackStatus.UNAVAILABLE_ON_DEVICE
                            }
                            updatePackItem(langCode, status)
                            if (langCode == currentLang) {
                                _uiState.update { it.copy(frenchPackStatus = status) }
                            }
                            runOnMain { runCatching { checker.destroy() } }
                        }

                        override fun onError(error: Int) {
                            updatePackItem(langCode, OfflinePackStatus.UNKNOWN_LEGACY_API)
                            runOnMain { runCatching { checker.destroy() } }
                        }
                    },
                )
            } catch (_: Exception) {
                updatePackItem(langCode, OfflinePackStatus.UNKNOWN_LEGACY_API)
            }
        }
    }

    private fun updatePackItem(langCode: String, status: OfflinePackStatus, progress: Int? = null) {
        _uiState.update { state ->
            val updated = state.sttPacks.map { pack ->
                if (pack.langCode == langCode) pack.copy(status = status, progress = progress) else pack
            }
            state.copy(sttPacks = updated)
        }
    }

    fun checkOnDeviceSpeechSupport(lang: String = currentLang) {
        val langCode = if (lang.lowercase().startsWith("ar")) "ar" else "fr"
        val localeStr = if (langCode == "ar") "ar-SA" else "fr-FR"
        val nativeAvailable = SpeechRecognizer.isRecognitionAvailable(appContext)
        val available = SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        _uiState.update { it.copy(nativeSttAvailable = nativeAvailable, onDeviceSttAvailable = available) }

        if (!available) {
            _uiState.update {
                it.copy(
                    frenchPackStatus = OfflinePackStatus.UNAVAILABLE_ON_DEVICE,
                    statusMessage = if (nativeAvailable) null else "Reconnaissance vocale Android indisponible.",
                )
            }
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runOnMain {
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
                                updatePackItem(langCode, status)
                                _uiState.update {
                                    it.copy(
                                        frenchPackStatus = status,
                                        statusMessage = when {
                                            status == OfflinePackStatus.READY -> null
                                            status == OfflinePackStatus.DOWNLOADING -> "Téléchargement du pack vocal hors ligne en cours…"
                                            nativeAvailable -> null
                                            status == OfflinePackStatus.MISSING_CAN_DOWNLOAD -> "Pack vocal hors ligne non installé."
                                            else -> "Aucun pack hors ligne détecté par Android pour $langCode."
                                        },
                                    )
                                }
                                AppDiagnostics.log("STT", "Support hors-ligne ($langCode) = $status")
                                runOnMain { runCatching { checker.destroy() } }
                            }

                            override fun onError(error: Int) {
                                _uiState.update {
                                    it.copy(
                                        frenchPackStatus = OfflinePackStatus.UNKNOWN_LEGACY_API,
                                        statusMessage = if (nativeAvailable) null else "Impossible de vérifier le pack vocal (code $error).",
                                    )
                                }
                                AppDiagnostics.log("STT", "Erreur check support ($langCode): code $error", DiagLevel.WARN)
                                runOnMain { runCatching { checker.destroy() } }
                            }
                        },
                    )
                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(
                            frenchPackStatus = OfflinePackStatus.UNKNOWN_LEGACY_API,
                            statusMessage = if (nativeAvailable) null else "Vérification impossible : ${e.localizedMessage}",
                        )
                    }
                }
            }
        } else {
            _uiState.update {
                it.copy(
                    frenchPackStatus = OfflinePackStatus.UNKNOWN_LEGACY_API,
                    statusMessage = null,
                )
            }
        }
    }

    fun triggerFrenchPackDownload() {
        downloadSttPack(currentLang)
    }

    fun downloadSttPack(langCode: String) {
        val clean = when {
            langCode.startsWith("ar", ignoreCase = true) -> "ar"
            langCode.startsWith("en", ignoreCase = true) -> "en"
            else -> "fr"
        }
        val localeStr = when (clean) {
            "ar" -> "ar-SA"
            "en" -> "en-US"
            else -> "fr-FR"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && _uiState.value.onDeviceSttAvailable) {
            runOnMain {
                try {
                    val downloader = SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeStr)
                    }
                    updatePackItem(clean, OfflinePackStatus.DOWNLOADING, 0)
                    if (clean == currentLang) {
                        _uiState.update { it.copy(frenchPackStatus = OfflinePackStatus.DOWNLOADING, downloadProgress = 0) }
                    }
                    AppDiagnostics.log("STT", "Téléchargement pack hors-ligne $localeStr lancé")

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        downloader.triggerModelDownload(
                            intent,
                            executor,
                            object : ModelDownloadListener {
                                override fun onProgress(completedPercent: Int) {
                                    updatePackItem(clean, OfflinePackStatus.DOWNLOADING, completedPercent)
                                    if (clean == currentLang) {
                                        _uiState.update { it.copy(downloadProgress = completedPercent) }
                                    }
                                }

                                override fun onSuccess() {
                                    updatePackItem(clean, OfflinePackStatus.READY, null)
                                    if (clean == currentLang) {
                                        _uiState.update {
                                            it.copy(
                                                frenchPackStatus = OfflinePackStatus.READY,
                                                downloadProgress = null,
                                                statusMessage = "Pack vocal hors ligne installé.",
                                            )
                                        }
                                    }
                                    AppDiagnostics.log("STT", "Pack $localeStr installé avec succès")
                                    runOnMain { runCatching { downloader.destroy() } }
                                }

                                override fun onScheduled() {
                                    updatePackItem(clean, OfflinePackStatus.DOWNLOADING, null)
                                    if (clean == currentLang) {
                                        _uiState.update {
                                            it.copy(
                                                frenchPackStatus = OfflinePackStatus.DOWNLOADING,
                                                statusMessage = "Téléchargement planifié par Android.",
                                            )
                                        }
                                    }
                                    runOnMain { runCatching { downloader.destroy() } }
                                }

                                override fun onError(error: Int) {
                                    updatePackItem(clean, OfflinePackStatus.MISSING_CAN_DOWNLOAD, null)
                                    if (clean == currentLang) {
                                        _uiState.update {
                                            it.copy(
                                                frenchPackStatus = OfflinePackStatus.MISSING_CAN_DOWNLOAD,
                                                downloadProgress = null,
                                                statusMessage = "Échec du téléchargement du pack vocal (code $error).",
                                            )
                                        }
                                    }
                                    AppDiagnostics.log("STT", "Erreur téléchargement pack $localeStr: code $error", DiagLevel.ERROR)
                                    runOnMain { runCatching { downloader.destroy() } }
                                }
                            },
                        )
                    } else {
                        downloader.triggerModelDownload(intent)
                        _uiState.update {
                            it.copy(
                                statusMessage = if (clean == "ar") {
                                    "تم إرسال طلب تحميل حزمة الصوت إلى أندرويد."
                                } else {
                                    "Demande de téléchargement du pack vocal envoyée à Android."
                                }
                            )
                        }
                        // Give Android's speech service time to enqueue the download before destroying the binder
                        mainHandler.postDelayed({ runCatching { downloader.destroy() } }, 3_000L)
                    }
                } catch (_: Exception) {
                    openVoiceInputSettings()
                }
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

    fun downloadTtsVoices() {
        val isAr = currentLang == "ar"
        AppDiagnostics.log("TTS", "Ouverture du gestionnaire de voix Android (ACTION_INSTALL_TTS_DATA)")
        val intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val canHandle = intent.resolveActivity(appContext.packageManager) != null
        val launched = canHandle && runCatching {
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!launched) {
            _uiState.update {
                it.copy(
                    statusMessage = if (isAr) {
                        "تم فتح إعدادات النطق: ثبّت حزمة صوت من هناك."
                    } else {
                        "Ouverture des réglages TTS : installe une voix depuis ce menu."
                    }
                )
            }
            openTtsSettings()
        }
    }

    fun refreshTtsVoices() {
        if (_uiState.value.ttsReady && textToSpeech != null) {
            applyBestVoiceForLanguage(currentLang)
        } else {
            initTts(currentLang)
        }
    }

    fun selectVoice(voiceName: String?) {
        preferredVoiceName = voiceName
        if (_uiState.value.ttsReady && textToSpeech != null) {
            applyBestVoiceForLanguage(currentLang)
        }
    }

    private fun initTts(lang: String = currentLang) {
        val t0 = System.currentTimeMillis()
        runCatching {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        }
        textToSpeech = TextToSpeech(appContext) { status ->
            if (isReleased) return@TextToSpeech
            val initElapsed = System.currentTimeMillis() - t0
            if (status == TextToSpeech.SUCCESS) {
                val tts = textToSpeech ?: return@TextToSpeech
                runCatching {
                    tts.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                }
                tts.setSpeechRate(speechRate)
                tts.setPitch(speechPitch)
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        activeUtterances.incrementAndGet()
                        _uiState.update { it.copy(isSpeaking = true) }
                        startBargeInIfAllowed()
                    }

                    override fun onDone(utteranceId: String?) {
                        val rem = activeUtterances.updateAndGet { (it - 1).coerceAtLeast(0) }
                        if (rem == 0) {
                            stopBargeInMonitor()
                            _uiState.update { it.copy(isSpeaking = false) }
                            onSpeakingFinished?.invoke()
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        val rem = activeUtterances.updateAndGet { (it - 1).coerceAtLeast(0) }
                        if (rem == 0) {
                            stopBargeInMonitor()
                            _uiState.update { it.copy(isSpeaking = false) }
                        }
                        AppDiagnostics.log("TTS", "Erreur lecture TTS", DiagLevel.ERROR)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        val rem = activeUtterances.updateAndGet { (it - 1).coerceAtLeast(0) }
                        if (rem == 0) {
                            stopBargeInMonitor()
                            _uiState.update { it.copy(isSpeaking = false) }
                        }
                        AppDiagnostics.log("TTS", "Erreur lecture TTS (code $errorCode)", DiagLevel.ERROR)
                    }
                })
                applyBestVoiceForLanguage(lang, initElapsed)
            } else {
                AppDiagnostics.log("TTS", "Initialisation TTS échouée (status=$status)", DiagLevel.ERROR)
                _uiState.update {
                    it.copy(
                        ttsReady = false,
                        offlineTtsAvailable = false,
                        activeVoiceName = if (lang == "ar") "تحويل النص إلى كلام غير متاح" else "Synthèse vocale indisponible",
                    )
                }
            }
        }
    }

    private fun applyBestVoiceForLanguage(lang: String, initElapsedMs: Long? = null) {
        val tts = textToSpeech ?: return
        val langCode = if (lang.lowercase().startsWith("ar")) "ar" else "fr"
        val isAr = langCode == "ar"
        val targetLocale = if (isAr) Locale.forLanguageTag("ar") else Locale.FRANCE
        val voices = runCatching { tts.voices.orEmpty() }.getOrDefault(emptyList())

        val preferred = preferredVoiceName?.let { wanted ->
            voices.firstOrNull { it.name == wanted }
        }
        val bestLangVoice = preferred ?: voices
            .filter { it.locale.language.equals(langCode, ignoreCase = true) && !isNotInstalled(it) }
            .sortedWith(
                compareByDescending<Voice> { !it.isNetworkConnectionRequired }
                    .thenByDescending { it.locale.country.equals(if (isAr) "SA" else "FR", ignoreCase = true) }
                    .thenByDescending { it.quality }
            )
            .firstOrNull()

        var ok = false
        var activeName = ""
        var offlineOk = false

        if (bestLangVoice != null) {
            tts.voice = bestLangVoice
            ok = true
            offlineOk = !bestLangVoice.isNetworkConnectionRequired && !isNotInstalled(bestLangVoice)
            activeName = formatVoiceTitle(bestLangVoice)
        } else {
            val langResult = tts.setLanguage(targetLocale)
            ok = langResult != TextToSpeech.LANG_MISSING_DATA && langResult != TextToSpeech.LANG_NOT_SUPPORTED
            activeName = if (ok) {
                if (isAr) "صوت عربي للنظام" else "Voix française système"
            } else {
                if (isAr) "لا يوجد صوت عربي مثبت" else "Aucune voix installée"
            }
        }

        val activeId = tts.voice?.name ?: bestLangVoice?.name
        val catalog = voices
            .filter { it.locale.language.isNotBlank() }
            .map { v ->
                val installed = !isNotInstalled(v)
                TtsVoiceItem(
                    name = v.name,
                    displayName = formatVoiceTitle(v),
                    localeTag = v.locale.toLanguageTag(),
                    localeDisplay = v.locale.displayName.replaceFirstChar { it.uppercase() },
                    languageCode = v.locale.language.lowercase(),
                    quality = v.quality,
                    isOffline = !v.isNetworkConnectionRequired,
                    isInstalled = installed,
                    isSelected = v.name == activeId,
                )
            }
            .sortedWith(
                compareByDescending<TtsVoiceItem> { it.isSelected }
                    .thenByDescending { it.languageCode == langCode }
                    .thenByDescending { it.isInstalled }
                    .thenByDescending { it.isOffline }
                    .thenByDescending { it.quality }
                    .thenBy { it.localeDisplay }
            )

        _uiState.update {
            it.copy(
                ttsReady = ok,
                offlineTtsAvailable = offlineOk,
                activeVoiceName = activeName,
                selectedVoiceId = activeId,
                availableVoices = catalog,
            )
        }
        AppDiagnostics.updateTtsVoice(activeName, initElapsedMs)
        AppDiagnostics.log(
            "TTS",
            "Voix active: $activeName (${catalog.size} voix détectées${initElapsedMs?.let { ", init ${it}ms" }.orEmpty()})",
        )
    }

    private fun isNotInstalled(voice: Voice): Boolean =
        voice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true

    private fun formatVoiceTitle(voice: Voice): String {
        val localeLabel = voice.locale.displayName.replaceFirstChar { it.uppercase() }
        val qualityBadge = when {
            voice.quality >= Voice.QUALITY_VERY_HIGH -> "HD+"
            voice.quality >= Voice.QUALITY_HIGH -> "HD"
            else -> "Std"
        }
        val tag = voice.name.substringAfterLast("-").take(8)
        return "$localeLabel • $qualityBadge ($tag)"
    }

    fun startListening() {
        stopSpeaking()
        retriedNativeFallback = false
        startListeningInternal(forceSystemNative = false)
    }

    private fun startListeningInternal(forceSystemNative: Boolean) {
        val isAr = currentLang == "ar"
        val localeStr = if (isAr) "ar-SA" else "fr-FR"
        val state = _uiState.value

        val useOnDevice = !forceSystemNative && when (sttMode) {
            SttEngineMode.ANDROID_OFFLINE -> state.onDeviceSttAvailable
            SttEngineMode.ANDROID_NATIVE -> false
            SttEngineMode.AUTO -> state.onDeviceSttAvailable && state.frenchPackStatus == OfflinePackStatus.READY
            SttEngineMode.VOSK -> state.onDeviceSttAvailable && state.frenchPackStatus == OfflinePackStatus.READY
        }

        if (!useOnDevice && !state.nativeSttAvailable) {
            val msg = if (isAr) {
                "التعرف على الصوت غير متاح على هذا الجهاز. استخدم لوحة المفاتيح."
            } else {
                "Reconnaissance vocale Android indisponible sur cet appareil. Utilise le clavier."
            }
            _uiState.update { it.copy(statusMessage = msg) }
            AppDiagnostics.log("STT", msg, DiagLevel.ERROR)
            return
        }

        runOnMain {
            destroyRecognizerOnly()
            lastListenStartMs = System.currentTimeMillis()

            val modeLabel = if (useOnDevice) "Android Hors ligne" else "Android Natif"
            _uiState.update { it.copy(activeSttModeLabel = modeLabel) }
            AppDiagnostics.updateSttEngine(modeLabel)

            try {
                val recognizer = if (useOnDevice) {
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                } else {
                    SpeechRecognizer.createSpeechRecognizer(appContext)
                }
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        val readyMs = System.currentTimeMillis() - lastListenStartMs
                        AppDiagnostics.log("STT", "Micro prêt ($modeLabel) en ${readyMs}ms")
                        _uiState.update {
                            it.copy(isListening = true, partialTranscript = "", statusMessage = null)
                        }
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
                        AppDiagnostics.log("STT", "Erreur écoute ($modeLabel): code $error", DiagLevel.WARN)
                        val shouldFallbackToSystem = useOnDevice &&
                            !retriedNativeFallback &&
                            sttMode == SttEngineMode.AUTO &&
                            state.nativeSttAvailable &&
                            (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                                error == SpeechRecognizer.ERROR_CLIENT)

                        if (shouldFallbackToSystem) {
                            retriedNativeFallback = true
                            AppDiagnostics.log("STT", "Bascule instantanée vers Android Natif", DiagLevel.INFO)
                            startListeningInternal(forceSystemNative = true)
                            return
                        }

                        val msg = if (isAr) {
                            when (error) {
                                SpeechRecognizer.ERROR_NO_MATCH -> "لم أفهم جيداً، حاول التكرار."
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "لم يتم اكتشاف أي صوت."
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "إذن الميكروفون مفقود."
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "الميكروفون مشغول لحظة، حاول مجدداً."
                                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                                -> "حزمة الصوت غير مثبتة. ثبّتها من مكتبة الأصوات."
                                else -> "تعذر الاستماع مؤقتاً (الرمز $error)."
                            }
                        } else {
                            when (error) {
                                SpeechRecognizer.ERROR_NO_MATCH -> "Je n’ai pas saisi, essaie de répéter."
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Aucune voix détectée."
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Autorisation micro manquante."
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Micro occupé, réessaie dans un instant."
                                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                                -> "Pack vocal manquant. Ouvre la bibliothèque des voix."
                                else -> "Écoute interrompue (code $error)."
                            }
                        }
                        _uiState.update {
                            it.copy(isListening = false, partialTranscript = "", rmsDb = 0f, statusMessage = msg)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        _uiState.update { it.copy(isListening = false, partialTranscript = "", rmsDb = 0f) }
                        if (text.isNotEmpty()) {
                            AppDiagnostics.log("STT", "Transcription reçue (${text.length} car.)")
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
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, if (bargeInAutoEnabled) 850L else 1100L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, if (bargeInAutoEnabled) 650L else 850L)
                    if (useOnDevice) {
                        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    }
                }
                speechRecognizer = recognizer
                recognizer.startListening(intent)
            } catch (e: Exception) {
                AppDiagnostics.log("STT", "Exception startListening: ${e.localizedMessage}", DiagLevel.ERROR)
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
    }

    private fun destroyRecognizerOnly() {
        runCatching {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    fun stopListening() {
        runOnMain {
            destroyRecognizerOnly()
            _uiState.update { it.copy(isListening = false, partialTranscript = "", rmsDb = 0f) }
        }
    }

    fun speak(text: String) {
        if (!ttsEnabled || !_uiState.value.ttsReady) return
        if (_uiState.value.isListening) stopListening()

        val tts = textToSpeech ?: return
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, android.media.AudioManager.STREAM_MUSIC)
        }
        val cleanText = text
            .replace(Regex("[*_`#]+"), "")
            .replace("•", "")
            .replace("\n", ". ")
            .trim()
        if (cleanText.isEmpty()) return
        activeUtterances.set(0)
        tts.speak(cleanText, TextToSpeech.QUEUE_FLUSH, params, UUID.randomUUID().toString())
    }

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
        stopBargeInMonitor()
        activeUtterances.set(0)
        runCatching { textToSpeech?.stop() }
        _uiState.update { it.copy(isSpeaking = false) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun release() {
        isReleased = true
        stopBargeInMonitor()
        stopListening()
        stopSpeaking()
        runCatching { textToSpeech?.shutdown() }
        textToSpeech = null
        executor.shutdown()
    }
}
