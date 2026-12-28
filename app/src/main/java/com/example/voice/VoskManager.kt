package com.example.voice

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext

data class VoskUiState(
    val isInstalled: Boolean = false,
    val modelSizeBytes: Long = 0L,
    val isDownloading: Boolean = false,
    val downloadProgress: Float? = null,
    val statusMessage: String? = null,
    val isListening: Boolean = false,
    val partialText: String = "",
)

class VoskManager(
    private val context: Context,
    initialLanguage: String = "fr",
    private val onFinalTranscript: (String) -> Unit,
) {
    private val voskRoot = File(context.filesDir, "vosk").apply { mkdirs() }
    private var currentLang: String = if (initialLanguage.lowercase().startsWith("ar")) "ar" else "fr"
    private val isArabic: Boolean get() = currentLang == "ar"
    private val modelDir: File get() = File(voskRoot, if (isArabic) "model-ar" else "model-fr")

    private var voskModel: Model? = null
    private var speechService: SpeechService? = null

    private val _uiState = MutableStateFlow(VoskUiState())
    val uiState: StateFlow<VoskUiState> = _uiState.asStateFlow()

    init {
        refreshInstalledState()
    }

    fun setLanguage(lang: String) {
        val next = if (lang.lowercase().startsWith("ar")) "ar" else "fr"
        if (next == currentLang) return
        stopListening()
        runCatching { voskModel?.close() }
        voskModel = null
        currentLang = next
        _uiState.update { it.copy(statusMessage = null) }
        refreshInstalledState()
    }

    fun refreshInstalledState() {
        val valid = isValidModelDir(modelDir)
        val size = if (valid) folderSize(modelDir) else 0L
        _uiState.update { it.copy(isInstalled = valid, modelSizeBytes = size) }
    }

    suspend fun downloadModel(): Result<Unit> = withContext(Dispatchers.IO) {
        val zipFile = File(voskRoot, if (isArabic) "vosk-small-ar.zip" else "vosk-small-fr.zip")
        val modelUrl = if (isArabic) SMALL_AR_MODEL_URL else SMALL_FR_MODEL_URL
        val langName = if (isArabic) "العربي" else "français"
        _uiState.update {
            it.copy(
                isDownloading = true,
                downloadProgress = 0f,
                statusMessage = if (isArabic) "جاري تحميل نموذج Vosk $langName…" else "Téléchargement du modèle Vosk $langName…",
            )
        }
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(modelUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 30_000
            }
            if (conn.responseCode !in 200..299) {
                val msg = if (isArabic) "تم رفض تحميل Vosk (HTTP ${conn.responseCode})." else "Téléchargement Vosk refusé (HTTP ${conn.responseCode})."
                _uiState.update { it.copy(isDownloading = false, downloadProgress = null, statusMessage = msg) }
                return@withContext Result.failure(IllegalStateException(msg))
            }
            val total = conn.contentLengthLong
            var downloaded = 0L
            conn.inputStream.use { input ->
                FileOutputStream(zipFile).use { out ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        downloaded += read
                        if (total > 0L) {
                            _uiState.update { it.copy(downloadProgress = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)) }
                        }
                    }
                    out.flush()
                }
            }
            extractZipSafely(zipFile)
            zipFile.delete()
            refreshInstalledState()
            _uiState.update {
                it.copy(
                    isDownloading = false,
                    downloadProgress = null,
                    statusMessage = if (isArabic) "تم تثبيت نموذج Vosk العربي." else "Modèle Vosk français installé.",
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            zipFile.delete()
            _uiState.update {
                it.copy(
                    isDownloading = false,
                    downloadProgress = null,
                    statusMessage = if (isArabic) "تم إلغاء التحميل." else "Téléchargement annulé.",
                )
            }
            throw e
        } catch (e: Exception) {
            zipFile.delete()
            val msg = if (isArabic) "خطأ Vosk: ${e.localizedMessage ?: "الشبكة"}" else "Erreur Vosk : ${e.localizedMessage ?: "réseau"}"
            _uiState.update { it.copy(isDownloading = false, downloadProgress = null, statusMessage = msg) }
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun importModelZip(uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        val zipFile = File(voskRoot, "vosk-import.zip")
        _uiState.update {
            it.copy(
                isDownloading = true,
                downloadProgress = null,
                statusMessage = if (isArabic) "جاري استيراد ملف Vosk…" else "Importation de l’archive Vosk…",
            )
        }
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException(if (isArabic) "تعذر فتح الملف المحدد." else "Impossible d’ouvrir le fichier sélectionné."))
            input.use { src ->
                FileOutputStream(zipFile).use { out -> src.copyTo(out) }
            }
            extractZipSafely(zipFile)
            zipFile.delete()
            refreshInstalledState()
            val ok = _uiState.value.isInstalled
            _uiState.update {
                it.copy(
                    isDownloading = false,
                    statusMessage = if (ok) {
                        if (isArabic) "تم استيراد نموذج Vosk العربي." else "Modèle Vosk français importé."
                    } else {
                        if (isArabic) "أرشيف غير صالح: لم يتم العثور على نموذج Vosk." else "Archive invalide : aucun modèle Vosk détecté."
                    },
                )
            }
            if (ok) Result.success(Unit) else Result.failure(IllegalStateException(if (isArabic) "أرشيف Vosk غير صالح." else "Archive Vosk invalide."))
        } catch (e: Exception) {
            zipFile.delete()
            val msg = if (isArabic) "خطأ استيراد Vosk: ${e.localizedMessage ?: "غير معروف"}" else "Erreur import Vosk : ${e.localizedMessage ?: "inconnue"}"
            _uiState.update { it.copy(isDownloading = false, statusMessage = msg) }
            Result.failure(e)
        }
    }

    fun deleteModel() {
        stopListening()
        runCatching { voskModel?.close() }
        voskModel = null
        modelDir.deleteRecursively()
        refreshInstalledState()
        _uiState.update { it.copy(statusMessage = if (isArabic) "تم حذف نموذج Vosk." else "Modèle Vosk supprimé.") }
    }

    suspend fun startListening(): Boolean = withContext(Dispatchers.IO) {
        if (!isValidModelDir(modelDir)) {
            _uiState.update {
                it.copy(
                    statusMessage = if (isArabic) {
                        "نموذج Vosk العربي غير مثبت. قم بتحميله أو استيراده من الإعدادات."
                    } else {
                        "Modèle Vosk français non installé. Télécharge-le ou importe-le dans Réglages."
                    }
                )
            }
            return@withContext false
        }
        stopListening()
        return@withContext try {
            val model = voskModel ?: Model(modelDir.absolutePath).also { voskModel = it }
            val recognizer = Recognizer(model, SAMPLE_RATE)
            val service = SpeechService(recognizer, SAMPLE_RATE)
            speechService = service
            _uiState.update { it.copy(isListening = true, partialText = "", statusMessage = null) }
            service.startListening(object : RecognitionListener {
                override fun onPartialResult(hypothesis: String?) {
                    val partial = extractJsonField(hypothesis, "partial")
                    if (partial.isNotEmpty()) {
                        _uiState.update { it.copy(partialText = partial) }
                    }
                }

                override fun onResult(hypothesis: String?) {
                    val text = extractJsonField(hypothesis, "text")
                    if (text.isNotEmpty()) {
                        stopListening()
                        onFinalTranscript(text)
                    }
                }

                override fun onFinalResult(hypothesis: String?) {
                    val text = extractJsonField(hypothesis, "text")
                    _uiState.update { it.copy(isListening = false, partialText = "") }
                    if (text.isNotEmpty()) {
                        onFinalTranscript(text)
                    }
                }

                override fun onError(e: Exception?) {
                    _uiState.update {
                        it.copy(
                            isListening = false,
                            partialText = "",
                            statusMessage = "Erreur Vosk : ${e?.localizedMessage ?: "micro"}",
                        )
                    }
                }

                override fun onTimeout() {
                    stopListening()
                }
            })
            true
        } catch (e: Throwable) {
            _uiState.update {
                it.copy(
                    isListening = false,
                    partialText = "",
                    statusMessage = "Impossible de démarrer Vosk : ${e.localizedMessage ?: "erreur"}",
                )
            }
            false
        }
    }

    fun stopListening() {
        runCatching {
            speechService?.stop()
            speechService?.shutdown()
        }
        speechService = null
        _uiState.update { it.copy(isListening = false, partialText = "") }
    }

    fun release() {
        stopListening()
        runCatching { voskModel?.close() }
        voskModel = null
    }

    private fun extractZipSafely(zipFile: File) {
        val tempDir = File(voskRoot, "extract_tmp").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val canonicalRoot = tempDir.canonicalPath
        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val target = File(tempDir, entry.name)
                // Guard against Zip Slip path traversal
                if (!target.canonicalPath.startsWith(canonicalRoot)) {
                    throw SecurityException("Entrée zip invalide : ${entry.name}")
                }
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { out -> zis.copyTo(out) }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        // Handle archives with a single top-level directory (e.g. vosk-model-small-fr-0.22/)
        val topChildren = tempDir.listFiles().orEmpty()
        val sourceRoot = if (topChildren.size == 1 && topChildren[0].isDirectory) topChildren[0] else tempDir

        if (modelDir.exists()) modelDir.deleteRecursively()
        if (!sourceRoot.renameTo(modelDir)) {
            sourceRoot.copyRecursively(modelDir, overwrite = true)
        }
        tempDir.deleteRecursively()
    }

    private fun isValidModelDir(dir: File): Boolean =
        dir.exists() && dir.isDirectory && (File(dir, "conf").exists() || File(dir, "am").exists())

    private fun folderSize(dir: File): Long =
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    private fun extractJsonField(raw: String?, key: String): String {
        if (raw.isNullOrBlank()) return ""
        return runCatching { JSONObject(raw).optString(key, "").trim() }.getOrDefault("")
    }

    suspend fun downloadFrenchModel(): Result<Unit> = downloadModel()

    companion object {
        const val SMALL_FR_MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-fr-0.22.zip"
        const val SMALL_AR_MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-ar-0.22.zip"
        private const val SAMPLE_RATE = 16000.0f
    }
}
