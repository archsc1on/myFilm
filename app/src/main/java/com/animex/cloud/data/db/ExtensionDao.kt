package com.animex.cloud.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ExtensionDao {
    @Query("SELECT * FROM extension_repos ORDER BY addedAt DESC")
    fun observeRepos(): Flow<List<ExtensionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRepo(repo: ExtensionEntity)

    @Query("DELETE FROM extension_repos WHERE repoUrl = :repoUrl")
    suspend fun deleteRepo(repoUrl: String)

    @Query("SELECT * FROM installed_plugins ORDER BY installedAt DESC")
    fun observeInstalledPlugins(): Flow<List<InstalledPluginEntity>>

    @Query("SELECT * FROM installed_plugins ORDER BY installedAt DESC")
    suspend fun getInstalledPlugins(): List<InstalledPluginEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlugin(plugin: InstalledPluginEntity)

    @Query("DELETE FROM installed_plugins WHERE id = :pluginId")
    suspend fun deletePlugin(pluginId: String)
}
