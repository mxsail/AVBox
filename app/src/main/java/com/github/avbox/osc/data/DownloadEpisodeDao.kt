package com.github.avbox.osc.data

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadEpisodeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(episode: DownloadEpisode): Long

    @Update
    suspend fun update(episode: DownloadEpisode): Int

    @Delete
    suspend fun delete(episode: DownloadEpisode): Int

    @Query("select * from downloadEpisode where id = :id")
    suspend fun get(id: Int): DownloadEpisode?

    @Query("select * from downloadEpisode order by createTime desc")
    suspend fun getAll(): List<DownloadEpisode>

    @Query("select * from downloadEpisode order by createTime desc")
    fun observeAll(): Flow<List<DownloadEpisode>>

    @Query("select * from downloadEpisode where sourceKey = :sourceKey and vodId = :vodId and flag = :flag order by episodeIndex asc")
    suspend fun getByVod(sourceKey: String, vodId: String, flag: String): List<DownloadEpisode>

    @Query("select * from downloadEpisode where sourceKey = :sourceKey and vodId = :vodId and flag = :flag and episodeIndex = :episodeIndex limit 1")
    suspend fun getByEpisode(sourceKey: String, vodId: String, flag: String, episodeIndex: Int): DownloadEpisode?

    @Query("select * from downloadEpisode where status = :status order by createTime asc")
    suspend fun getByStatus(status: Int): List<DownloadEpisode>

    @Query("select * from downloadEpisode where status = 4 and sourceKey = :sourceKey and vodId = :vodId and flag = :flag and episodeIndex = :episodeIndex limit 1")
    suspend fun getCompleted(sourceKey: String, vodId: String, flag: String, episodeIndex: Int): DownloadEpisode?

    @Query("select * from downloadEpisode where status = 4 and rawUrl = :rawUrl limit 1")
    suspend fun getCompletedByRawUrl(rawUrl: String): DownloadEpisode?

    @Query("select * from downloadEpisode where status = 4 and (resolvedUrl = :url or rawUrl = :url) limit 1")
    suspend fun getCompletedByUrl(url: String): DownloadEpisode?

    @Query("select count(id) from downloadEpisode where sourceKey = :sourceKey and vodId = :vodId and flag = :flag")
    suspend fun countByVod(sourceKey: String, vodId: String, flag: String): Int

    @Query("delete from downloadEpisode where sourceKey = :sourceKey and vodId = :vodId and flag = :flag")
    suspend fun deleteByVod(sourceKey: String, vodId: String, flag: String): Int

    @Query("delete from downloadEpisode")
    suspend fun deleteAll(): Int
}
