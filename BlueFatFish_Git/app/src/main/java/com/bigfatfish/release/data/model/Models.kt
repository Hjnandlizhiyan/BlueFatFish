package com.bigfatfish.release.data.model

import kotlinx.serialization.Serializable

// ===== 余额接口模型 =====
@Serializable
data class BalanceInfo(
    val currency: String,
    val total_balance: String,
    val granted_balance: String,
    val topped_up_balance: String
)

@Serializable
data class BalanceResponse(
    val is_available: Boolean,
    val balance_infos: List<BalanceInfo> = emptyList()
)

// ===== 聊天接口模型 =====
@Serializable
data class ChatMessage(
    val id: String? = null,
    val role: String,
    val content: MessageContent,
    val reasoning_content: String? = null,
    /** 联网工具调用记录，多轮对话必须原样回传，否则读过的网页会丢失 */
    val server_tool_calls: List<ServerToolCallStep>? = null,
    /** 引用角标 */
    val annotations: List<UrlCitation>? = null,
    /**
     * 本地展示用的附件文件名，不参与请求体（发送前会被清空）。
     * 历史会话回看时据此还原「哪个文件」。
     */
    val attachment_names: List<String>? = null,
    /**
     * 附件引用（文件名 / file_id / 本地 uri），同样不参与请求体。
     * 比 attachment_names 更完整，用于点击查看附件内容。
     */
    val attachment_refs: List<MessageAttachment>? = null,
    /**
     * 该条回答的所有生成版本（重新生成后累积）。不参与请求体。
     * 活跃版本的内容镜像在 content / reasoning_content / server_tool_calls / annotations 上。
     */
    val variants: List<MessageVariant>? = null,
    /** 当前展示的版本下标；请求体里不带 */
    val active_variant: Int? = null
) {
    /** 纯文本消息的便捷构造，兼容旧数据与既有调用点 */
    constructor(
        id: String? = null,
        role: String,
        content: String,
        reasoning_content: String? = null
    ) : this(id, role, MessageContent.Text(content), reasoning_content)

    /** 供 UI 展示的纯文本视图 */
    val plainText: String get() = content.textContent

    /** 聊天气泡正文（不含 `[文件]` 之类附件占位） */
    val displayText: String get() = content.displayText

    /**
     * 统一取附件列表：优先用新的 attachment_refs；
     * 旧会话只有 attachment_names，退化成仅含文件名的引用。
     */
    val attachmentsForDisplay: List<MessageAttachment>
        get() = attachment_refs
            ?: attachment_names.orEmpty().map { MessageAttachment(name = it) }

    /** 该回答共有几个生成版本（普通消息为 1） */
    val variantCount: Int get() = variants?.size ?: 1

    /** 当前展示的版本下标（从 0 开始） */
    val variantIndex: Int
        get() = (active_variant ?: 0).coerceIn(0, maxOf(0, variantCount - 1))

    /** 把当前内容快照成一个版本 */
    fun toVariant(): MessageVariant = MessageVariant(
        content = content,
        reasoning_content = reasoning_content,
        server_tool_calls = server_tool_calls,
        annotations = annotations
    )

    /** 切到指定版本：同步正文、思考与引用 */
    fun withVariant(index: Int): ChatMessage {
        val list = variants ?: return this
        if (list.isEmpty()) return this
        val target = index.coerceIn(0, list.lastIndex)
        val variant = list[target]
        return copy(
            content = variant.content,
            reasoning_content = variant.reasoning_content,
            server_tool_calls = variant.server_tool_calls,
            annotations = variant.annotations,
            active_variant = target
        )
    }

    /** 追加一个新生成版本并切过去 */
    fun withNewVariant(variant: MessageVariant): ChatMessage {
        val list = (variants ?: listOf(toVariant())) + variant
        return copy(
            content = variant.content,
            reasoning_content = variant.reasoning_content,
            server_tool_calls = variant.server_tool_calls,
            annotations = variant.annotations,
            variants = list,
            active_variant = list.lastIndex
        )
    }

    /** 是否携带图片/文件（决定是否需要多模态模型） */
    val hasAttachment: Boolean get() = content.hasAttachment
}

@Serializable
data class ThinkingConfig(
    val type: String
)

@Serializable
data class ChatRequestBody(
    val model: String,
    val messages: List<ChatMessage>,
    val thinking: ThinkingConfig,
    /** 联网工具声明；为空表示完全关闭联网搜索与读链接 */
    val tools: List<ToolDeclaration>? = null,
    val stream: Boolean = false
)

@Serializable
data class ChatChoice(
    val message: ChatMessage,
    val finish_reason: String? = null
)

@Serializable
data class ChatResponse(
    val choices: List<ChatChoice> = emptyList(),
    val usage: Usage? = null,
    val error: ApiError? = null
)

// 聊天设置
@Serializable
data class ChatSettings(
    val contextLimit: Int,
    val historyCount: Int,
    val timeoutSeconds: Int,
    val defaultModel: String,
    val deepThinkDefault: Boolean,
    /** 联网搜索默认是否开启（逐条消息仍可临时切换） */
    val webSearchDefault: Boolean = false,
    /** 文档解析方式：text_recognition / rich_layout_recognition */
    val documentPurpose: String = "text_recognition",
    /** 回答字体缩放：0.9（小）/ 1.0（标准）/ 1.15（大）/ 1.3（特大） */
    val fontScale: Float = 1.0f
)

// 历史对话会话
/**
 * 同一条回答的一次生成结果。
 * 用于「重新生成」后保留历史版本并在 1/2/3 之间切换。
 */
@Serializable
data class MessageVariant(
    val content: MessageContent,
    val reasoning_content: String? = null,
    val server_tool_calls: List<ServerToolCallStep>? = null,
    val annotations: List<UrlCitation>? = null
)

@Serializable
data class ChatSession(
    val id: String,
    val title: String,
    val messages: List<ChatMessage>,
    val updatedAt: Long
)

// 历史页回传聊天页的指令
@Serializable
data class ChatOpenRequest(
    val action: String,
    val id: String
)

// ===== 应用扩展模型 =====
@Serializable
data class KeyMeta(
    val id: String,
    val note: String,
    val masked: String,
    val createdAt: Long
)

@Serializable
data class BalanceSnapshot(
    val timestamp: Long,
    val totalBalance: String,
    val currency: String,
    val keyId: String = ""
)

@Serializable
data class AppSettings(
    val themeMode: String,
    val threshold: String,
    val alertEnabled: Boolean,
    val maskKey: Boolean,
    val showIcon: Boolean,
    val showGroupBuy: Boolean,
    val skin: String = "default",
    /** 价格数据来源：html（内置脚本，免费）/ fetch_api（官方 Fetch API，按次计费） */
    val pricingSource: String = "html"
)

@Serializable
data class CheckInState(
    val lastDate: String = "",
    val streak: Int = 0,
    val total: Int = 0
)
