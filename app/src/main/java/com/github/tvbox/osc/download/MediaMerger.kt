package com.github.tvbox.osc.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.util.Log
import java.io.File
import java.nio.ByteBuffer

/**
 * 无损合并/转封装（基于平台 MediaExtractor/MediaMuxer，不重编码）。
 */
object MediaMerger {
    private const val MAX_SAMPLE_SIZE = 8 * 1024 * 1024

    @Volatile
    private var lastError: String? = null

    @JvmStatic
    fun lastError(): String? = lastError

    @JvmStatic
    fun mergeToMp4(src: File?, outFile: File?): Boolean {
        lastError = null
        if (src == null || !src.exists() || src.length() <= 0 || outFile == null) {
            lastError = "输入文件不存在或为空"
            return false
        }
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(src.absolutePath)
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val trackMap = HashMap<Int, Int>()
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    trackMap[i] = muxer.addTrack(format)
                }
            }
            if (trackMap.isEmpty()) {
                muxer.stop()
                muxer.release()
                muxer = null
                outFile.delete()
                lastError = "未找到可封装的音视频轨道(轨道数 ${extractor.trackCount})"
                return false
            }
            muxer.start()
            val buffer = ByteBuffer.allocateDirect(MAX_SAMPLE_SIZE)
            val info = MediaCodec.BufferInfo()
            for ((srcTrack, dstTrack) in trackMap) {
                extractor.selectTrack(srcTrack)
                buffer.clear()
                while (true) {
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    val sampleTime = extractor.sampleTime
                    val flags = extractor.sampleFlags
                    val muxerFlags = if ((flags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else {
                        0
                    }
                    info.set(0, size, sampleTime, muxerFlags)
                    muxer.writeSampleData(dstTrack, buffer, info)
                    if (!extractor.advance()) break
                }
                extractor.unselectTrack(srcTrack)
            }
            muxer.stop()
            return verifyMp4(outFile)
        } catch (th: Throwable) {
            lastError = "${th.javaClass.simpleName}: ${th.message}"
            Log.e("MediaMerger", "mergeToMp4 失败: ${src.name} len=${src.length()}", th)
            try {
                muxer?.stop()
            } catch (_: Throwable) {
            }
            outFile.delete()
            return false
        } finally {
            try {
                extractor.release()
            } catch (_: Throwable) {
            }
            try {
                muxer?.release()
            } catch (_: Throwable) {
            }
        }
    }

    @JvmStatic
    fun remuxToMp4(src: File?, outFile: File?): Boolean = mergeToMp4(src, outFile)

    @JvmStatic
    fun verifyMp4(file: File?): Boolean {
        if (file == null || !file.exists() || file.length() <= 0) return false
        return try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(file.absolutePath)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            retriever.release()
            duration != null && duration.toLong() > 0
        } catch (_: Throwable) {
            file.length() > 0
        }
    }
}
