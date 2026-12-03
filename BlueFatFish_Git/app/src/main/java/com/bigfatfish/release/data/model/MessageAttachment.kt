package com.bigfatfish.release.data.model

import kotlinx.serialization.Serializable

/**
 * 消息里的附件引用，仅本地保存、不进入请求体。
 *
 * - `fileId`：官方 Files API 返回的文件 ID，服务端据此取内容
 * - `uri`：本地 `content://` 地址，仅用于聊天记录里回看图片（官方不提供文件下载）
 * - `kind`：image / document
 */
@Serializable
data class MessageAttachment(
    val name: String,
    val kind: String = KIND_DOCUMENT,
    val fileId: String? = null,
    val uri: String? = null,
    /** 文档解析方式，仅用于展示 */
    val purpose: String? = null
) {
    val isImage: Boolean get() = kind == KIND_IMAGE

    companion object {
        const val KIND_IMAGE = "image"
        const val KIND_DOCUMENT = "document"

        fun image(name: String, fileId: String?, uri: String?) =
            MessageAttachment(name = name, kind = KIND_IMAGE, fileId = fileId, uri = uri)

        fun document(name: String, fileId: String?, uri: String?, purpose: String?) =
            MessageAttachment(name = name, kind = KIND_DOCUMENT, fileId = fileId, uri = uri, purpose = purpose)
    }
}
