package com.shroud.crossprofile.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface IdentificationDao {

    @Query("SELECT * FROM identifications ORDER BY timestampMs DESC")
    fun observeAll(): Flow<List<IdentificationEntity>>

    @Query("SELECT * FROM identifications ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<IdentificationEntity>>

    @Query(
        """
        SELECT * FROM identifications
        WHERE personName LIKE '%' || :query || '%'
           OR COALESCE(sourceUsername, '') LIKE '%' || :query || '%'
           OR COALESCE(destinationUsername, '') LIKE '%' || :query || '%'
           OR sourcePlatform LIKE '%' || :query || '%'
           OR destinationPlatform LIKE '%' || :query || '%'
           OR COALESCE(pipelineSnapshotJson, '') LIKE '%' || :query || '%'
        ORDER BY timestampMs DESC
        """
    )
    fun search(query: String): Flow<List<IdentificationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: IdentificationEntity): Long

    @Query("SELECT COUNT(*) FROM identifications WHERE thumbnailPath = :path")
    suspend fun countByThumbnailPath(path: String): Int

    @Query("DELETE FROM identifications WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM identifications WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM identifications")
    suspend fun deleteAll()
}
