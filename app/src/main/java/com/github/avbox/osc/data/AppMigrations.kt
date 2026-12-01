package com.github.avbox.osc.data

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

private const val VodFollowCreateSql = "CREATE TABLE IF NOT EXISTS `vodFollow` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vodId` TEXT, `sourceKey` TEXT, `cid` TEXT, `name` TEXT, `pic` TEXT, `addedTime` INTEGER NOT NULL, `updateDays` TEXT NOT NULL, `updateHour` INTEGER NOT NULL)"

val MIGRATION_1_2 = object : Migration(1, 2) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL(VodFollowCreateSql)
    }
}

private const val DownloadEpisodeCreateSql = """
CREATE TABLE IF NOT EXISTS `downloadEpisode` (
    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    `sourceKey` TEXT NOT NULL,
    `vodId` TEXT NOT NULL,
    `vodName` TEXT NOT NULL,
    `vodPic` TEXT NOT NULL,
    `flag` TEXT NOT NULL,
    `episodeName` TEXT NOT NULL,
    `episodeIndex` INTEGER NOT NULL,
    `rawUrl` TEXT NOT NULL,
    `resolvedUrl` TEXT NOT NULL,
    `headersJson` TEXT NOT NULL,
    `mediaType` INTEGER NOT NULL,
    `localDir` TEXT NOT NULL,
    `localFilePath` TEXT NOT NULL,
    `totalBytes` INTEGER NOT NULL,
    `downloadedBytes` INTEGER NOT NULL,
    `status` INTEGER NOT NULL,
    `errMsg` TEXT NOT NULL,
    `createTime` INTEGER NOT NULL,
    `updateTime` INTEGER NOT NULL
)
"""

val MIGRATION_2_3 = object : Migration(2, 3) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL(DownloadEpisodeCreateSql)
    }
}
