package com.bigfatfish.release.data.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 图片细节级别，见官方「图像理解」文档：
 * - low      推理前缩放到 512×512，更快更省 token
 * - high     保留原图（等价 original，为兼容性提供）
 * - original 保留原图
 * - auto     自动选择（当前等价 original）
 */
@Serializable
data class ImageUrlDetail(
    val url: String,
    val detail: String? = null
)

/**
 * 聊天消息内容块，对应官方 Chat Completions 的 `content` 数组。
 *
 * - `{"type":"text","text":"..."}`
 * - `{"type":"image_url","image_url":{"url":"data:image/jpeg;base64,...","detail":"low"}}`
 * - `{"type":"file","file_id":"file-api-xxx"}`（Files API 上传后引用）
 * - `{"type":"file","file_data":"data:image/jpeg;base64,...","filename":"a.jpg"}`（内联）
 *
 * 多态判别字段为 `type`（kotlinx.serialization 默认判别字段名）。
 */
@Serializable
sealed class ContentBlock {

    @Serializable
    @SerialName("text")
    data class Text(val text: String) : ContentBlock()

    @Serializable
    @SerialName("image_url")
    data class ImageUrl(val image_url: ImageUrlDetail) : ContentBlock()

    @Serializable
    @SerialName("file")
    data class File(
        val file_id: String? = null,
        val file_data: String? = null,
        val filename: String? = null
    ) : ContentBlock()
}

/**
 * 消息正文：既可以是纯文本字符串（旧数据、纯文字消息），
 * 也可以是内容块数组（带图片或文件的消息）。
 *
 * 官方接口两种都接受，因此这里用自定义序列化器同时兼容两种线上格式与历史本地数据。
 */
@Serializable(with = MessageContentSerializer::class)
sealed class MessageContent {

    /** 纯文本（线上格式为字符串） */
    data class Text(val text: String) : MessageContent()

    /** 内容块数组（线上格式为数组） */
    data class Blocks(val blocks: List<ContentBlock>) : MessageContent()

    /** 供 UI 展示与搜索使用的纯文本视图 */
    val textContent: String
        get() = when (this) {
            is Text -> text
            is Blocks -> blocks.mapNotNull { block ->
                when (block) {
                    is ContentBlock.Text -> block.text
                    is ContentBlock.ImageUrl -> "[图片]"
                    is ContentBlock.File -> "[文件]"
                }
            }.joinToString("\n")
        }

    /**
     * 供聊天气泡展示的正文：只保留文本块。
     * 附件由气泡上方的文件 chip 单独呈现，不在正文里写 `[文件]` 占位。
     */
    val displayText: String
        get() = when (this) {
            is Text -> text
            is Blocks -> blocks.filterIsInstance<ContentBlock.Text>()
                .joinToString("\n") { it.text }
        }

    /** 是否包含需要多模态模型（deepseek-flash）的附件 */
    val hasAttachment: Boolean
        get() = this is Blocks && blocks.any { it !is ContentBlock.Text }
}

object MessageContentSerializer : KSerializer<MessageContent> {

    override val descriptor: SerialDescriptor =
        buildClassSerialDescriptor("com.bigfatfish.release.data.model.MessageContent")

    override fun serialize(encoder: Encoder, value: MessageContent) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: throw SerializationException("MessageContent 只支持 JSON 编码")
        when (value) {
            is MessageContent.Text -> jsonEncoder.encodeJsonElement(JsonPrimitive(value.text))
            is MessageContent.Blocks -> {
                val array = JsonArray(
                    value.blocks.map { jsonEncoder.json.encodeToJsonElement(ContentBlock.serializer(), it) }
                )
                jsonEncoder.encodeJsonElement(array)
            }
        }
    }

    override fun deserialize(decoder: Decoder): MessageContent {
        val jsonDecoder = decoder as? JsonDecoder
            ?: throw SerializationException("MessageContent 只支持 JSON 解码")
        return when (val element = jsonDecoder.decodeJsonElement()) {
            is JsonPrimitive -> MessageContent.Text(element.contentOrNull ?: "")
            is JsonArray -> MessageContent.Blocks(
                element.map { jsonDecoder.json.decodeFromJsonElement(ContentBlock.serializer(), it) }
            )
            else -> MessageContent.Text("")
        }
    }
}
