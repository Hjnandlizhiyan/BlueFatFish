package com.bigfatfish.release.data.model

import androidx.compose.runtime.Immutable
import java.util.Locale

/**
 * 待发送附件（本地状态，不落盘）。
 *
 * 图片与文档统一走官方 Files API 上传，再用 `file_id` 引用：
 * - 图片：purpose = user_data
 * - 文档：purpose = text_recognition（只提文字）或 rich_layout_recognition（保留图表）
 *
 * 这样历史会话里只保存 file_id，不会把图片 base64 塞进本地存储。
 */
@Immutable
data class Attachment(
    val id: String,
    val uri: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val kind: Kind,
    val status: Status = Status.SELECTED,
    /** 上传进度 0..1 */
    val progress: Float = 0f,
    val fileId: String? = null,
    val error: String? = null
) {
    enum class Kind {
        IMAGE,
        DOCUMENT
    }

    enum class Status {
        /** 已选择，尚未上传 */
        SELECTED,

        /** 上传并等待服务端解析 */
        UPLOADING,

        /** 已拿到 file_id */
        READY,

        /** 上传或解析失败 */
        FAILED
    }

    val isReady: Boolean get() = status == Status.READY && !fileId.isNullOrEmpty()

    val sizeText: String
        get() = when {
            sizeBytes < 0 -> ""
            sizeBytes < 1024 -> "$sizeBytes B"
            sizeBytes < 1024 * 1024 -> "${sizeBytes / 1024} KB"
            else -> String.format(Locale.getDefault(), "%.1f MB", sizeBytes / 1024.0 / 1024.0)
        }
}
