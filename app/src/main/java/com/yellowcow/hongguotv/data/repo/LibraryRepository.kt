package com.yellowcow.hongguotv.data.repo

import com.yellowcow.hongguotv.data.local.FavoriteDao
import com.yellowcow.hongguotv.data.local.FavoriteEntity
import com.yellowcow.hongguotv.data.local.HistoryDao
import com.yellowcow.hongguotv.data.local.HistoryEntity
import com.yellowcow.hongguotv.model.SeriesDetail
import com.yellowcow.hongguotv.model.VodItem

class LibraryRepository(
    private val historyDao: HistoryDao,
    private val favoriteDao: FavoriteDao,
) {
    suspend fun progress(id: String) = historyDao.find(id)

    suspend fun recentHistory(): List<HistoryEntity> = historyDao.recent()

    suspend fun favorites(): List<FavoriteEntity> = favoriteDao.all()

    suspend fun isFavorite(seriesId: String): Boolean = favoriteDao.isFavorite(seriesId)

    suspend fun toggleFavorite(detail: SeriesDetail) {
        if (favoriteDao.isFavorite(detail.id)) {
            favoriteDao.remove(detail.id)
        } else {
            favoriteDao.add(
                FavoriteEntity(
                    seriesId = detail.id,
                    title = detail.title,
                    cover = detail.cover,
                    remarks = detail.remarks,
                    addedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    suspend fun toggleFavorite(item: VodItem) {
        if (favoriteDao.isFavorite(item.id)) favoriteDao.remove(item.id)
        else {
            favoriteDao.add(
                FavoriteEntity(
                    seriesId = item.id,
                    title = item.title,
                    cover = item.cover,
                    remarks = item.remarks,
                    addedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    suspend fun saveProgress(
        detail: SeriesDetail,
        episodeId: String,
        episodeName: String,
        positionMs: Long,
        durationMs: Long,
    ) {
        historyDao.upsert(
            HistoryEntity(
                seriesId = detail.id,
                title = detail.title,
                cover = detail.cover,
                episodeId = episodeId,
                episodeName = episodeName,
                positionMs = positionMs,
                durationMs = durationMs,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }
}
