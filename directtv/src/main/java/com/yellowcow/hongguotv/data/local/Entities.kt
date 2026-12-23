package com.yellowcow.hongguotv.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey val seriesId: String,
    val title: String,
    val cover: String,
    val episodeId: String,
    val episodeName: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val seriesId: String,
    val title: String,
    val cover: String,
    val remarks: String,
    val addedAt: Long,
)
