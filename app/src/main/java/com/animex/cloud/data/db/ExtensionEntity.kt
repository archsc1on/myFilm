package com.animex.cloud.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "extension_repos")
data class ExtensionEntity(
    @PrimaryKey val repoUrl: String,
    val name: String,
    val addedAt: Long,
)

@Entity(tableName = "installed_plugins", indices = [Index(value = ["repoUrl"])])
data class InstalledPluginEntity(
    @PrimaryKey val id: String,
    val name: String,
    val version: Int,
    val repoUrl: String,
    val fileName: String,
    val installedAt: Long,
)
