package com.example.llm

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

data class InstalledModel(
    val fileName: String,
    val absolutePath: String,
    val sizeBytes: Long,
)

data class DownloadState(
    val modelId: String,
    val fileName: String,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val isDownloading: Boolean = false,
    val isPaused: Boolean = false,
    val errorMessage: String? = null,
    val requiresAuth: Boolean = false,
) {
    val progressFraction: Float?
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
}

class ModelManager(private val context: Context) {
    val modelsDir: File = File(context.filesDir, "models").apply { mkdirs() }

    private val _installedModels = MutableStateFlow<List<InstalledModel>>(emptyList())
    val installedModels: StateFlow<List<InstalledModel>> = _installedModels.asStateFlow()

    private val _downloads = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadState>> = _downloads.asStateFlow()

    private val _importProgress = MutableStateFlow<String?>(null)
    val importProgress: StateFlow<String?> = _importProgress.asStateFlow()

    private val activeJobs = mutableMapOf<String, Job>()

    init {
        refreshInstalled()
    }

    fun refreshInstalled() {
        val list = modelsDir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(".litertlm", ignoreCase = true) && it.length() > 0L }
            .sortedBy { it.name.lowercase() }
            .map { InstalledModel(it.name, it.absolutePath, it.length()) }
        _installedModels.value = list

        // Expose any existing .part files so the user knows they can resume.
        val parts = modelsDir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(".part", ignoreCase = true) }
        if (parts.isNotEmpty()) {
            _downloads.update { current ->
                val mutable = current.toMutableMap()
                for (part in parts) {
                    val targetName = part.name.removeSuffix(".part")
                    val spec = LocalModelCatalog.models.find { it.fileName == targetName }
                    val key = spec?.id ?: targetName
                    if (key !in mutable) {
                        mutable[key] = DownloadState(
                            modelId = key,
                            fileName = targetName,
                            downloadedBytes = part.length(),
                            isPaused = true,
                        )
                    }
                }
                mutable
            }
        }
    }

    fun getModelFile(fileName: String?): File? {
        if (fileName.isNullOrBlank()) return null
        val f = File(modelsDir, fileName)
        return if (f.exists() && f.isFile && f.length() > 0L) f else null
    }

    suspend fun importModelFromUri(uri: Uri): Result<InstalledModel> = withContext(Dispatchers.IO) {
        try {
            val rawName = resolveDisplayName(uri) ?: "modele-${System.currentTimeMillis()}.litertlm"
            val sanitized = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val finalName = if (sanitized.endsWith(".litertlm", ignoreCase = true)) {
                sanitized
            } else {
                "$sanitized.litertlm"
            }

            val destPart = File(modelsDir, "$finalName.import.part")
            val dest = File(modelsDir, finalName)
            _importProgress.value = "Copie de $finalName…"

            val input = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException("Impossible d’ouvrir le fichier sélectionné."))
            if (modelsDir.usableSpace in 1 until (250L * 1024L * 1024L)) {
                input.close()
                return@withContext Result.failure(IllegalStateException("Espace de stockage insuffisant pour importer ce modèle."))
            }

            var copied = 0L
            input.use { src ->
                FileOutputStream(destPart).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = src.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        copied += read
                        if (copied % (4L * 1024L * 1024L) < 64L * 1024L) {
                            _importProgress.value = "Copie : ${LocalModelCatalog.formatBytes(copied)}"
                        }
                    }
                    out.flush()
                }
            }

            if (copied == 0L) {
                destPart.delete()
                return@withContext Result.failure(IllegalStateException("Le fichier sélectionné est vide."))
            }

            if (dest.exists()) dest.delete()
            if (!destPart.renameTo(dest)) {
                destPart.copyTo(dest, overwrite = true)
                destPart.delete()
            }

            refreshInstalled()
            Result.success(InstalledModel(dest.name, dest.absolutePath, dest.length()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            _importProgress.value = null
        }
    }

    suspend fun downloadModel(
        modelId: String,
        fileName: String,
        urlString: String,
        hfToken: String? = null,
    ): Result<InstalledModel> = withContext(Dispatchers.IO) {
        val partFile = File(modelsDir, "$fileName.part")
        val targetFile = File(modelsDir, fileName)
        var existingBytes = if (partFile.exists()) partFile.length() else 0L

        _downloads.update {
            it + (modelId to DownloadState(
                modelId = modelId,
                fileName = fileName,
                downloadedBytes = existingBytes,
                isDownloading = true,
                isPaused = false,
                errorMessage = null,
            ))
        }

        var conn: HttpURLConnection? = null
        try {
            val originUrl = urlString.trim()
            if (!com.example.online.NetworkUtils.isNetworkAvailable(context)) {
                val msg = "Pas de connexion Internet. Les modèles déjà installés fonctionnent hors ligne ; reconnecte-toi pour télécharger ou importe un fichier .litertlm."
                setDownloadError(modelId, fileName, existingBytes, -1L, msg)
                return@withContext Result.failure(IllegalStateException(msg))
            }
            var currentUrl = originUrl
            var redirects = 0
            while (redirects < 6) {
                val forwardAuth = !hfToken.isNullOrBlank() &&
                    com.example.online.NetworkUtils.shouldForwardAuthHeader(originUrl, currentUrl)
                conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "MemoAndroidApp/1.0")
                    if (forwardAuth) {
                        setRequestProperty("Authorization", "Bearer ${hfToken!!.trim()}")
                    }
                    if (existingBytes > 0L) {
                        setRequestProperty("Range", "bytes=$existingBytes-")
                    }
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (location.isNullOrBlank()) break
                    currentUrl = URL(URL(currentUrl), location).toString()
                    redirects++
                    continue
                }
                break
            }

            val connection = conn ?: error("Connexion impossible.")
            val code = connection.responseCode

            if (code == 401 || code == 403) {
                val msg = "Autorisation requise ($code). Accepte la licence sur Hugging Face puis ajoute ton jeton d’accès, ou importe le fichier .litertlm."
                setDownloadError(modelId, fileName, existingBytes, -1L, msg, requiresAuth = true)
                return@withContext Result.failure(IllegalStateException(msg))
            }

            if (code == 416) {
                // Already fully downloaded
                if (partFile.exists()) {
                    if (targetFile.exists()) targetFile.delete()
                    partFile.renameTo(targetFile)
                    refreshInstalled()
                    clearDownload(modelId)
                    return@withContext Result.success(InstalledModel(targetFile.name, targetFile.absolutePath, targetFile.length()))
                }
            }

            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                val msg = "Échec du téléchargement (code HTTP $code)."
                setDownloadError(modelId, fileName, existingBytes, -1L, msg)
                return@withContext Result.failure(IllegalStateException(msg))
            }

            val appendMode = code == HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L
            if (!appendMode) {
                existingBytes = 0L
            }

            val contentLength = connection.contentLengthLong
            val totalBytes = if (contentLength > 0L) {
                if (appendMode) existingBytes + contentLength else contentLength
            } else {
                -1L
            }
            if (contentLength > 0L && modelsDir.usableSpace in 1 until (contentLength + 64L * 1024L * 1024L)) {
                val msg = "Espace libre insuffisant (${LocalModelCatalog.formatBytes(modelsDir.usableSpace)} disponibles)."
                setDownloadError(modelId, fileName, existingBytes, totalBytes, msg)
                return@withContext Result.failure(IllegalStateException(msg))
            }

            var downloaded = existingBytes
            var lastUiUpdate = 0L
            connection.inputStream.use { input ->
                FileOutputStream(partFile, appendMode).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastUiUpdate >= 200L) {
                            lastUiUpdate = now
                            _downloads.update {
                                it + (modelId to DownloadState(
                                    modelId = modelId,
                                    fileName = fileName,
                                    downloadedBytes = downloaded,
                                    totalBytes = totalBytes,
                                    isDownloading = true,
                                    isPaused = false,
                                ))
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }

            clearDownload(modelId)
            refreshInstalled()
            Result.success(InstalledModel(targetFile.name, targetFile.absolutePath, targetFile.length()))
        } catch (e: CancellationException) {
            val saved = if (partFile.exists()) partFile.length() else existingBytes
            _downloads.update {
                it + (modelId to DownloadState(
                    modelId = modelId,
                    fileName = fileName,
                    downloadedBytes = saved,
                    totalBytes = _downloads.value[modelId]?.totalBytes ?: -1L,
                    isDownloading = false,
                    isPaused = true,
                ))
            }
            throw e
        } catch (e: Exception) {
            val saved = if (partFile.exists()) partFile.length() else existingBytes
            val msg = when (e) {
                is java.net.UnknownHostException -> "Connexion Internet perdue ou serveur introuvable. Reconnecte-toi pour reprendre."
                is java.net.SocketTimeoutException -> "Délai réseau dépassé. Tu peux reprendre le téléchargement."
                is javax.net.ssl.SSLException -> "Erreur de certificat/autorité SSL. Vérifie que la date et l’heure du téléphone sont automatiques."
                else -> "Téléchargement interrompu : ${e.localizedMessage ?: "erreur réseau"}. Tu peux reprendre."
            }
            setDownloadError(modelId, fileName, saved, _downloads.value[modelId]?.totalBytes ?: -1L, msg)
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    fun registerJob(modelId: String, job: Job) {
        activeJobs[modelId]?.cancel()
        activeJobs[modelId] = job
    }

    fun pauseDownload(modelId: String) {
        activeJobs.remove(modelId)?.cancel()
    }

    fun cancelAndDeletePartial(modelId: String, fileName: String) {
        activeJobs.remove(modelId)?.cancel()
        File(modelsDir, "$fileName.part").delete()
        clearDownload(modelId)
    }

    fun deleteInstalledModel(fileName: String): Boolean {
        val file = File(modelsDir, fileName)
        val ok = if (file.exists()) file.delete() else false
        refreshInstalled()
        return ok
    }

    private fun setDownloadError(
        modelId: String,
        fileName: String,
        downloaded: Long,
        total: Long,
        msg: String,
        requiresAuth: Boolean = false,
    ) {
        _downloads.update {
            it + (modelId to DownloadState(
                modelId = modelId,
                fileName = fileName,
                downloadedBytes = downloaded,
                totalBytes = total,
                isDownloading = false,
                isPaused = downloaded > 0L,
                errorMessage = msg,
                requiresAuth = requiresAuth,
            ))
        }
    }

    private fun clearDownload(modelId: String) {
        _downloads.update { it - modelId }
        activeJobs.remove(modelId)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }
}
