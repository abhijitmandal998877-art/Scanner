package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scanned_documents")
data class ScannedDocument(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val filePath: String,
    val pdfFilePath: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val originalSizeKB: Double,
    val compressedSizeKB: Double,
    val targetRange: String,
    val isBothSides: Boolean
)
