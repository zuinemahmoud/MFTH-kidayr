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

    private val modelLock = Any()
    private val serviceLock = Any()
    private val startSessionSeq = java.util.concurrent.atomic.AtomicInteger(0)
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
        synchronized(modelLock) {
            runCatching { voskModel?.close() }
            voskModel = null
            currentLang = next
        }
        _uiState.update { it.copy(statusMessage = null) }
        refreshInstalledState()
    }

    fun refreshInstalledState() {
        val valid = isValidModelDir(modelDir)
        val size = if (valid) folderSize(modelDir) else 0L
        _uiState.update { it.copy(isInstalled = valid, modelSizeBytes = size) }
    }

    suspend fun downloadModel(): Result<Unit> = withContext(Dispatchers.IO) {
        val zipFile = File(voskRoot, if (isArabic) "vosk-model-ar.zip" else "vosk-small-fr.zip")
        val modelUrl = if (isArabic) SMALL_AR_MODEL_URL else SMALL_FR_MODEL_URL
        val langName = if (isArabic) "العربي" else "français"
        val requiredBytes = if (isArabic) 750L * 1024L * 1024L else 120L * 1024L * 1024L
        if (voskRoot.usableSpace in 1 until requiredBytes) {
            val neededMb = requiredBytes / (1024L * 1024L)
            val msg = if (isArabic) {
                "المساحة الحرة غير كافية (يلزم نحو $neededMb ميغابايت)."
            } else {
                "Espace libre insuffisant (environ $neededMb Mo requis)."
            }
            _uiState.update { it.copy(isDownloading = false, downloadProgress = null, statusMessage = msg) }
            return@withContext Result.failure(IllegalStateException(msg))
        }
        if (!com.example.online.NetworkUtils.isNetworkAvailable(context)) {
            val msg = if (isArabic) {
                "لا يوجد اتصال بالإنترنت. يمكنك استيراد ملف Vosk محلياً من الإعدادات."
            } else {
                "Pas de connexion Internet. Reconnecte-toi pour télécharger ou importe une archive Vosk locale."
            }
            _uiState.update { it.copy(isDownloading = false, downloadProgress = null, statusMessage = msg) }
            return@withContext Result.failure(IllegalStateException(msg))
        }
        _uiState.update {
            it.copy(
                isDownloading = true,
                downloadProgress = 0f,
                statusMessage = if (isArabic) "جاري تحميل نموذج Vosk $langName…" else "Téléchargement du modèle Vosk $langName…",
            )
        }
        var conn: HttpURLConnection? = null
        try {
            var currentUrl = modelUrl
            var redirects = 0
            while (redirects < 6) {
                val candidate = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 20_000
                    readTimeout = 45_000
                    setRequestProperty("User-Agent", "MemoAndroidApp/1.0")
                }
                val code = candidate.responseCode
                if (code in 300..399) {
                    val location = candidate.getHeaderField("Location")
                    candidate.disconnect()
                    if (location.isNullOrBlank()) {
                        conn = null
                        break
                    }
                    currentUrl = URL(URL(currentUrl), location).toString()
                    redirects++
                    continue
                }
                conn = candidate
                break
            }
            val activeConn = conn ?: throw IllegalStateException(
                if (isArabic) "تعذر الاتصال بخادم Vosk." else "Impossible de contacter le serveur Vosk."
            )
            if (activeConn.responseCode !in 200..299) {
                val msg = if (isArabic) {
                    "تم رفض تحميل Vosk (HTTP ${activeConn.responseCode})."
                } else {
                    "Téléchargement Vosk refusé (HTTP ${activeConn.responseCode})."
                }
                _uiState.update { it.copy(isDownloading = false, downloadProgress = null, statusMessage = msg) }
                return@withContext Result.failure(IllegalStateException(msg))
            }
            val total = activeConn.contentLengthLong
            var downloaded = 0L
            var lastReportedPct = -1
            var lastReportMs = 0L
            activeConn.inputStream.use { input ->
                FileOutputStream(zipFile).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        downloaded += read
                        if (total > 0L) {
                            val ratio = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            val pct = (ratio * 100f).toInt()
                            val nowMs = System.currentTimeMillis()
                            if (pct != lastReportedPct && (nowMs - lastReportMs >= 120L || pct >= 100)) {
                                lastReportedPct = pct
                                lastReportMs = nowMs
                                _uiState.update { it.copy(downloadProgress = ratio) }
                            }
                        }
                    }
                    out.flush()
                }
            }
            _uiState.update {
                it.copy(
                    downloadProgress = null,
                    statusMessage = if (isArabic) "جاري فك ضغط النموذج وتثبيته…" else "Décompression et vérification du modèle…",
                )
            }
            val extractedOk = extractZipSafely(zipFile)
            zipFile.delete()
            refreshInstalledState()
            if (!extractedOk || !isValidModelDir(modelDir)) {
                val msg = if (isArabic) {
                    "الأرشيف المحمّل غير مكتمل أو تالف."
                } else {
                    "L’archive téléchargée est incomplète ou invalide."
                }
                _uiState.update { it.copy(isDownloading = false, downloadProgress = null, statusMessage = msg) }
                return@withContext Result.failure(IllegalStateException(msg))
            }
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
            val detail = when (e) {
                is java.net.UnknownHostException -> if (isArabic) "انقطاع الإنترنت" else "hors ligne"
                is java.net.SocketTimeoutException -> if (isArabic) "انتهت المهلة" else "délai dépassé"
                is javax.net.ssl.SSLException -> if (isArabic) "خطأ شهادة SSL" else "certificat SSL invalide"
                else -> e.localizedMessage ?: if (isArabic) "الشبكة" else "réseau"
            }
            val msg = if (isArabic) "خطأ Vosk: $detail" else "Erreur Vosk : $detail"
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
            val ok = extractZipSafely(zipFile)
            zipFile.delete()
            refreshInstalledState()
            val valid = ok && _uiState.value.isInstalled
            _uiState.update {
                it.copy(
                    isDownloading = false,
                    statusMessage = if (valid) {
                        if (isArabic) "تم استيراد نموذج Vosk العربي." else "Modèle Vosk français importé."
                    } else {
                        if (isArabic) "أرشيف غير صالح: لم يتم العثور على نموذج Vosk." else "Archive invalide : aucun modèle Vosk détecté."
                    },
                )
            }
            if (valid) Result.success(Unit) else Result.failure(IllegalStateException(if (isArabic) "أرشيف Vosk غير صالح." else "Archive Vosk invalide."))
        } catch (e: Exception) {
            zipFile.delete()
            val msg = if (isArabic) "خطأ استيراد Vosk: ${e.localizedMessage ?: "غير معروف"}" else "Erreur import Vosk : ${e.localizedMessage ?: "inconnue"}"
            _uiState.update { it.copy(isDownloading = false, statusMessage = msg) }
            Result.failure(e)
        }
    }

    fun deleteModel() {
        stopListening()
        synchronized(modelLock) {
            runCatching { voskModel?.close() }
            voskModel = null
            modelDir.deleteRecursively()
        }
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
        val mySeq = startSessionSeq.incrementAndGet()
        return@withContext try {
            val service = synchronized(modelLock) {
                if (startSessionSeq.get() != mySeq) return@withContext false
                val model = voskModel ?: Model(modelDir.absolutePath).also { voskModel = it }
                if (startSessionSeq.get() != mySeq) return@withContext false
                val recognizer = Recognizer(model, SAMPLE_RATE)
                val candidate = SpeechService(recognizer, SAMPLE_RATE)
                val accepted = synchronized(serviceLock) {
                    if (startSessionSeq.get() != mySeq) {
                        false
                    } else {
                        speechService = candidate
                        true
                    }
                }
                if (!accepted) {
                    runCatching { candidate.shutdown() }
                    return@withContext false
                }
                candidate
            }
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
                            statusMessage = if (isArabic) {
                                "خطأ Vosk: ${e?.localizedMessage ?: "الميكروفون"}"
                            } else {
                                "Erreur Vosk : ${e?.localizedMessage ?: "micro"}"
                            },
                        )
                    }
                }

                override fun onTimeout() {
                    stopListening()
                }
            })
            true
        } catch (e: Throwable) {
            stopListening()
            _uiState.update {
                it.copy(
                    isListening = false,
                    partialText = "",
                    statusMessage = if (isArabic) {
                        "تعذر تشغيل Vosk: ${e.localizedMessage ?: "خطأ"}"
                    } else {
                        "Impossible de démarrer Vosk : ${e.localizedMessage ?: "erreur"}"
                    },
                )
            }
            false
        }
    }

    fun stopListening() {
        startSessionSeq.incrementAndGet()
        val toStop = synchronized(serviceLock) {
            speechService.also { speechService = null }
        }
        runCatching {
            toStop?.stop()
            toStop?.shutdown()
        }
        _uiState.update { it.copy(isListening = false, partialText = "") }
    }

    fun release() {
        stopListening()
        synchronized(modelLock) {
            runCatching { voskModel?.close() }
            voskModel = null
        }
    }

    private fun extractZipSafely(zipFile: File): Boolean {
        val tempDir = File(voskRoot, "extract_tmp").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val canonicalPrefix = tempDir.canonicalPath + File.separator
        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val target = File(tempDir, entry.name)
                val targetPath = target.canonicalPath
                // Guard against Zip Slip path traversal including sibling-prefix bypass
                if (targetPath != tempDir.canonicalPath && !targetPath.startsWith(canonicalPrefix)) {
                    tempDir.deleteRecursively()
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

        val sourceRoot = findModelRoot(tempDir)
        if (sourceRoot == null) {
            tempDir.deleteRecursively()
            return false
        }

        val backupDir = File(voskRoot, "${modelDir.name}.bak")
        if (backupDir.exists()) backupDir.deleteRecursively()
        val hadPrevious = modelDir.exists()
        if (hadPrevious && !modelDir.renameTo(backupDir)) {
            modelDir.deleteRecursively()
        }

        val moved = sourceRoot.renameTo(modelDir) || runCatching {
            sourceRoot.copyRecursively(modelDir, overwrite = true)
            true
        }.getOrDefault(false)

        if (!moved || !isValidModelDir(modelDir)) {
            if (modelDir.exists()) modelDir.deleteRecursively()
            if (backupDir.exists()) backupDir.renameTo(modelDir)
            tempDir.deleteRecursively()
            return false
        }

        if (backupDir.exists()) backupDir.deleteRecursively()
        tempDir.deleteRecursively()
        return true
    }

    private fun findModelRoot(dir: File, maxDepth: Int = 3): File? {
        if (isValidModelDir(dir)) return dir
        if (maxDepth <= 0) return null
        val children = dir.listFiles()?.filter { it.isDirectory }.orEmpty()
        for (child in children) {
            findModelRoot(child, maxDepth - 1)?.let { return it }
        }
        return null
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
        // Official Modern Standard Arabic Vosk model (verified HTTP 200; previous small-ar-0.22 URL returned 404)
        const val SMALL_AR_MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-ar-mgb2-0.4.zip"
        private const val SAMPLE_RATE = 16000.0f
    }
}
