package com.shroud.crossprofile.data.repository

import com.shroud.crossprofile.core.model.AIProviderType
import com.shroud.crossprofile.core.model.IdentificationOutcome
import com.shroud.crossprofile.core.model.SocialPlatform
import com.shroud.crossprofile.core.util.ImageUtils
import com.shroud.crossprofile.data.db.IdentificationDao
import com.shroud.crossprofile.data.db.IdentificationEntity
import kotlinx.coroutines.flow.Flow

class HistoryRepository(private val dao: IdentificationDao) {

    fun observeAll(): Flow<List<IdentificationEntity>> = dao.observeAll()

    fun observeRecent(limit: Int = 5): Flow<List<IdentificationEntity>> = dao.observeRecent(limit)

    fun search(query: String): Flow<List<IdentificationEntity>> {
        val cleaned = query.trim()
        return if (cleaned.isEmpty()) dao.observeAll() else dao.search(cleaned)
    }

    suspend fun record(
        personName: String,
        sourcePlatform: SocialPlatform,
        sourceUsername: String?,
        destinationPlatform: SocialPlatform,
        destinationUsername: String?,
        destinationUrl: String?,
        provider: AIProviderType,
        modelId: String,
        extractionLevel: String?,
        confidence: Double,
        outcome: IdentificationOutcome,
        errorSummary: String? = null,
        thumbnailPath: String? = null,
        destinationPlatformKey: String = destinationPlatform.name,
        pipelineSnapshotJson: String? = null
    ): Long = dao.insert(
        IdentificationEntity(
            personName = personName.ifBlank { "Unknown profile" },
            sourcePlatform = sourcePlatform.name,
            sourceUsername = sourceUsername,
            destinationPlatform = destinationPlatformKey,
            destinationUsername = destinationUsername,
            destinationUrl = destinationUrl,
            aiProvider = provider.name,
            modelId = modelId,
            extractionLevel = extractionLevel,
            confidence = confidence.coerceIn(0.0, 1.0),
            outcome = outcome.name,
            errorSummary = errorSummary,
            thumbnailPath = thumbnailPath,
            timestampMs = System.currentTimeMillis(),
            pipelineSnapshotJson = pipelineSnapshotJson
        )
    )

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun deleteEntrySafely(entry: IdentificationEntity) {
        dao.deleteById(entry.id)
        val path = entry.thumbnailPath
        if (!path.isNullOrBlank() && dao.countByThumbnailPath(path) == 0) {
            ImageUtils.deleteFileQuietly(path)
        }
    }

    suspend fun deleteGroupSafely(entries: List<IdentificationEntity>) {
        if (entries.isEmpty()) return
        dao.deleteByIds(entries.map { it.id })
        entries.mapNotNull { it.thumbnailPath?.takeIf(String::isNotBlank) }.distinct().forEach { path ->
            if (dao.countByThumbnailPath(path) == 0) {
                ImageUtils.deleteFileQuietly(path)
            }
        }
    }

    suspend fun clearAll() = dao.deleteAll()
}
