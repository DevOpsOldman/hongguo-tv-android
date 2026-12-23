package com.yellowcow.hongguotv.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history WHERE seriesId = :id")
    suspend fun find(id: String): HistoryEntity?

    @Query("SELECT * FROM history ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun recent(limit: Int = 20): List<HistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: HistoryEntity)

    @Query("DELETE FROM history WHERE seriesId = :seriesId")
    suspend fun delete(seriesId: String)
}

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    suspend fun all(): List<FavoriteEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE seriesId = :seriesId)")
    suspend fun isFavorite(seriesId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(row: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE seriesId = :seriesId")
    suspend fun remove(seriesId: String)
}
