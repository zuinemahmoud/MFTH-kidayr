package com.example.data

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.PrimaryKey

@Entity(tableName = "notes")
data class MemoNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val category: String,
    val tags: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val reminderAt: Long? = null,
    val isPinned: Boolean = false,
    val isPrivate: Boolean = false,
    val isDeleted: Boolean = false,
    val deletedAt: Long? = null,
    val colorKey: String = "yellow",
    val recurrenceRule: String = "NONE", // "NONE", "DAILY", "WEEKLY"
) {
    fun tagList(): List<String> =
        tags.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
}

@Fts4(contentEntity = MemoNoteEntity::class)
@Entity(tableName = "notes_fts")
data class MemoNoteFtsEntity(
    val title: String,
    val content: String,
    val category: String,
    val tags: String,
)

@Entity(tableName = "chat_threads")
data class ChatThreadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "journal")
data class JournalEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val speaker: String, // "USER" or "MEMO"
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val source: String = "Local",
    val linkedNoteId: Long? = null,
    val isPrivate: Boolean = false,
    val threadId: Long = 1L,
)

@Entity(tableName = "categories")
data class CustomCategoryEntity(
    @PrimaryKey val name: String,
    val colorKey: String,
    val isDefault: Boolean = false,
    val sortOrder: Int = 100,
)

object DefaultCategories {
    val items = listOf(
        CustomCategoryEntity("Idées", "yellow", isDefault = true, sortOrder = 0),
        CustomCategoryEntity("Tâches", "mint", isDefault = true, sortOrder = 1),
        CustomCategoryEntity("Rendez-vous", "blue", isDefault = true, sortOrder = 2),
        CustomCategoryEntity("Personnes", "peach", isDefault = true, sortOrder = 3),
        CustomCategoryEntity("Achats", "lavender", isDefault = true, sortOrder = 4),
        CustomCategoryEntity("Divers", "sand", isDefault = true, sortOrder = 5),
    )

    fun colorKeyFor(name: String): String =
        items.find { it.name.equals(name, ignoreCase = true) }?.colorKey ?: "sand"
}
