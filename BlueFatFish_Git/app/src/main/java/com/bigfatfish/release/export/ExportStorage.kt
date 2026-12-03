package com.bigfatfish.release.export

import android.content.Context
import java.io.File

/**
 * 导出文件的落盘位置与清理。
 *
 * 导出走应用缓存目录（`cache/exports`），通过 FileProvider 分享给其它应用；
 * 缓存不会自动消失，因此提供手动清理，并在每次导出时顺手清掉超过保留期的旧文件。
 */
object ExportStorage {

    private const val DIR_NAME = "exports"

    /** 超过这个天数的导出文件，下次导出时自动清理 */
    const val RETENTION_DAYS = 7

    fun dir(context: Context): File = File(context.cacheDir, DIR_NAME).apply { mkdirs() }

    fun files(context: Context): List<File> =
        dir(context).listFiles { file -> file.isFile }?.toList().orEmpty()

    fun totalBytes(context: Context): Long = files(context).sumOf { it.length() }

    /** 删除全部导出文件，返回删除数量 */
    fun clear(context: Context): Int {
        val list = files(context)
        var removed = 0
        list.forEach { file ->
            if (file.delete()) removed++
        }
        return removed
    }

    /** 清理超过保留期的旧导出文件，返回删除数量 */
    fun prune(context: Context, nowMillis: Long = System.currentTimeMillis()): Int {
        val cutoff = nowMillis - RETENTION_DAYS * 24L * 60L * 60L * 1000L
        var removed = 0
        files(context).forEach { file ->
            if (file.lastModified() in 1 until cutoff && file.delete()) removed++
        }
        return removed
    }

    fun sizeText(bytes: Long): String = when {
        bytes <= 0 -> "0 B"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format(java.util.Locale.getDefault(), "%.1f MB", bytes / 1024.0 / 1024.0)
    }
}
