package com.github.tvbox.osc.data

import androidx.room3.Database
import androidx.room3.RoomDatabase

@Database(entities = [CacheEntry::class, VodRecord::class, VodCollect::class, VodFollow::class, DownloadEpisode::class], version = 3)
abstract class AppDataBase : RoomDatabase() {
    abstract fun getCacheDao(): CacheDao

    abstract fun getVodRecordDao(): VodRecordDao

    abstract fun getVodCollectDao(): VodCollectDao

    abstract fun getVodFollowDao(): VodFollowDao

    abstract fun getDownloadEpisodeDao(): DownloadEpisodeDao
}
