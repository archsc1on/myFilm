package com.animex.cloud.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY updatedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE episodeUrl = :episodeUrl LIMIT 1")
    suspend fun find(episodeUrl: String): HistoryEntity?

    @Query("SELECT * FROM history WHERE mediaUrl = :mediaUrl ORDER BY updatedAt DESC LIMIT 1")
    suspend fun latestForMedia(mediaUrl: String): HistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: HistoryEntity)

    @Query("DELETE FROM history WHERE episodeUrl = :episodeUrl")
    suspend fun delete(episodeUrl: String)

    @Query("DELETE FROM history")
    suspend fun clear()
}
