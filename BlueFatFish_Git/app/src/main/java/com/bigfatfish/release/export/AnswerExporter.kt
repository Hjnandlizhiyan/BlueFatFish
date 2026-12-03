package com.bigfatfish.release.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.bigfatfish.release.markdown.markdownToPlainText
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 回答导出的格式 */
enum class AnswerExportFormat(
    val label: String,
    val extension: String,
    val mimeType: String
) {
    MARKDOWN("Markdown（.md）", "md", "text/markdown"),
    TEXT("纯文本（.txt）", "txt", "text/plain"),
    DOCX("Word 文档（.docx）", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
}

/**
 * 把回答导出成本地文件并唤起系统分享。
 *
 * 说明：DeepSeek 接口只返回文本，文件是客户端把文本转成 .md / .txt / .docx 的产物，
 * 这也是各家"AI 生成文档"的通用做法。
 */
object AnswerExporter {

    /** 写入缓存目录，返回文件对象 */
    fun export(context: Context, markdown: String, format: AnswerExportFormat): File {
        // 顺手清掉过期的旧导出，避免缓存无限增长
        runCatching { ExportStorage.prune(context) }
        val dir = ExportStorage.dir(context)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "DeepSeek-answer-$stamp.${format.extension}")
        when (format) {
            AnswerExportFormat.MARKDOWN -> file.writeText(markdown, Charsets.UTF_8)
            AnswerExportFormat.TEXT -> file.writeText(markdownToPlainText(markdown), Charsets.UTF_8)
            AnswerExportFormat.DOCX -> file.writeBytes(DocxExporter.build(markdown))
        }
        return file
    }

    /** 导出并通过 FileProvider 分享 */
    fun share(context: Context, markdown: String, format: AnswerExportFormat): Uri {
        val file = export(context, markdown, format)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val send = Intent(Intent.ACTION_SEND).apply {
            type = format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "DeepSeek 回答")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "导出回答").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        return uri
    }
}
