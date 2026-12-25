package com.example.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transcripts")
data class TranscriptEntity(
    @PrimaryKey
    val messageId: String,
    val transcriptText: String? = null,
    val transcriptLanguage: String? = null,
    val translatedText: String? = null,
    val translatedFromLang: String? = null,
    val translatedToLang: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)
