package com.shroud.crossprofile.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Persisted identification record with optional low-resolution history thumbnail path.
 */
@Entity(tableName = "identifications")
data class IdentificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val personName: String,
    val sourcePlatform: String,
    val sourceUsername: String? = null,
    val destinationPlatform: String,
    val destinationUsername: String? = null,
    val destinationUrl: String? = null,
    val aiProvider: String,
    val modelId: String,
    val extractionLevel: String? = null,
    val confidence: Double,
    val outcome: String,
    val errorSummary: String? = null,
    val thumbnailPath: String? = null,
    val timestampMs: Long,
    val pipelineSnapshotJson: String? = null
)
