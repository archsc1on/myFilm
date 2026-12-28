package com.animex.cloud.data.repository

import com.animex.cloud.core.cloudstream.Episode
import com.animex.cloud.core.cloudstream.MediaItem
import com.animex.cloud.core.cloudstream.util.runSuspendCatching
import com.animex.cloud.data.db.HistoryDao
import com.animex.cloud.data.db.HistoryEntity
import com.animex.cloud.data.db.LibraryDao
import com.animex.cloud.data.db.LibraryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class LibraryRepository(
    private val libraryDao: LibraryDao,
    private val historyDao: HistoryDao,
) {
    val favorites: Flow<List<LibraryEntity>> = libraryDao.observeAll()

    val history: Flow<List<HistoryEntity>> = historyDao.observeRecent(HISTORY_LIMIT)

    val continueWatching: Flow<List<HistoryEntity>> = history.map { entries ->
        entries.filter { it.positionMs > 0 && (it.durationMs <= 0 || it.positionMs < it.durationMs) }
    }

    fun observeIsSaved(url: String): Flow<Boolean> = libraryDao.observeIsSaved(url)

    suspend fun toggleFavorite(item: MediaItem): Result<Boolean> = runSuspendCatching {
        if (libraryDao.find(item.url) != null) {
            libraryDao.delete(item.url)
            false
        } else {
            libraryDao.upsert(
                LibraryEntity(
                    url = item.url,
                    title = item.title,
                    posterUrl = item.posterUrl?.takeIf { it.startsWith("https://") },
                    sourceName = item.sourceName,
                    addedAt = System.currentTimeMillis(),
                ),
            )
            true
        }
    }

    suspend fun removeFavorite(url: String): Result<Unit> = runSuspendCatching {
        libraryDao.delete(url)
    }

    suspend fun saveProgress(
        episode: Episode,
        media: MediaItem,
        positionMs: Long,
        durationMs: Long,
        updatedAt: Long = System.currentTimeMillis(),
    ): Result<Unit> = runSuspendCatching {
        val safeDuration = durationMs.coerceAtLeast(0L)
        val safePosition = positionMs.coerceAtLeast(0L).let { position ->
            if (safeDuration > 0L) position.coerceAtMost(safeDuration) else position
        }
        historyDao.upsert(
            HistoryEntity(
                episodeUrl = episode.url,
                mediaUrl = media.url,
                mediaTitle = media.title,
                posterUrl = media.posterUrl,
                sourceName = media.sourceName,
                episodeTitle = episode.title,
                positionMs = safePosition,
                durationMs = safeDuration,
                updatedAt = updatedAt,
            ),
        )
    }

    suspend fun progressFor(episodeUrl: String): Result<HistoryEntity?> = runSuspendCatching {
        historyDao.find(episodeUrl)
    }

    suspend fun resumeFor(mediaUrl: String): Result<HistoryEntity?> = runSuspendCatching {
        historyDao.latestForMedia(mediaUrl)
    }

    suspend fun removeHistory(episodeUrl: String): Result<Unit> = runSuspendCatching {
        historyDao.delete(episodeUrl)
    }

    suspend fun clearHistory(): Result<Unit> = runSuspendCatching {
        historyDao.clear()
    }

    private companion object {
        const val HISTORY_LIMIT = 100
    }
}
