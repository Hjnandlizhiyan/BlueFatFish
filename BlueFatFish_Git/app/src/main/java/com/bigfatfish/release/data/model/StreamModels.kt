package com.bigfatfish.release.data.model

import kotlinx.serialization.Serializable

/**
 * 流式（SSE）响应块。官方 Chat Completions 兼容格式：
 *
 * `data: {"choices":[{"delta":{"content":"..."},"server_tool_event":{...}}],"usage":{...}}`
 */
@Serializable
data class ChatStreamChunk(
    val id: String? = null,
    val choices: List<StreamChoice> = emptyList(),
    val usage: Usage? = null,
    val error: ApiError? = null
)

@Serializable
data class StreamChoice(
    val index: Int = 0,
    val delta: StreamDelta = StreamDelta(),
    val finish_reason: String? = null,
    /** 联网工具进度事件，与 delta 并列 */
    val server_tool_event: ServerToolEvent? = null
)

@Serializable
data class StreamDelta(
    val role: String? = null,
    val content: String? = null,
    val reasoning_content: String? = null,
    /** 完整的工具调用信息只在最后一个带 finish_reason 的块中下发 */
    val server_tool_calls: List<ServerToolCallStep>? = null,
    val annotations: List<UrlCitation>? = null,
    val title: String? = null
)

/**
 * 上层消费的流式事件。
 * 网络层把 SSE 原始块翻译成这几种语义事件，避免 UI 层处理协议细节。
 */
sealed interface ChatStreamEvent {

    /** 增量正文 / 增量思考（任一可为空串） */
    data class Delta(val content: String, val reasoning: String) : ChatStreamEvent

    /** 联网工具进度：开始搜索、搜索完成等 */
    data class ToolProgress(val event: ServerToolEvent) : ChatStreamEvent

    /** 本轮结束，携带工具调用与引用，用于落盘与多轮回传 */
    data class Completed(
        val toolCalls: List<ServerToolCallStep>?,
        val annotations: List<UrlCitation>?,
        val usage: Usage?
    ) : ChatStreamEvent

    /** 生成失败（HTTP 200 但以 error 结束，或网络中断） */
    data class Failed(val message: String, val usage: Usage?) : ChatStreamEvent
}
