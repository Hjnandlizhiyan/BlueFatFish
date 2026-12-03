package com.bigfatfish.release.data.model

import kotlinx.serialization.Serializable

/**
 * 服务端联网工具（deepseek_web_search / deepseek_read_url）相关模型。
 *
 * 说明：Chat Completions 协议下，这些信息放在扩展字段里：
 * - 响应：`message.server_tool_calls`（按步组织）与 `message.annotations`（引用）
 * - 请求：多轮对话时必须原样回传，否则之前读过的网页会丢失上下文
 */

/** 工具声明，放在请求的 `tools` 数组中，形如 `{"type":"deepseek_web_search"}` */
@Serializable
data class ToolDeclaration(val type: String) {
    companion object {
        const val WEB_SEARCH = "deepseek_web_search"
        const val READ_URL = "deepseek_read_url"

        fun webSearch() = ToolDeclaration(WEB_SEARCH)
        fun readUrl() = ToolDeclaration(READ_URL)
    }
}

/** 一步工具调用的思考 + 本轮发起的调用 */
@Serializable
data class ServerToolCallStep(
    val index: Int = 0,
    val reasoning_content: String = "",
    val calls: List<ServerToolCall> = emptyList()
)

/** 单次工具调用（搜索、打开网页、页内查找、阅读链接） */
@Serializable
data class ServerToolCall(
    val index: Int = 0,
    val id: String = "",
    val type: String = "",
    val kind: String = "",
    val action: ToolAction? = null,
    /** completed / failed */
    val status: String = "",
    val sources: List<WebSource>? = null,
    val page: WebPage? = null,
    /** read_link 的网页正文加密在此，多轮回传必须保留 */
    val signature: String? = null,
    val error: ToolError? = null
) {
    val isFailed: Boolean get() = status == "failed" || error != null
}

@Serializable
data class ToolAction(
    /** search / open_page / find_in_page / read_link */
    val type: String = "",
    val queries: List<String>? = null,
    val url: String? = null,
    val pattern: String? = null
)

@Serializable
data class WebSource(
    val url: String = "",
    val title: String? = null,
    val snippet: String? = null,
    val site_name: String? = null,
    val site_icon: String? = null,
    val published_at: String? = null
)

@Serializable
data class WebPage(
    val url: String = "",
    val title: String? = null,
    val published_at: String? = null
)

@Serializable
data class ToolError(val code: String = "")

/** 引用角标：start_index / end_index 按 content 的 Unicode 码点计 */
@Serializable
data class UrlCitation(
    val type: String = "url_citation",
    val url_citation: CitationTarget? = null
)

@Serializable
data class CitationTarget(
    val url: String = "",
    val title: String = "",
    val start_index: Int = 0,
    val end_index: Int = 0
)

/** 流式输出中的工具进度事件（与 delta 并列的 server_tool_event 字段） */
@Serializable
data class ServerToolEvent(
    /** step_reasoning_done / call_started / call_completed */
    val type: String = "",
    val step: Int = 0,
    val call: ServerToolCall? = null
) {
    companion object {
        const val STEP_REASONING_DONE = "step_reasoning_done"
        const val CALL_STARTED = "call_started"
        const val CALL_COMPLETED = "call_completed"
    }
}

/**
 * 用量，用于费用展示。
 *
 * 官方两种协议的字段名不同，这里都保留：
 * - Chat Completions（OpenAI 兼容）实际返回 `prompt_tokens` / `completion_tokens` /
 *   `prompt_cache_hit_tokens`，见抓包夹具 `test/resources/chat-stream.sse`
 * - Messages / 文档口径使用 `input_tokens` / `output_tokens` / `cache_read_input_tokens`
 *
 * 统一通过 [inputTokens] / [outputTokens] / [cachedTokens] 读取。
 */
@Serializable
data class Usage(
    // OpenAI 兼容字段
    val prompt_tokens: Int? = null,
    val completion_tokens: Int? = null,
    val total_tokens: Int? = null,
    val prompt_cache_hit_tokens: Int? = null,
    val prompt_cache_miss_tokens: Int? = null,
    val prompt_tokens_details: PromptTokensDetails? = null,
    // Anthropic 风格字段
    val input_tokens: Int? = null,
    val output_tokens: Int? = null,
    val cache_read_input_tokens: Int? = null,
    val output_tokens_details: OutputTokensDetails? = null,
    val server_tool_use: ServerToolUse? = null
) {
    val inputTokens: Int get() = input_tokens ?: prompt_tokens ?: 0
    val outputTokens: Int get() = output_tokens ?: completion_tokens ?: 0
    val cachedTokens: Int get() = cache_read_input_tokens ?: prompt_cache_hit_tokens ?: 0
    val totalTokens: Int get() = total_tokens ?: (inputTokens + outputTokens)
}

@Serializable
data class PromptTokensDetails(val cached_tokens: Int = 0)

@Serializable
data class OutputTokensDetails(val thinking_tokens: Int = 0)

@Serializable
data class ServerToolUse(
    val tool_search: Int = 0,
    val tool_fetch: Int = 0,
    val tool_image_search: Int = 0,
    val web_search_requests: Int = 0,
    val web_fetch_requests: Int = 0
)

/** 接口错误体（非流式 200 但生成失败时也会出现） */
@Serializable
data class ApiError(
    val message: String = "",
    val type: String = "",
    val code: String = ""
)
