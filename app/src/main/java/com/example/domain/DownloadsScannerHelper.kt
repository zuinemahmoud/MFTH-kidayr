package com.example.domain

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.util.Locale

data class DownloadedFileInfo(
    val name: String,
    val sizeBytes: Long,
    val modifiedMs: Long,
    val mimeType: String,
    val uriString: String,
    val source: String,
)

data class DownloadsScanResult(
    val files: List<DownloadedFileInfo>,
    val hasSafFolderLinked: Boolean,
)

object DownloadsScannerHelper {

    fun scanDownloads(
        context: Context,
        downloadsFolderUri: String?,
        queryFilter: String? = null,
        maxResults: Int = 60,
    ): DownloadsScanResult {
        val seenNames = HashSet<String>()
        val collected = mutableListOf<DownloadedFileInfo>()
        var hasSaf = false

        // 1. Scan persisted SAF Downloads tree if user granted folder access once (covers browser & external downloads cleanly)
        if (!downloadsFolderUri.isNullOrBlank()) {
            runCatching {
                val treeUri = Uri.parse(downloadsFolderUri)
                val root = DocumentFile.fromTreeUri(context, treeUri)
                if (root != null && root.canRead()) {
                    hasSaf = true
                    root.listFiles()
                        .asSequence()
                        .filter { it.isFile && !it.name.isNullOrBlank() }
                        .sortedByDescending { it.lastModified() }
                        .take(maxResults)
                        .forEach { doc ->
                            val name = doc.name ?: return@forEach
                            if (seenNames.add(name.lowercase())) {
                                collected.add(
                                    DownloadedFileInfo(
                                        name = name,
                                        sizeBytes = doc.length().coerceAtLeast(0L),
                                        modifiedMs = doc.lastModified(),
                                        mimeType = doc.type ?: guessMimeType(name),
                                        uriString = doc.uri.toString(),
                                        source = "SAF",
                                    )
                                )
                            }
                        }
                }
            }
        }

        // 2. Also query zero-permission MediaStore.Downloads (API 29+ / minSdk 31)
        runCatching {
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL)
            val projection = arrayOf(
                MediaStore.Downloads._ID,
                MediaStore.Downloads.DISPLAY_NAME,
                MediaStore.Downloads.SIZE,
                MediaStore.Downloads.DATE_MODIFIED,
                MediaStore.Downloads.MIME_TYPE,
            )
            val sortOrder = "${MediaStore.Downloads.DATE_MODIFIED} DESC"
            context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.MIME_TYPE)

                while (cursor.moveToNext() && collected.size < maxResults) {
                    val name = cursor.getString(nameCol)?.trim().orEmpty()
                    if (name.isEmpty()) continue
                    if (!seenNames.add(name.lowercase())) continue
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(collection, id)
                    val size = cursor.getLong(sizeCol).coerceAtLeast(0L)
                    val modSec = cursor.getLong(modCol).coerceAtLeast(0L)
                    val mime = cursor.getString(mimeCol)?.takeIf { it.isNotBlank() } ?: guessMimeType(name)
                    collected.add(
                        DownloadedFileInfo(
                            name = name,
                            sizeBytes = size,
                            modifiedMs = modSec * 1000L,
                            mimeType = mime,
                            uriString = uri.toString(),
                            source = "MediaStore",
                        )
                    )
                }
            }
        }

        val sorted = collected.sortedByDescending { it.modifiedMs }
        val cleanFilter = queryFilter?.trim().orEmpty()
        val filtered = if (cleanFilter.isBlank()) {
            sorted
        } else {
            val normFilter = FrenchDateParser.normalize(cleanFilter)
            sorted.filter { file ->
                val normName = FrenchDateParser.normalize(file.name)
                normName.contains(normFilter) || file.name.contains(cleanFilter, ignoreCase = true)
            }
        }

        return DownloadsScanResult(
            files = filtered,
            hasSafFolderLinked = hasSaf,
        )
    }

    fun formatScanSummary(
        scan: DownloadsScanResult,
        filterQuery: String? = null,
        isArabic: Boolean = false,
    ): String {
        val files = scan.files
        if (files.isEmpty()) {
            return if (!filterQuery.isNullOrBlank()) {
                if (isArabic) {
                    "لم أجد ملفات تطابق « $filterQuery » في التنزيلات." +
                        if (!scan.hasSafFolderLinked) " اربط مجلد Download من الإعدادات لفحص كل الملفات." else ""
                } else {
                    "Aucun fichier trouvé pour « $filterQuery » dans Téléchargements." +
                        if (!scan.hasSafFolderLinked) " Tu peux lier le dossier Download dans Réglages pour scanner tous les fichiers." else ""
                }
            } else {
                if (isArabic) {
                    if (scan.hasSafFolderLinked) {
                        "مجلد التنزيلات فارغ حالياً."
                    } else {
                        "لا توجد ملفات ظاهرة بعد في التنزيلات. اربط مجلد Download مرة واحدة من الإعدادات لفحص كل التنزيلات."
                    }
                } else {
                    if (scan.hasSafFolderLinked) {
                        "Ton dossier Téléchargements est vide."
                    } else {
                        "Aucun fichier visible via MediaStore seul. Lie ton dossier Download une fois dans Réglages pour scanner tous tes téléchargements."
                    }
                }
            }
        }

        val top = files.take(6)
        val lines = top.joinToString("\n") { f ->
            val sizeStr = formatBytes(f.sizeBytes)
            val dateStr = if (f.modifiedMs > 0L) FrenchDateParser.formatDayMonth(f.modifiedMs) else ""
            val meta = listOf(sizeStr, dateStr).filter { it.isNotBlank() }.joinToString(" · ")
            "• ${f.name} ($meta)"
        }
        val extra = if (files.size > top.size) {
            if (isArabic) "\n… و ${files.size - top.size} ملفات أخرى." else "\n… et ${files.size - top.size} autre(s) fichier(s)."
        } else ""
        val hint = if (!scan.hasSafFolderLinked) {
            if (isArabic) "\n(نصيحة: اربط مجلد Download في الإعدادات لرؤية كافة الملفات)" else "\n(Astuce : lie le dossier Download dans Réglages pour scanner tout le dossier)"
        } else ""

        return if (isArabic) {
            "التنزيلات (${files.size} ملف):\n$lines$extra$hint"
        } else {
            "Téléchargements (${files.size} fichier${if (files.size > 1) "s" else ""}) :\n$lines$extra$hint"
        }
    }

    fun openDownloadedFile(
        context: Context,
        file: DownloadedFileInfo,
        isArabic: Boolean = false,
    ): Pair<Boolean, String> {
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(file.uriString), file.mimeType)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true to (if (isArabic) "أفتح « ${file.name} »." else "J’ouvre « ${file.name} ».")
        } catch (e: Exception) {
            false to (if (isArabic) "لا يوجد تطبيق لفتح « ${file.name} »." else "Aucune application disponible pour ouvrir « ${file.name} ».")
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes o"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.FRANCE, "%.0f Ko", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.FRANCE, "%.1f Mo", mb)
        return String.format(Locale.FRANCE, "%.2f Go", mb / 1024.0)
    }

    fun guessMimeType(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "pdf" -> "application/pdf"
            "jpg", "jpeg", "png", "webp", "gif" -> "image/*"
            "mp3", "wav", "m4a", "ogg", "flac" -> "audio/*"
            "mp4", "mkv", "webm" -> "video/*"
            "txt", "md", "csv", "json" -> "text/*"
            "zip" -> "application/zip"
            else -> "*/*"
        }
    }
}
