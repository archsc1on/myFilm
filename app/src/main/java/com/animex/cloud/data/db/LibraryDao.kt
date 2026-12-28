package com.animex.cloud.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {
    @Query("SELECT * FROM library ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<LibraryEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM library WHERE url = :url)")
    fun observeIsSaved(url: String): Flow<Boolean>

    @Query("SELECT * FROM library WHERE url = :url LIMIT 1")
    suspend fun find(url: String): LibraryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: LibraryEntity)

    @Query("DELETE FROM library WHERE url = :url")
    suspend fun delete(url: String)
}
