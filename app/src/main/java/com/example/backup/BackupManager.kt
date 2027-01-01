package com.example.backup

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.example.data.CustomCategoryEntity
import com.example.data.JournalEntryEntity
import com.example.data.MemoNoteEntity
import com.example.data.MemoRepository
import com.example.domain.FrenchDateParser
import com.example.domain.LearnedFact
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportResult(
    val success: Boolean,
    val message: String,
    val noteCount: Int = 0,
    val journalCount: Int = 0,
)

data class ImportResult(
    val success: Boolean,
    val message: String,
    val notesImported: Int = 0,
    val journalImported: Int = 0,
    val factsImported: Int = 0,
    val needsPassphrase: Boolean = false,
)

class BackupManager(
    private val context: Context,
    private val repository: MemoRepository,
) {
    suspend fun exportToFolder(
        folderUri: Uri,
        includeDatedSnapshot: Boolean = false,
        assistantName: String = "Mémo",
        learnedFacts: List<LearnedFact> = emptyList(),
    ): ExportResult =
        withContext(Dispatchers.IO) {
            try {
                val tree = DocumentFile.fromTreeUri(context, folderUri)
                    ?: return@withContext ExportResult(false, "Dossier de sauvegarde inaccessible. Choisis-le à nouveau.")

                if (!tree.canWrite()) {
                    return@withContext ExportResult(false, "Impossible d’écrire dans ce dossier. Vérifie l’autorisation.")
                }

                val notes = repository.getAllNotesSync()
                val journal = repository.getAllJournalSync()
                val categories = repository.getAllCategoriesSync()
                val threads = repository.getAllThreadsSync()
                val now = System.currentTimeMillis()
                val cleanName = assistantName.trim().ifBlank { "Mémo" }

                val jsonPayload = buildJson(notes, journal, categories, threads, learnedFacts, now, cleanName)
                val markdownPayload = buildMarkdown(notes, journal, now, cleanName)

                writeTextFile(tree, "memo-sauvegarde.json", "application/json", jsonPayload)
                writeTextFile(tree, "memo-fiches.md", "text/markdown", markdownPayload)

                if (includeDatedSnapshot) {
                    val dayStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
                    writeTextFile(tree, "memo-sauvegarde-$dayStamp.json", "application/json", jsonPayload)
                }

                ExportResult(
                    success = true,
                    message = "Export réussi : ${notes.size} fiche(s) et ${journal.size} échange(s) (JSON + Markdown).",
                    noteCount = notes.size,
                    journalCount = journal.size,
                )
            } catch (e: Exception) {
                ExportResult(false, "Erreur lors de l’export : ${e.localizedMessage ?: "inconnue"}")
            }
        }

    suspend fun exportEncryptedToFolder(
        folderUri: Uri,
        passphrase: String,
        assistantName: String = "Mémo",
        learnedFacts: List<LearnedFact> = emptyList(),
    ): ExportResult =
        withContext(Dispatchers.IO) {
            try {
                if (passphrase.length < 6) {
                    return@withContext ExportResult(false, "Le mot de passe doit contenir au moins 6 caractères.")
                }
                val tree = DocumentFile.fromTreeUri(context, folderUri)
                    ?: return@withContext ExportResult(false, "Dossier de sauvegarde inaccessible. Choisis-le à nouveau.")
                if (!tree.canWrite()) {
                    return@withContext ExportResult(false, "Impossible d’écrire dans ce dossier. Vérifie l’autorisation.")
                }

                val notes = repository.getAllNotesSync()
                val journal = repository.getAllJournalSync()
                val categories = repository.getAllCategoriesSync()
                val threads = repository.getAllThreadsSync()
                val now = System.currentTimeMillis()
                val cleanName = assistantName.trim().ifBlank { "Mémo" }

                val plainJson = buildJson(notes, journal, categories, threads, learnedFacts, now, cleanName)
                val encryptedEnvelope = BackupCrypto.encrypt(plainJson, passphrase)
                val dayStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
                writeTextFile(tree, "memo-sauvegarde-chiffree-$dayStamp.memoenc.json", "application/json", encryptedEnvelope)

                ExportResult(
                    success = true,
                    message = "Sauvegarde chiffrée (AES-256-GCM) créée : ${notes.size} fiche(s), ${journal.size} échange(s), ${learnedFacts.size} souvenir(s).",
                    noteCount = notes.size,
                    journalCount = journal.size,
                )
            } catch (e: Exception) {
                ExportResult(false, "Erreur lors du chiffrement : ${e.localizedMessage ?: "inconnue"}")
            }
        }

    suspend fun importFromFile(
        fileUri: Uri,
        passphrase: String? = null,
        onRestoreLearnedFact: (suspend (String, String) -> Boolean)? = null,
    ): ImportResult =
        withContext(Dispatchers.IO) {
            try {
                val raw = context.contentResolver.openInputStream(fileUri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: return@withContext ImportResult(false, "Impossible de lire le fichier sélectionné.")

                val jsonRaw = if (BackupCrypto.isEncryptedEnvelope(raw)) {
                    if (passphrase.isNullOrEmpty()) {
                        return@withContext ImportResult(
                            success = false,
                            message = "Sauvegarde chiffrée détectée. Entre le mot de passe pour restaurer.",
                            needsPassphrase = true,
                        )
                    }
                    BackupCrypto.decrypt(raw, passphrase).getOrElse { err ->
                        return@withContext ImportResult(
                            success = false,
                            message = err.localizedMessage ?: "Mot de passe incorrect ou fichier altéré.",
                        )
                    }
                } else {
                    raw
                }

                val root = JSONObject(jsonRaw)
                val categoriesArr = root.optJSONArray("categories") ?: JSONArray()
                for (i in 0 until categoriesArr.length()) {
                    val obj = categoriesArr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    val colorKey = obj.optString("colorKey", "sand")
                    val isDefault = obj.optBoolean("isDefault", false)
                    if (name.isNotEmpty() && !isDefault) {
                        repository.addCategory(name, colorKey)
                    }
                }

                val existingNotes = repository.getAllNotesSync()
                    .map { "${it.title}|${it.createdAt}" }
                    .toMutableSet()

                val notesArr = root.optJSONArray("notes") ?: JSONArray()
                var importedNotes = 0
                for (i in 0 until notesArr.length()) {
                    val obj = notesArr.optJSONObject(i) ?: continue
                    val title = obj.optString("title", "Sans titre")
                    val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    val key = "$title|$createdAt"
                    if (key in existingNotes) continue

                    val reminderAt = if (obj.isNull("reminderAt")) null else obj.optLong("reminderAt").takeIf { it > 0L }
                    val deletedAt = if (obj.isNull("deletedAt")) null else obj.optLong("deletedAt").takeIf { it > 0L }

                    repository.saveNote(
                        MemoNoteEntity(
                            title = title,
                            content = obj.optString("content", ""),
                            category = obj.optString("category", "Divers"),
                            tags = obj.optString("tags", ""),
                            createdAt = createdAt,
                            updatedAt = obj.optLong("updatedAt", createdAt),
                            reminderAt = reminderAt,
                            isPinned = obj.optBoolean("isPinned", false),
                            isPrivate = obj.optBoolean("isPrivate", false),
                            isDeleted = obj.optBoolean("isDeleted", false),
                            deletedAt = deletedAt,
                            colorKey = obj.optString("colorKey", "yellow"),
                            recurrenceRule = obj.optString("recurrenceRule", "NONE").ifBlank { "NONE" },
                        )
                    )
                    existingNotes.add(key)
                    importedNotes++
                }

                // Restore conversation threads (v2 backup format; v1 falls back cleanly to default thread)
                val threadIdMap = mutableMapOf<Long, Long>()
                val defaultThreadId = repository.ensureDefaultThread()
                val existingThreadsByKey = repository.getAllThreadsSync()
                    .associateBy { "${it.title}|${it.createdAt}" }
                    .toMutableMap()
                val threadsArr = root.optJSONArray("threads") ?: JSONArray()
                for (i in 0 until threadsArr.length()) {
                    val obj = threadsArr.optJSONObject(i) ?: continue
                    val oldId = obj.optLong("id", MemoRepository.DEFAULT_THREAD_ID)
                    val title = obj.optString("title", "Discussion").trim().ifBlank { "Discussion" }
                    val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    val updatedAt = obj.optLong("updatedAt", createdAt)
                    val key = "$title|$createdAt"
                    val existing = existingThreadsByKey[key]
                    val newId = if (oldId == MemoRepository.DEFAULT_THREAD_ID) {
                        defaultThreadId
                    } else if (existing != null) {
                        existing.id
                    } else {
                        val createdId = repository.createThreadWithTimestamps(title, createdAt, updatedAt)
                        existingThreadsByKey[key] = com.example.data.ChatThreadEntity(createdId, title, createdAt, updatedAt)
                        createdId
                    }
                    threadIdMap[oldId] = newId
                }

                val existingJournal = repository.getAllJournalSync()
                    .map { "${it.speaker}|${it.timestamp}|${it.text}" }
                    .toMutableSet()

                val journalArr = root.optJSONArray("journal") ?: JSONArray()
                var importedJournal = 0
                for (i in 0 until journalArr.length()) {
                    val obj = journalArr.optJSONObject(i) ?: continue
                    val speaker = obj.optString("speaker", "USER")
                    val text = obj.optString("text", "")
                    val ts = obj.optLong("timestamp", System.currentTimeMillis())
                    val key = "$speaker|$ts|$text"
                    if (key in existingJournal || text.isBlank()) continue
                    val oldThreadId = obj.optLong("threadId", MemoRepository.DEFAULT_THREAD_ID)
                    val mappedThreadId = threadIdMap[oldThreadId] ?: defaultThreadId

                    repository.addJournalEntry(
                        speaker = speaker,
                        text = text,
                        source = obj.optString("source", "Local"),
                        linkedNoteId = null,
                        isPrivate = obj.optBoolean("isPrivate", false),
                        timestamp = ts,
                        threadId = mappedThreadId,
                    )
                    existingJournal.add(key)
                    importedJournal++
                }

                var importedFacts = 0
                if (onRestoreLearnedFact != null) {
                    val factsArr = root.optJSONArray("learnedMemory") ?: JSONArray()
                    for (i in 0 until factsArr.length()) {
                        val obj = factsArr.optJSONObject(i) ?: continue
                        val factText = obj.optString("fact", "").trim()
                        val factCat = obj.optString("category", "Préférences").ifBlank { "Préférences" }
                        if (factText.isNotEmpty() && onRestoreLearnedFact(factText, factCat)) {
                            importedFacts++
                        }
                    }
                }

                val factsSuffix = if (importedFacts > 0) " et $importedFacts souvenir(s)" else ""
                ImportResult(
                    success = true,
                    message = "Import terminé : $importedNotes nouvelle(s) fiche(s), $importedJournal échange(s)$factsSuffix restaurés.",
                    notesImported = importedNotes,
                    journalImported = importedJournal,
                    factsImported = importedFacts,
                )
            } catch (e: Exception) {
                ImportResult(false, "Fichier JSON invalide ou illisible : ${e.localizedMessage ?: "erreur"}")
            }
        }

    private fun writeTextFile(tree: DocumentFile, fileName: String, mimeType: String, content: String) {
        val existing = tree.findFile(fileName)
        val target = existing ?: tree.createFile(mimeType, fileName)
            ?: error("Impossible de créer $fileName")

        context.contentResolver.openOutputStream(target.uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use {
            it.write(content)
        } ?: error("Impossible d’écrire dans $fileName")
    }

    private fun buildJson(
        notes: List<MemoNoteEntity>,
        journal: List<JournalEntryEntity>,
        categories: List<CustomCategoryEntity>,
        threads: List<com.example.data.ChatThreadEntity>,
        learnedFacts: List<LearnedFact>,
        exportedAt: Long,
        assistantName: String,
    ): String {
        val root = JSONObject()
        root.put("app", assistantName)
        root.put("formatVersion", 3)
        root.put("exportedAt", exportedAt)
        root.put("exportedAtReadable", FrenchDateParser.formatShortDate(exportedAt))

        val catArr = JSONArray()
        for (c in categories) {
            catArr.put(
                JSONObject()
                    .put("name", c.name)
                    .put("colorKey", c.colorKey)
                    .put("isDefault", c.isDefault)
            )
        }
        root.put("categories", catArr)

        val threadsArr = JSONArray()
        for (t in threads) {
            threadsArr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("createdAt", t.createdAt)
                    .put("updatedAt", t.updatedAt)
            )
        }
        root.put("threads", threadsArr)

        val notesArr = JSONArray()
        for (n in notes) {
            notesArr.put(
                JSONObject()
                    .put("id", n.id)
                    .put("title", n.title)
                    .put("content", n.content)
                    .put("category", n.category)
                    .put("tags", n.tags)
                    .put("createdAt", n.createdAt)
                    .put("updatedAt", n.updatedAt)
                    .put("reminderAt", n.reminderAt ?: JSONObject.NULL)
                    .put("isPinned", n.isPinned)
                    .put("isPrivate", n.isPrivate)
                    .put("isDeleted", n.isDeleted)
                    .put("deletedAt", n.deletedAt ?: JSONObject.NULL)
                    .put("colorKey", n.colorKey)
                    .put("recurrenceRule", n.recurrenceRule)
            )
        }
        root.put("notes", notesArr)

        val journalArr = JSONArray()
        for (j in journal) {
            journalArr.put(
                JSONObject()
                    .put("id", j.id)
                    .put("speaker", j.speaker)
                    .put("text", j.text)
                    .put("timestamp", j.timestamp)
                    .put("source", j.source)
                    .put("isPrivate", j.isPrivate)
                    .put("threadId", j.threadId)
            )
        }
        root.put("journal", journalArr)

        val factsArr = JSONArray()
        for (f in learnedFacts) {
            factsArr.put(
                JSONObject()
                    .put("id", f.id)
                    .put("fact", f.fact)
                    .put("category", f.category)
                    .put("createdAt", f.createdAt)
            )
        }
        root.put("learnedMemory", factsArr)

        return root.toString(2)
    }

    private fun buildMarkdown(
        notes: List<MemoNoteEntity>,
        journal: List<JournalEntryEntity>,
        exportedAt: Long,
        assistantName: String,
    ): String {
        val sb = StringBuilder()
        sb.appendLine("# $assistantName — Sauvegarde")
        sb.appendLine()
        sb.appendLine("_Exporté le ${FrenchDateParser.formatShortDate(exportedAt)}_")
        sb.appendLine()

        val active = notes.filter { !it.isDeleted }.sortedWith(
            compareBy<MemoNoteEntity> { it.category }.thenByDescending { it.isPinned }.thenByDescending { it.updatedAt }
        )

        if (active.isEmpty()) {
            sb.appendLine("_Aucune fiche active._")
            sb.appendLine()
        } else {
            val grouped = active.groupBy { it.category }
            for ((category, groupNotes) in grouped) {
                sb.appendLine("## $category")
                sb.appendLine()
                for (note in groupNotes) {
                    val badges = buildList {
                        if (note.isPinned) add("Épinglée")
                        if (note.isPrivate) add("Privée")
                    }.joinToString(" · ")
                    val suffix = if (badges.isNotEmpty()) " ($badges)" else ""
                    sb.appendLine("### ${note.title}$suffix")
                    sb.appendLine("- **Créée le :** ${FrenchDateParser.formatShortDate(note.createdAt)}")
                    if (note.tags.isNotBlank()) {
                        sb.appendLine("- **Tags :** ${note.tags}")
                    }
                    note.reminderAt?.let { rem ->
                        val recSuffix = when (note.recurrenceRule.uppercase()) {
                            "DAILY" -> " (chaque jour)"
                            "WEEKLY" -> " (chaque semaine)"
                            else -> ""
                        }
                        sb.appendLine("- **Rappel :** ${FrenchDateParser.formatShortDate(rem)}$recSuffix")
                    }
                    sb.appendLine()
                    sb.appendLine(note.content)
                    sb.appendLine()
                    sb.appendLine("---")
                    sb.appendLine()
                }
            }
        }

        val trashed = notes.filter { it.isDeleted }
        if (trashed.isNotEmpty()) {
            sb.appendLine("## Corbeille (${trashed.size})")
            sb.appendLine()
            for (note in trashed) {
                sb.appendLine("- **${note.title}** (${note.category}) — ${note.content.replace("\n", " ").take(120)}")
            }
            sb.appendLine()
        }

        sb.appendLine("## Journal (${journal.size} échanges)")
        sb.appendLine()
        for (entry in journal.takeLast(200)) {
            val who = if (entry.speaker == "USER") "Moi" else "$assistantName (${entry.source})"
            sb.appendLine("- **${FrenchDateParser.formatShortDate(entry.timestamp)} — $who :** ${entry.text}")
        }

        return sb.toString()
    }
}
