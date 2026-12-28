package com.animex.cloud.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "history", indices = [Index(value = ["updatedAt"])])
data class HistoryEntity(
    @PrimaryKey val episodeUrl: String,
    val mediaUrl: String,
    val mediaTitle: String,
    val posterUrl: String?,
    val sourceName: String,
    val episodeTitle: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
)
