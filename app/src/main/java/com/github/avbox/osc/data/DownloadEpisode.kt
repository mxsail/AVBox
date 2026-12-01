package com.github.avbox.osc.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import java.io.Serializable

/**
 * 应用内缓存的某一集 (Bilibili 式离线缓存)
 */
@Entity(tableName = "downloadEpisode")
class DownloadEpisode : Serializable {
    @PrimaryKey(autoGenerate = true)
    var id: Int = 0

    @ColumnInfo(name = "sourceKey")
    var sourceKey: String = ""

    @ColumnInfo(name = "vodId")
    var vodId: String = ""

    @ColumnInfo(name = "vodName")
    var vodName: String = ""

    @ColumnInfo(name = "vodPic")
    var vodPic: String = ""

    /** 线路 */
    @ColumnInfo(name = "flag")
    var flag: String = ""

    @ColumnInfo(name = "episodeName")
    var episodeName: String = ""

    /** 集数下标 (线路内的顺序) */
    @ColumnInfo(name = "episodeIndex")
    var episodeIndex: Int = 0

    /** 详情接口给出的原始地址 */
    @ColumnInfo(name = "rawUrl")
    var rawUrl: String = ""

    /** 解析后的最终下载地址 */
    @ColumnInfo(name = "resolvedUrl")
    var resolvedUrl: String = ""

    /** 下载请求头 (JSON) */
    @ColumnInfo(name = "headersJson")
    var headersJson: String = ""

    @ColumnInfo(name = "mediaType")
    var mediaType: Int = TYPE_HLS

    /** 本地缓存目录 */
    @ColumnInfo(name = "localDir")
    var localDir: String = ""

    /** 最终可播放文件 (本地绝对路径或 SAF content:// URI) */
    @ColumnInfo(name = "localFilePath")
    var localFilePath: String = ""

    @ColumnInfo(name = "totalBytes")
    var totalBytes: Long = 0

    @ColumnInfo(name = "downloadedBytes")
    var downloadedBytes: Long = 0

    @ColumnInfo(name = "status")
    var status: Int = STATUS_WAITING

    @ColumnInfo(name = "errMsg")
    var errMsg: String = ""

    @ColumnInfo(name = "createTime")
    var createTime: Long = 0

    @ColumnInfo(name = "updateTime")
    var updateTime: Long = 0

    fun groupKey(): String = "$sourceKey|$vodId|$flag"

    fun displayTitle(): String = "$vodName $episodeName".trim()

    fun copy(): DownloadEpisode = DownloadEpisode().also { dst ->
        dst.id = id
        dst.sourceKey = sourceKey
        dst.vodId = vodId
        dst.vodName = vodName
        dst.vodPic = vodPic
        dst.flag = flag
        dst.episodeName = episodeName
        dst.episodeIndex = episodeIndex
        dst.rawUrl = rawUrl
        dst.resolvedUrl = resolvedUrl
        dst.headersJson = headersJson
        dst.mediaType = mediaType
        dst.localDir = localDir
        dst.localFilePath = localFilePath
        dst.totalBytes = totalBytes
        dst.downloadedBytes = downloadedBytes
        dst.status = status
        dst.errMsg = errMsg
        dst.createTime = createTime
        dst.updateTime = updateTime
    }

    companion object {
        const val STATUS_WAITING = 0
        const val STATUS_RESOLVING = 1
        const val STATUS_DOWNLOADING = 2
        const val STATUS_PAUSED = 3
        const val STATUS_DONE = 4
        const val STATUS_FAILED = 5

        const val TYPE_HLS = 0
        const val TYPE_PROGRESSIVE = 1
    }
}
