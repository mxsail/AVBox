package com.github.tvbox.osc.download

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * 下载内容文件头嗅探：识别伪装成视频直链的 m3u8 播放列表、网页错误页及图片占位包裹。
 */
object ContentSniff {
    private const val WRAPPER_SCAN_BYTES = 8 * 1024

    @JvmStatic
    fun sniff(file: File, max: Int): ByteArray? {
        return try {
            FileInputStream(file).use { fis ->
                val buf = ByteArray(max)
                var off = 0
                while (off < max) {
                    val n = fis.read(buf, off, max - off)
                    if (n < 0) break
                    off += n
                }
                if (off == 0) null else buf.copyOf(off)
            }
        } catch (_: IOException) {
            null
        }
    }

    @JvmStatic
    fun isM3u8(head: ByteArray?): Boolean {
        return head != null && head.size >= 7 &&
            head[0] == '#'.code.toByte() &&
            head[1] == 'E'.code.toByte() &&
            head[2] == 'X'.code.toByte() &&
            head[3] == 'T'.code.toByte() &&
            head[4] == 'M'.code.toByte() &&
            head[5] == '3'.code.toByte() &&
            head[6] == 'U'.code.toByte()
    }

    @JvmStatic
    fun isHtml(head: ByteArray?): Boolean {
        if (head == null || head.isEmpty()) return false
        var i = 0
        if (head.size >= 3 &&
            (head[0].toInt() and 0xFF) == 0xEF &&
            (head[1].toInt() and 0xFF) == 0xBB &&
            (head[2].toInt() and 0xFF) == 0xBF
        ) {
            i = 3
        }
        while (i < head.size && (head[i] == ' '.code.toByte() || head[i] == '\t'.code.toByte() ||
                head[i] == '\r'.code.toByte() || head[i] == '\n'.code.toByte())
        ) {
            i++
        }
        return i < head.size && head[i] == '<'.code.toByte()
    }

    @JvmStatic
    fun isImageHead(head: ByteArray?): Boolean {
        if (head == null || head.size < 4) return false
        if ((head[0].toInt() and 0xFF) == 0xFF &&
            (head[1].toInt() and 0xFF) == 0xD8 &&
            (head[2].toInt() and 0xFF) == 0xFF
        ) return true // JPEG
        if ((head[0].toInt() and 0xFF) == 0x89 &&
            head[1] == 'P'.code.toByte() &&
            head[2] == 'N'.code.toByte() &&
            head[3] == 'G'.code.toByte()
        ) return true // PNG
        if (head[0] == 'G'.code.toByte() && head[1] == 'I'.code.toByte() && head[2] == 'F'.code.toByte()) return true
        if (head[0] == 'B'.code.toByte() && head[1] == 'M'.code.toByte()) return true
        if (head[0] == 'R'.code.toByte() && head[1] == 'I'.code.toByte() &&
            head[2] == 'F'.code.toByte() && head[3] == 'F'.code.toByte()
        ) return true
        if (head.size >= 12 &&
            head[4] == 'f'.code.toByte() && head[5] == 't'.code.toByte() &&
            head[6] == 'y'.code.toByte() && head[7] == 'p'.code.toByte() &&
            ((head[8] == 'a'.code.toByte() && head[9] == 'v'.code.toByte() &&
                head[10] == 'i'.code.toByte() && head[11] == 'f'.code.toByte()) ||
                (head[8] == 'a'.code.toByte() && head[9] == 'v'.code.toByte() &&
                    head[10] == 'i'.code.toByte() && head[11] == 's'.code.toByte()))
        ) return true
        return false
    }

    @JvmStatic
    fun isGarbageHead(head: ByteArray?): Boolean = isImageHead(head) || isHtml(head)

    /**
     * 剥离防盗链图片头包裹的真实视频负载。
     * @return -1 表示纯占位图无视频负载；0 表示无需处理；>0 表示已剥离的字节偏移。
     */
    @JvmStatic
    fun stripImageWrapper(file: File): Int {
        val head = sniff(file, WRAPPER_SCAN_BYTES)
        if (head == null || head.size < 4 || !isImageHead(head)) return 0
        val off = findVideoPayload(head)
        if (off < 0) return -1
        if (off == 0) return 0
        val tmp = File(file.parentFile, "${file.name}.strip")
        try {
            FileInputStream(file).use { input ->
                val skipped = input.skip(off.toLong())
                if (skipped < off) return -1
                FileOutputStream(tmp).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n == -1) break
                        output.write(buf, 0, n)
                    }
                }
            }
        } catch (_: IOException) {
            tmp.delete()
            return -1
        }
        if (tmp.length() <= 0 || !tmp.renameTo(file)) {
            tmp.delete()
            return -1
        }
        return off
    }

    private fun findVideoPayload(b: ByteArray): Int {
        var i = 0
        while (i + 188 * 3 + 1 < b.size) {
            if (b[i] == 0x47.toByte() &&
                b[i + 188] == 0x47.toByte() &&
                b[i + 376] == 0x47.toByte() &&
                b[i + 564] == 0x47.toByte()
            ) {
                return i
            }
            i++
        }
        i = 0
        while (i + 8 <= b.size) {
            if ((b[i] == 'f'.code.toByte() && b[i + 1] == 't'.code.toByte() &&
                    b[i + 2] == 'y'.code.toByte() && b[i + 3] == 'p'.code.toByte()) ||
                (b[i] == 's'.code.toByte() && b[i + 1] == 't'.code.toByte() &&
                    b[i + 2] == 'y'.code.toByte() && b[i + 3] == 'p'.code.toByte())
            ) {
                return (i - 4).coerceAtLeast(0)
            }
            i++
        }
        return -1
    }
}
