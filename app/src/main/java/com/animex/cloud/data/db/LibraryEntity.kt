package com.animex.cloud.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "library")
data class LibraryEntity(
    @PrimaryKey val url: String,
    val title: String,
    val posterUrl: String?,
    val sourceName: String,
    val addedAt: Long,
)
