package com.bigfatfish.release.data.remote

import com.bigfatfish.release.data.AppJson
import com.bigfatfish.release.data.model.ApiError
import com.bigfatfish.release.data.model.BalanceResponse
import com.bigfatfish.release.data.model.ChatMessage
import com.bigfatfish.release.data.model.ChatRequestBody
import com.bigfatfish.release.data.model.ChatResponse
import com.bigfatfish.release.data.model.ChatStreamChunk
import com.bigfatfish.release.data.model.ChatStreamEvent
import com.bigfatfish.release.data.model.ServerToolCallStep
import com.bigfatfish.release.data.model.ThinkingConfig
import com.bigfatfish.release.data.model.ToolDeclaration
import com.bigfatfish.release.data.model.UrlCitation
import com.bigfatfish.release.data.model.Usage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

object DeepSeekApi {

    const val BASE_URL = "https://api.deepseek.com"

    /** 支持图像理解与文件输入的模型 */
    const val MODEL_FLASH = "deepseek-flash"

    /** 不支持图像理解与文件输入的模型 */
    const val MODEL_PRO = "deepseek-v4-pro"

    private val JSON_MEDIA = "application/json".toMediaType()

    private val baseClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    // ===================== 余额 =====================

    suspend fun queryBalance(apiKey: String): BalanceResponse = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$BASE_URL/user/balance")
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .get()
            .build()
        try {
            baseClient.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                when (response.code) {
                    401 -> throw Exception("密钥不存在或已删除")
                    200 -> AppJson.decodeFromString<BalanceResponse>(body)
                    else -> throw Exception("HTTP ${response.code}: $body")
                }
            }
        } catch (e: IOException) {
            throw Exception("余额查询失败：用户未联网")
        }
    }

    // ===================== 密钥预检 =====================

    /**
     * 轻量校验密钥是否可用（`GET /models`，不计费）。
     *
     * 上传大文件前先跑一次：无效密钥时服务端会在收到完整请求体之前断开连接，
     * 只表现为 IOException，无法与「网络中断」区分，用户体验很差。
     *
     * @return null 表示可用，否则返回可读的错误信息
     */
    suspend fun checkKey(apiKey: String): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$BASE_URL/models")
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "application/json")
            .get()
            .build()
        try {
            baseClient.newBuilder().readTimeout(15, TimeUnit.SECONDS).build()
                .newCall(request).execute().use { response ->
                    when (response.code) {
                        200 -> null
                        401 -> "密钥无效或已被删除"
                        402 -> "账户余额不足"
                        else -> "服务返回 HTTP ${response.code}"
                    }
                }
        } catch (e: IOException) {
            "网络不可用，请检查连接"
        }
    }

    // ===================== 聊天（非流式） =====================

    suspend fun chat(
        apiKey: String,
        messages: List<ChatMessage>,
        model: String,
        enableThinking: Boolean,
        timeoutSeconds: Int = 60,
        tools: List<ToolDeclaration> = emptyList()
    ): ChatMessage = withContext(Dispatchers.IO) {
        val client = baseClient.newBuilder()
            .readTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
            .build()
        val request = buildChatRequest(
            apiKey = apiKey,
            messages = messages,
            model = model,
            enableThinking = enableThinking,
            tools = tools,
            stream = false
        )
        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (response.code != 200) throw httpError(response.code, body)
                val data = AppJson.decodeFromString<ChatResponse>(body)
                data.error?.let { throw Exception(it.message.ifEmpty { "生成失败" }) }
                data.choices.firstOrNull()?.message ?: ChatMessage(role = "assistant", content = "")
            }
        } catch (e: IOException) {
            throw Exception("对话失败：用户未联网")
        }
    }

    // ===================== 聊天（流式） =====================

    /**
     * 流式对话。逐段产出正文/思考增量、联网工具进度，最后一并产出工具调用与引用。
     * 调用方用 `tools` 控制是否联网：空列表即完全关闭联网。
     */
    fun chatStream(
        apiKey: String,
        messages: List<ChatMessage>,
        model: String,
        enableThinking: Boolean,
        timeoutSeconds: Int = 120,
        tools: List<ToolDeclaration> = emptyList()
    ): Flow<ChatStreamEvent> = flow {
        val request = buildChatRequest(
            apiKey = apiKey,
            messages = messages,
            model = model,
            enableThinking = enableThinking,
            tools = tools,
            stream = true
        )
        val client = baseClient.newBuilder()
            // 联网工具（尤其深度思考搜索，最多约 20 次调用）耗时可能远超普通对话
            .readTimeout(
                if (tools.isNotEmpty()) maxOf(timeoutSeconds, 300).toLong() else timeoutSeconds.toLong(),
                TimeUnit.SECONDS
            )
            .build()
        val call = client.newCall(request)
        // 协程取消时中断阻塞中的网络读取
        currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val body = response.body?.string() ?: ""
                    emit(ChatStreamEvent.Failed(httpError(response.code, body).message ?: "请求失败", null))
                    return@use
                }
                val source = response.body?.source()
                if (source == null) {
                    emit(ChatStreamEvent.Failed("响应为空", null))
                    return@use
                }
                var toolCalls: List<ServerToolCallStep>? = null
                var annotations: List<UrlCitation>? = null
                var usage: Usage? = null
                var finished = false

                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    when (val parsed = SseParser.parseLine(line)) {
                        is SseParser.Line.Ignore -> Unit
                        is SseParser.Line.Done -> {
                            finished = true
                            break
                        }
                        is SseParser.Line.Data -> {
                            val chunk = try {
                                AppJson.decodeFromString<ChatStreamChunk>(parsed.payload)
                            } catch (e: Exception) {
                                continue
                            }
                            chunk.usage?.let { usage = it }
                            val error = chunk.error
                            if (error != null) {
                                emit(ChatStreamEvent.Failed(error.message.ifEmpty { "生成失败" }, usage))
                                return@use
                            }
                            val choice = chunk.choices.firstOrNull() ?: continue
                            choice.server_tool_event?.let { emit(ChatStreamEvent.ToolProgress(it)) }
                            val delta = choice.delta
                            val deltaText = delta.content.orEmpty()
                            val deltaReasoning = delta.reasoning_content.orEmpty()
                            if (deltaText.isNotEmpty() || deltaReasoning.isNotEmpty()) {
                                emit(ChatStreamEvent.Delta(deltaText, deltaReasoning))
                            }
                            delta.server_tool_calls?.let { toolCalls = it }
                            delta.annotations?.let { annotations = it }
                            if (choice.finish_reason != null) {
                                finished = true
                                emit(ChatStreamEvent.Completed(toolCalls, annotations, chunk.usage ?: usage))
                            }
                        }
                    }
                }
                if (!finished) {
                    emit(ChatStreamEvent.Completed(toolCalls, annotations, usage))
                }
            }
        } catch (e: IOException) {
            emit(ChatStreamEvent.Failed("对话失败：用户未联网", null))
        }
    }.flowOn(Dispatchers.IO)

    // ===================== 内部工具 =====================

    private fun buildChatRequest(
        apiKey: String,
        messages: List<ChatMessage>,
        model: String,
        enableThinking: Boolean,
        tools: List<ToolDeclaration>,
        stream: Boolean
    ): Request {
        val body = ChatRequestBody(
            model = model,
            messages = messages.map { it.toWire() },
            thinking = ThinkingConfig(if (enableThinking) "enabled" else "disabled"),
            tools = tools.ifEmpty { null },
            stream = stream
        )
        return Request.Builder()
            .url("$BASE_URL/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", if (stream) "text/event-stream" else "application/json")
            .header("Content-Type", "application/json")
            .post(AppJson.encodeToString(body).toRequestBody(JSON_MEDIA))
            .build()
    }

    /**
     * 转成线上格式：去掉仅本地使用的 id、reasoning_content 与附件文件名，
     * 但**必须保留** server_tool_calls 与 signature，否则历史联网结果会丢。
     */
    private fun ChatMessage.toWire(): ChatMessage =
        copy(
            id = null,
            reasoning_content = null,
            attachment_names = null,
            attachment_refs = null,
            variants = null,
            active_variant = null
        )

    private fun httpError(code: Int, body: String): Exception {
        val apiMessage = try {
            AppJson.decodeFromString<ChatResponse>(body).error?.message
        } catch (e: Exception) {
            null
        }
        val readable = when (code) {
            400 -> apiMessage ?: "请求参数不合法"
            401 -> "密钥无效"
            402 -> "账户余额不足"
            422 -> apiMessage ?: "请求参数错误"
            429 -> "请求过于频繁，请稍后再试"
            500, 502, 503, 504 -> "服务繁忙，请稍后再试"
            else -> apiMessage ?: "HTTP $code"
        }
        return Exception(readable)
    }
}
