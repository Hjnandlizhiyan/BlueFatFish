package com.bigfatfish.release.ui.chat

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bigfatfish.release.data.AppJson
import com.bigfatfish.release.data.local.ChatHistoryStore
import com.bigfatfish.release.data.local.ChatSettingsStore
import com.bigfatfish.release.data.model.Attachment
import com.bigfatfish.release.data.model.ChatMessage
import com.bigfatfish.release.data.model.ChatOpenRequest
import com.bigfatfish.release.data.model.ChatSession
import com.bigfatfish.release.data.model.ChatSettings
import com.bigfatfish.release.data.model.ChatStreamEvent
import com.bigfatfish.release.data.model.ContentBlock
import com.bigfatfish.release.data.model.MessageAttachment
import com.bigfatfish.release.data.model.MessageContent
import com.bigfatfish.release.data.model.MessageVariant
import com.bigfatfish.release.data.model.ServerToolCallStep
import com.bigfatfish.release.data.model.ServerToolEvent
import com.bigfatfish.release.data.model.ToolDeclaration
import com.bigfatfish.release.data.model.UrlCitation
import com.bigfatfish.release.data.model.Usage
import com.bigfatfish.release.data.remote.DeepSeekApi
import com.bigfatfish.release.data.remote.FilesApi
import com.bigfatfish.release.navigation.NavigationBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString

data class ChatUiState(
    val apiKeyInput: String = "",
    val keyConfirmed: Boolean = false,
    val confirmedKey: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val inputText: String = "",
    val attachments: List<Attachment> = emptyList(),
    val deepThink: Boolean = false,
    /** 本条消息是否联网（联网工具开关） */
    val webSearch: Boolean = false,
    val expandedMsgIndex: Int = -1,
    val contextLimit: Int = 20,
    val historyCount: Int = 0,
    val timeoutSeconds: Int = 60,
    val defaultModel: String = DeepSeekApi.MODEL_FLASH,
    val deepThinkDefault: Boolean = false,
    /** text_recognition / rich_layout_recognition */
    val documentPurpose: String = FilesApi.PURPOSE_TEXT_RECOGNITION,
    /** 回答字体缩放 */
    val fontScale: Float = 1.0f,
    val isLoading: Boolean = false,
    /** 联网进度提示，例如「正在联网搜索…」 */
    val toolStatus: String = "",
    /** 本轮 token 用量摘要 */
    val usageText: String = "",
    val showSettingsDialog: Boolean = false
)

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val context: Context get() = getApplication<Application>().applicationContext

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var currentSessionId: String = System.currentTimeMillis().toString()

    /** 已通过预检的密钥，避免每次发送都重复校验 */
    private var validatedKey: String? = null

    /** 「重新生成」时暂存的历史版本，完成流式后并入新消息 */
    private var pendingVariants: List<MessageVariant>? = null

    init {
        viewModelScope.launch {
            val s = ChatSettingsStore.get(context)
            _uiState.update {
                it.copy(
                    contextLimit = s.contextLimit,
                    historyCount = s.historyCount,
                    timeoutSeconds = s.timeoutSeconds,
                    defaultModel = s.defaultModel,
                    deepThinkDefault = s.deepThinkDefault,
                    deepThink = s.deepThinkDefault,
                    webSearch = s.webSearchDefault,
                    documentPurpose = s.documentPurpose,
                    fontScale = s.fontScale
                )
            }
            currentSessionId = System.currentTimeMillis().toString()
        }
        viewModelScope.launch {
            NavigationBus.chatOpenRequest.collect { raw ->
                if (raw.isNotEmpty()) {
                    NavigationBus.chatOpenRequest.value = ""
                    handleOpenCmd(raw)
                }
            }
        }
    }

    // ===================== 基础输入 =====================

    fun updateApiKeyInput(value: String) = _uiState.update { it.copy(apiKeyInput = value) }

    fun updateInputText(value: String) = _uiState.update { it.copy(inputText = value) }

    fun setDeepThink(on: Boolean) = _uiState.update { it.copy(deepThink = on) }

    fun setWebSearch(on: Boolean) = _uiState.update { it.copy(webSearch = on) }

    fun confirmKey() {
        val key = _uiState.value.apiKeyInput.trim()
        if (key.isEmpty()) {
            toast("请先输入 API Key")
            return
        }
        _uiState.update { it.copy(confirmedKey = key, keyConfirmed = true) }
        toast("密钥已确认，可以开始聊天")
    }

    fun resetKey() {
        validatedKey = null
        _uiState.update { it.copy(keyConfirmed = false, confirmedKey = "", apiKeyInput = "") }
    }

    // ===================== 会话管理 =====================

    fun newChat() {
        if (_uiState.value.messages.isEmpty()) {
            toast("已经是新对话")
            return
        }
        _uiState.update {
            it.copy(messages = emptyList(), expandedMsgIndex = -1, attachments = emptyList(), usageText = "")
        }
        currentSessionId = System.currentTimeMillis().toString()
        toast("已开启新对话，历史对话可在「历史」中查看")
    }

    fun doClearChat() {
        viewModelScope.launch {
            val id = currentSessionId
            _uiState.update {
                it.copy(messages = emptyList(), expandedMsgIndex = -1, attachments = emptyList(), usageText = "")
            }
            removeSessionFromHistory(id)
            currentSessionId = System.currentTimeMillis().toString()
            toast("已清除对话记录")
        }
    }

    // ===================== 附件 =====================

    /** 相册选图或文档选择器回调后调用 */
    fun addAttachments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) { uris.mapNotNull { resolveAttachment(it) } }
            if (resolved.isEmpty()) {
                toast("无法读取所选文件")
                return@launch
            }
            _uiState.update { state ->
                val merged = (state.attachments + resolved).take(MAX_ATTACHMENTS)
                if (state.attachments.size + resolved.size > MAX_ATTACHMENTS) {
                    toast("最多添加 $MAX_ATTACHMENTS 个附件")
                }
                state.copy(attachments = merged)
            }
        }
    }

    fun removeAttachment(id: String) {
        _uiState.update { state -> state.copy(attachments = state.attachments.filterNot { it.id == id }) }
    }

    /** 上传失败后重试单个附件 */
    fun retryAttachment(id: String) {
        val state = _uiState.value
        val attachment = state.attachments.firstOrNull { it.id == id } ?: return
        if (!state.keyConfirmed) {
            toast("请先确认 API Key")
            return
        }
        viewModelScope.launch { uploadAttachment(attachment, state.confirmedKey) }
    }

    // ===================== 设置 =====================

    fun saveSettings() {
        val s = _uiState.value
        val settings = ChatSettings(
            contextLimit = s.contextLimit,
            historyCount = s.historyCount,
            timeoutSeconds = s.timeoutSeconds,
            defaultModel = s.defaultModel,
            deepThinkDefault = s.deepThinkDefault,
            webSearchDefault = s.webSearch,
            documentPurpose = s.documentPurpose,
            fontScale = s.fontScale
        )
        viewModelScope.launch {
            ChatSettingsStore.save(context, settings)
            toast("设置已保存")
        }
    }

    fun updateContextLimit(value: Int) = _uiState.update { it.copy(contextLimit = value) }

    fun updateHistoryCount(value: Int) = _uiState.update { it.copy(historyCount = value) }

    fun updateTimeoutSeconds(value: Int) = _uiState.update { it.copy(timeoutSeconds = value) }

    /**
     * 切换模型。`deepseek-v4-pro` 不支持图像理解、文件输入与联网工具，
     * 切过去时把这些能力一并关掉，避免发出必然失败的请求。
     */
    fun setDefaultModel(model: String) {
        val previous = _uiState.value
        val blocked = model != DeepSeekApi.MODEL_FLASH
        _uiState.update {
            it.copy(
                defaultModel = model,
                webSearch = if (blocked) false else it.webSearch,
                attachments = if (blocked) emptyList() else it.attachments
            )
        }
        if (blocked && (previous.attachments.isNotEmpty() || previous.webSearch)) {
            toast("deepseek-v4-pro 不支持图片、文件与联网，已清空相关设置")
        }
    }

    fun setDeepThinkDefault(on: Boolean) = _uiState.update { it.copy(deepThinkDefault = on) }

    fun setDocumentPurpose(purpose: String) = _uiState.update { it.copy(documentPurpose = purpose) }

    /** 回答字体缩放（0.9 / 1.0 / 1.15 / 1.3），随聊天设置一起保存 */
    fun setFontScale(scale: Float) = _uiState.update { it.copy(fontScale = scale.coerceIn(0.8f, 1.5f)) }

    fun openSettingsDialog() = _uiState.update { it.copy(showSettingsDialog = true) }

    fun closeSettingsDialog() = _uiState.update { it.copy(showSettingsDialog = false) }

    fun toggleReasoning(index: Int) = _uiState.update {
        it.copy(expandedMsgIndex = if (it.expandedMsgIndex == index) -1 else index)
    }

    // ===================== 回答操作：复制 / 切换版本 / 重新生成 =====================

    /** 复制整条回答的纯文本 */
    fun copyAnswer(messageId: String) {
        val message = _uiState.value.messages.firstOrNull { it.id == messageId } ?: return
        val text = message.displayText
        if (text.isEmpty()) {
            toast("这条回答没有可复制的文字")
            return
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("answer", text))
        toast("已复制回答")
    }

    /** 在多次生成之间切换（delta = -1 上一条，+1 下一条） */
    fun switchVariant(messageId: String, delta: Int) {
        _uiState.update { state ->
            state.copy(
                messages = state.messages.map { message ->
                    if (message.id == messageId && message.variantCount > 1) {
                        message.withVariant(message.variantIndex + delta)
                    } else {
                        message
                    }
                }
            )
        }
        viewModelScope.launch { persistCurrentSession() }
    }

    /**
     * 重新生成最后一条回答。
     * 旧的生成结果会作为历史版本保留，可在界面上用 1/2/3 切换。
     */
    fun regenerate() {
        val state = _uiState.value
        if (state.isLoading) return
        if (!state.keyConfirmed) {
            toast("请先确认 API Key")
            return
        }
        val lastAssistantIndex = state.messages.indexOfLast { it.role == "assistant" }
        if (lastAssistantIndex < 0) {
            toast("没有可重新生成的回答")
            return
        }
        if (lastAssistantIndex != state.messages.lastIndex) {
            toast("只能重新生成最后一条回答")
            return
        }
        val last = state.messages[lastAssistantIndex]
        pendingVariants = last.variants ?: listOf(last.toVariant())
        _uiState.update {
            it.copy(messages = it.messages.dropLast(1), toolStatus = "", usageText = "")
        }
        viewModelScope.launch { streamAssistant() }
    }

    // ===================== 发送 =====================

    fun send() {
        val state = _uiState.value
        if (!state.keyConfirmed) {
            toast("请先确认 API Key")
            return
        }
        if (state.isLoading) return
        val text = state.inputText.trim()
        if (text.isEmpty() && state.attachments.isEmpty()) {
            toast("请输入消息或添加附件")
            return
        }
        viewModelScope.launch { performSend(text) }
    }

    private suspend fun performSend(text: String) {
        val key = _uiState.value.confirmedKey

        // 0) 上传附件前先轻量校验密钥：无效 Key 会让服务端提前断开连接，
        //    只表现为 IO 异常，无法与「网络中断」区分
        if (_uiState.value.attachments.isNotEmpty() && validatedKey != key) {
            val keyError = DeepSeekApi.checkKey(key)
            if (keyError != null) {
                toast("$keyError，未开始上传附件")
                return
            }
            validatedKey = key
        }

        // 1) 附件先上传并获得 file_id
        for (attachment in _uiState.value.attachments) {
            if (attachment.isReady) continue
            val ok = uploadAttachment(attachment, key)
            if (!ok) {
                toast("附件上传失败，请重试或移除后再发送")
                return
            }
        }
        val readyAttachments = _uiState.value.attachments.filter { it.isReady }
        val documentPurpose = _uiState.value.documentPurpose

        // 2) 组装用户消息（纯文字保持字符串形态，带附件则为内容块数组）
        val blocks = buildList {
            if (text.isNotEmpty()) add(ContentBlock.Text(text))
            readyAttachments.forEach { add(ContentBlock.File(file_id = it.fileId)) }
        }
        val content: MessageContent = if (blocks.size == 1 && blocks.first() is ContentBlock.Text) {
            MessageContent.Text(text)
        } else {
            MessageContent.Blocks(blocks)
        }
        val userMsg = ChatMessage(
            id = genMsgId(),
            role = "user",
            content = content,
            attachment_names = readyAttachments.map { it.name }.ifEmpty { null },
            attachment_refs = readyAttachments.map { attachment ->
                MessageAttachment(
                    name = attachment.name,
                    kind = if (attachment.kind == Attachment.Kind.IMAGE) {
                        MessageAttachment.KIND_IMAGE
                    } else {
                        MessageAttachment.KIND_DOCUMENT
                    },
                    fileId = attachment.fileId,
                    uri = attachment.uri,
                    purpose = if (attachment.kind == Attachment.Kind.IMAGE) {
                        FilesApi.PURPOSE_USER_DATA
                    } else {
                        documentPurpose
                    }
                )
            }.ifEmpty { null }
        )
        pendingVariants = null
        _uiState.update {
            it.copy(
                messages = it.messages + userMsg,
                inputText = "",
                attachments = emptyList(),
                toolStatus = "",
                usageText = ""
            )
        }

        streamAssistant()
    }

    /**
     * 对当前消息列表末尾追加一条 assistant 消息并流式填充。
     * 发送与「重新生成」共用这条路径。
     */
    private suspend fun streamAssistant() {
        val state = _uiState.value
        val key = state.confirmedKey
        if (key.isEmpty()) return

        val history = state.messages
        val lastUserHasAttachment = history.lastOrNull { it.role == "user" }?.hasAttachment == true

        // 模型门控：图像理解、文件输入与联网工具都仅 deepseek-flash 支持
        var model = state.defaultModel
        val needsFlash = lastUserHasAttachment || state.webSearch
        if (needsFlash && model != DeepSeekApi.MODEL_FLASH) {
            model = DeepSeekApi.MODEL_FLASH
            _uiState.update { it.copy(defaultModel = model) }
            toast("图片/文档与联网仅 deepseek-flash 支持，已自动切换")
        }

        val assistantId = genMsgId()
        _uiState.update {
            it.copy(
                messages = it.messages + ChatMessage(
                    id = assistantId,
                    role = "assistant",
                    content = MessageContent.Text("")
                ),
                isLoading = true,
                toolStatus = "",
                usageText = ""
            )
        }

        val sendList = buildSendList(history, state.contextLimit)
        val tools = if (state.webSearch) {
            listOf(ToolDeclaration.webSearch(), ToolDeclaration.readUrl())
        } else {
            emptyList()
        }

        val contentBuffer = StringBuilder()
        val reasoningBuffer = StringBuilder()
        var finalToolCalls: List<ServerToolCallStep>? = null
        var finalAnnotations: List<UrlCitation>? = null
        var failed = false

        try {
            DeepSeekApi.chatStream(
                apiKey = key,
                messages = sendList,
                model = model,
                enableThinking = state.deepThink,
                timeoutSeconds = state.timeoutSeconds,
                tools = tools
            ).collect { event ->
                when (event) {
                    is ChatStreamEvent.Delta -> {
                        contentBuffer.append(event.content)
                        reasoningBuffer.append(event.reasoning)
                        replaceLastMessage {
                            it.copy(
                                content = MessageContent.Text(contentBuffer.toString()),
                                reasoning_content = reasoningBuffer.toString()
                            )
                        }
                    }

                    is ChatStreamEvent.ToolProgress -> {
                        val status = describeTool(event.event)
                        if (status.isNotEmpty()) _uiState.update { it.copy(toolStatus = status) }
                    }

                    is ChatStreamEvent.Completed -> {
                        finalToolCalls = event.toolCalls
                        finalAnnotations = event.annotations
                        replaceLastMessage {
                            it.copy(
                                content = MessageContent.Text(contentBuffer.toString()),
                                reasoning_content = reasoningBuffer.toString().ifEmpty { null },
                                server_tool_calls = event.toolCalls,
                                annotations = event.annotations
                            )
                        }
                        _uiState.update { it.copy(usageText = usageSummary(event.usage), toolStatus = "") }
                    }

                    is ChatStreamEvent.Failed -> {
                        failed = true
                        val message = event.message
                        if (contentBuffer.isEmpty()) {
                            contentBuffer.append("请求失败：").append(message)
                        } else {
                            contentBuffer.append("\n\n[输出中断] ").append(message)
                        }
                        val hadFile = sendList.any { msg ->
                            (msg.content as? MessageContent.Blocks)
                                ?.blocks
                                ?.any { it is ContentBlock.File } == true
                        }
                        val fileRelated = message.contains("文件") ||
                            message.contains("file", ignoreCase = true) ||
                            message.contains("400")
                        if (hadFile && fileRelated) {
                            contentBuffer.append("\n（历史附件可能已过期或被删除，重新上传后再试）")
                        }
                        replaceLastMessage {
                            it.copy(
                                content = MessageContent.Text(contentBuffer.toString()),
                                reasoning_content = reasoningBuffer.toString().ifEmpty { null }
                            )
                        }
                        _uiState.update { it.copy(usageText = usageSummary(event.usage), toolStatus = "") }
                    }
                }
            }
        } catch (e: Exception) {
            failed = true
            if (contentBuffer.isEmpty()) {
                contentBuffer.append("请求失败：").append(e.message ?: "未知错误")
            }
            replaceLastMessage {
                it.copy(content = MessageContent.Text(contentBuffer.toString()))
            }
        } finally {
            // 重新生成：把历史版本与新生成结果合并为可切换的版本列表
            val previous = pendingVariants
            pendingVariants = null
            if (previous != null && !failed) {
                val variant = MessageVariant(
                    content = MessageContent.Text(contentBuffer.toString()),
                    reasoning_content = reasoningBuffer.toString().ifEmpty { null },
                    server_tool_calls = finalToolCalls,
                    annotations = finalAnnotations
                )
                replaceLastMessage { message ->
                    message.copy(variants = previous).withNewVariant(variant)
                }
            }
            _uiState.update { it.copy(isLoading = false, toolStatus = "") }
            persistCurrentSession()
        }
    }

    private suspend fun uploadAttachment(attachment: Attachment, key: String): Boolean {
        updateAttachment(attachment.id) {
            it.copy(status = Attachment.Status.UPLOADING, progress = 0f, error = null)
        }
        val purpose = if (attachment.kind == Attachment.Kind.IMAGE) {
            FilesApi.PURPOSE_USER_DATA
        } else {
            _uiState.value.documentPurpose
        }
        return try {
            val uploaded = FilesApi.upload(
                context = context,
                uri = Uri.parse(attachment.uri),
                apiKey = key,
                purpose = purpose,
                fileName = attachment.name,
                mimeType = attachment.mimeType,
                onProgress = { progress ->
                    updateAttachment(attachment.id) { it.copy(progress = progress) }
                }
            )
            updateAttachment(attachment.id) {
                it.copy(status = Attachment.Status.READY, progress = 1f, fileId = uploaded.id)
            }
            true
        } catch (e: Exception) {
            updateAttachment(attachment.id) {
                it.copy(status = Attachment.Status.FAILED, error = e.message ?: "上传失败")
            }
            false
        }
    }

    private fun updateAttachment(id: String, transform: (Attachment) -> Attachment) {
        _uiState.update { state ->
            state.copy(
                attachments = state.attachments.map { if (it.id == id) transform(it) else it }
            )
        }
    }

    private fun resolveAttachment(uri: Uri): Attachment? {
        val resolver = context.contentResolver
        var name = ""
        var size = -1L
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        name = cursor.getString(0) ?: ""
                        if (!cursor.isNull(1)) size = cursor.getLong(1)
                    }
                }
        } catch (e: Exception) {
            // 忽略，使用兜底值
        }
        val mime = resolver.getType(uri) ?: guessMime(name)
        val kind = if (mime.startsWith("image/")) Attachment.Kind.IMAGE else Attachment.Kind.DOCUMENT
        if (name.isEmpty()) name = if (kind == Attachment.Kind.IMAGE) "图片" else "文档"
        return Attachment(
            id = genMsgId(),
            uri = uri.toString(),
            name = name,
            mimeType = mime,
            sizeBytes = size,
            kind = kind
        )
    }

    private fun guessMime(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".pdf") -> "application/pdf"
            lower.endsWith(".doc") -> "application/msword"
            lower.endsWith(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            lower.endsWith(".ppt") -> "application/vnd.ms-powerpoint"
            lower.endsWith(".pptx") -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            lower.endsWith(".xlsx") -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            lower.endsWith(".xls") -> "application/vnd.ms-excel"
            lower.endsWith(".txt") -> "text/plain"
            lower.endsWith(".md") -> "text/markdown"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".gif") -> "image/gif"
            else -> "application/octet-stream"
        }
    }

    // ===================== 持久化 =====================

    private suspend fun persistCurrentSession() {
        val msgs = _uiState.value.messages
        val sessionId = currentSessionId
        if (msgs.isEmpty()) return
        val sessions = ChatHistoryStore.list(context)
        var title = ""
        for (s in sessions) {
            if (s.id == sessionId && s.title.isNotEmpty()) {
                title = s.title
                break
            }
        }
        if (title.isEmpty()) {
            for (m in msgs) {
                if (m.role == "user") {
                    title = m.plainText
                    break
                }
            }
            if (title.length > 20) {
                title = title.substring(0, 20) + "..."
            }
        }
        val session = ChatSession(
            id = sessionId,
            title = title,
            messages = msgs,
            updatedAt = System.currentTimeMillis()
        )
        val filtered = sessions.filter { it.id != sessionId }.toMutableList()
        filtered.add(0, session)
        var toSave: List<ChatSession> = filtered
        if (_uiState.value.historyCount > 0 && toSave.size > _uiState.value.historyCount) {
            toSave = toSave.take(_uiState.value.historyCount)
        }
        ChatHistoryStore.save(context, toSave)
    }

    private suspend fun removeSessionFromHistory(id: String) {
        val sessions = ChatHistoryStore.list(context)
        ChatHistoryStore.save(context, sessions.filter { it.id != id })
    }

    private suspend fun loadSession(id: String) {
        val sessions = ChatHistoryStore.list(context)
        for (s in sessions) {
            if (s.id == id) {
                val msgs = s.messages.mapIndexed { i, m ->
                    m.copy(id = if (!m.id.isNullOrEmpty()) m.id else s.id + "_" + i.toString())
                }
                _uiState.update { it.copy(messages = msgs, expandedMsgIndex = -1, usageText = "") }
                currentSessionId = s.id
                break
            }
        }
    }

    private fun handleOpenCmd(raw: String) {
        val req = try {
            AppJson.decodeFromString<ChatOpenRequest>(raw)
        } catch (e: Exception) {
            return
        }
        if (req.action == "new") {
            newChat()
        } else {
            viewModelScope.launch { loadSession(req.id) }
        }
    }

    // ===================== 工具方法 =====================

    private fun buildSendList(messages: List<ChatMessage>, contextLimit: Int): List<ChatMessage> {
        if (contextLimit <= 0 || messages.size <= contextLimit) return messages
        return messages.takeLast(contextLimit)
    }

    private fun replaceLastMessage(transform: (ChatMessage) -> ChatMessage) {
        _uiState.update { state ->
            if (state.messages.isEmpty()) {
                state
            } else {
                val list = state.messages.toMutableList()
                list[list.lastIndex] = transform(list.last())
                state.copy(messages = list)
            }
        }
    }

    private fun describeTool(event: ServerToolEvent): String {
        val call = event.call
        val actionType = call?.action?.type.orEmpty()
        return when (event.type) {
            ServerToolEvent.CALL_STARTED -> when (actionType) {
                "search" -> "正在联网搜索…"
                "open_page" -> "正在打开网页…"
                "find_in_page" -> "正在页内查找…"
                "read_link" -> "正在阅读链接…"
                else -> "正在联网…"
            }

            ServerToolEvent.CALL_COMPLETED -> {
                if (call?.isFailed == true) {
                    "联网检索失败：${call.error?.code ?: "unavailable"}"
                } else {
                    val count = call?.sources?.size ?: 0
                    if (count > 0) "已获取 $count 条搜索结果" else "已完成联网检索"
                }
            }

            else -> ""
        }
    }

    private fun usageSummary(usage: Usage?): String {
        if (usage == null) return ""
        val searchCount = usage.server_tool_use?.let { it.tool_search + it.tool_image_search } ?: 0
        return buildString {
            append("输入 ").append(usage.inputTokens)
            append(" · 输出 ").append(usage.outputTokens)
            if (usage.cachedTokens > 0) {
                append(" · 缓存命中 ").append(usage.cachedTokens)
            }
            if (searchCount > 0) {
                append(" · 搜索 ").append(searchCount).append(" 次")
            }
        }
    }

    private fun genMsgId(): String {
        return System.currentTimeMillis().toString() + "_" +
            ((Math.random() * 1000000).toInt()).toString()
    }

    private fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val MAX_ATTACHMENTS = 10
    }
}
