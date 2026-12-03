package com.bigfatfish.release.ui.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigfatfish.release.data.model.Attachment
import com.bigfatfish.release.data.model.ChatMessage
import com.bigfatfish.release.data.model.MessageAttachment
import com.bigfatfish.release.data.model.UrlCitation
import com.bigfatfish.release.data.remote.DeepSeekApi
import com.bigfatfish.release.export.AnswerExportFormat
import com.bigfatfish.release.export.AnswerExporter
import com.bigfatfish.release.ui.theme.AppColors
import com.bigfatfish.release.ui.theme.DangerRed
import com.bigfatfish.release.ui.theme.GreenBadge
import com.bigfatfish.release.ui.theme.LocalAppColors
import com.bigfatfish.release.ui.theme.SuccessGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext


@Composable
fun ChatScreen(
    chatViewModel: ChatViewModel,
    onOpenHistory: () -> Unit
) {
    val state by chatViewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalAppColors.current
    val listState = rememberLazyListState()
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.size - 1)
        }
    }

    var showClearDialog by remember { mutableStateOf(false) }
    var topExpanded by remember { mutableStateOf(true) }
    var viewerTarget by remember { mutableStateOf<MessageAttachment?>(null) }
    var exportTarget by remember { mutableStateOf<ChatMessage?>(null) }
    val context = LocalContext.current

    // 附件一旦出现就自动收起上方区域，避免输入栏被键盘挤出屏幕
    LaunchedEffect(state.attachments.size) {
        if (state.attachments.isNotEmpty()) topExpanded = false
    }

    // deepseek-v4-pro 不支持图像理解、文件输入与联网工具
    val supportsAttachmentsAndTools = state.defaultModel == DeepSeekApi.MODEL_FLASH

    // 相册选图（免存储权限）
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris -> chatViewModel.addAttachments(uris) }

    // 文档选择（SAF，免存储权限）
    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> chatViewModel.addAttachments(uris) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground)
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp, start = 20.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("AI 聊天", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            Spacer(Modifier.weight(1f))
            Button(
                onClick = { chatViewModel.openSettingsDialog() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.balancePrimary.copy(alpha = colors.btnBgAlpha),
                    contentColor = colors.balancePrimary
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.heightIn(min = 30.dp)
            ) { Text("设置", fontSize = 12.sp) }
            Button(
                onClick = { topExpanded = !topExpanded },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.balancePrimary.copy(alpha = colors.btnBgAlpha),
                    contentColor = colors.balancePrimary
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.heightIn(min = 30.dp)
            ) { Text(if (topExpanded) "收起" else "放下", fontSize = 12.sp) }
        }

        if (topExpanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { chatViewModel.newChat() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.balancePrimary.copy(alpha = colors.btnBgAlpha),
                        contentColor = colors.balancePrimary
                    ),
                    modifier = Modifier.weight(1f).heightIn(min = 32.dp),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = ButtonDefaults.ContentPadding
                ) { Text("新对话", fontSize = 12.sp) }
                Button(
                    onClick = onOpenHistory,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.balancePrimary.copy(alpha = colors.btnBgAlpha),
                        contentColor = colors.balancePrimary
                    ),
                    modifier = Modifier.weight(1f).heightIn(min = 32.dp),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = ButtonDefaults.ContentPadding
                ) { Text("历史", fontSize = 12.sp) }
                Button(
                    onClick = { showClearDialog = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.dangerBtn.copy(alpha = colors.btnBgAlpha),
                        contentColor = colors.dangerBtn
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 32.dp),
                    contentPadding = ButtonDefaults.ContentPadding
                ) { Text("清空对话", fontSize = 12.sp) }
            }

            Text(
                text = "开启「保留历史对话」后，对话会保存到本地，可在「历史」中查看",
                fontSize = 11.sp,
                color = colors.textSecondary,
                modifier = Modifier.padding(horizontal = 20.dp)
            )

            // ---------- API Key 确认区 ----------
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = state.apiKeyInput,
                    onValueChange = { chatViewModel.updateApiKeyInput(it) },
                    placeholder = { Text("输入 DeepSeek API Key") },
                    enabled = !state.keyConfirmed,
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.keyConfirmed) {
                        Text(
                            text = "已确认",
                            fontSize = 12.sp,
                            color = Color.White,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(GreenBadge)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                        Button(
                            onClick = { chatViewModel.resetKey() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.balancePrimary.copy(alpha = colors.btnBgAlpha),
                                contentColor = colors.balancePrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.heightIn(min = 28.dp)
                        ) { Text("重新输入", fontSize = 12.sp) }
                    } else {
                        Button(
                            onClick = { chatViewModel.confirmKey() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.balancePrimary.copy(alpha = colors.btnBgAlpha),
                                contentColor = colors.balancePrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.heightIn(min = 28.dp)
                        ) { Text("确认使用", fontSize = 12.sp) }
                    }
                }
            }
        }

        // ---------- 聊天列表 ----------
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(state.messages, key = { index, msg -> msg.id ?: "${index}_${msg.plainText}" }) { index, msg ->
                MessageItem(
                    msg = msg,
                    index = index,
                    expandedMsgIndex = state.expandedMsgIndex,
                    colors = colors,
                    isLoading = state.isLoading,
                    isLast = index == state.messages.lastIndex && msg.role == "assistant",
                    fontScale = state.fontScale,
                    onToggleReasoning = chatViewModel::toggleReasoning,
                    onOpenAttachment = { attachment -> viewerTarget = attachment },
                    onCopy = { chatViewModel.copyAnswer(msg.id ?: "") },
                    onExport = { exportTarget = msg },
                    onRegenerate = { chatViewModel.regenerate() },
                    onSwitchVariant = { delta -> chatViewModel.switchVariant(msg.id ?: "", delta) },
                    onOpenUrl = { url -> runCatching { uriHandler.openUri(url) } }
                )
            }
        }

        // ---------- 输入区 ----------
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.attachments.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.attachments, key = { it.id }) { attachment ->
                        AttachmentChip(
                            attachment = attachment,
                            colors = colors,
                            onRemove = { chatViewModel.removeAttachment(attachment.id) },
                            onRetry = { chatViewModel.retryAttachment(attachment.id) }
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ToggleChip(
                    label = if (state.deepThink) "深度思考 ✓" else "深度思考",
                    active = state.deepThink,
                    colors = colors
                ) { chatViewModel.setDeepThink(!state.deepThink) }

                ToggleChip(
                    label = if (state.webSearch) "联网 ✓" else "联网",
                    active = state.webSearch,
                    enabled = supportsAttachmentsAndTools,
                    colors = colors
                ) { chatViewModel.setWebSearch(!state.webSearch) }

                SmallAction("图片", colors, enabled = supportsAttachmentsAndTools) {
                    imagePicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
                SmallAction("文件", colors, enabled = supportsAttachmentsAndTools) {
                    documentPicker.launch(
                        arrayOf(
                            "application/pdf",
                            "application/msword",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "application/vnd.ms-powerpoint",
                            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                            "application/vnd.ms-excel",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            "text/plain",
                            "text/markdown"
                        )
                    )
                }
            }

            Text(
                text = modelHint(state.defaultModel, state.webSearch),
                fontSize = 11.sp,
                color = colors.textHint
            )

            if (state.toolStatus.isNotEmpty()) {
                Text(state.toolStatus, fontSize = 11.sp, color = colors.balancePrimary)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                OutlinedTextField(
                    value = state.inputText,
                    onValueChange = { chatViewModel.updateInputText(it) },
                    placeholder = { Text("输入消息...") },
                    minLines = 1,
                    maxLines = 4,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = { chatViewModel.send() },
                    enabled = !state.isLoading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.balancePrimary.copy(alpha = colors.btnBgAlpha),
                        contentColor = colors.balancePrimary
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.height(44.dp)
                ) { Text(if (state.isLoading) "发送中" else "发送") }
            }

            if (state.usageText.isNotEmpty()) {
                Text(state.usageText, fontSize = 11.sp, color = colors.textHint)
            }
        }
    }

    // ---------- 清空确认弹窗 ----------
    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("清除对话") },
            text = { Text("确定清除所有对话记录吗？") },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("取消") }
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearDialog = false
                    chatViewModel.doClearChat()
                }) {
                    Text("清除", color = DangerRed)
                }
            }
        )
    }

    // ---------- 聊天设置弹窗 ----------
    if (state.showSettingsDialog) {
        ChatSettingsDialog(
            chatViewModel = chatViewModel,
            onDismiss = { chatViewModel.closeSettingsDialog() }
        )
    }

    // ---------- 附件查看 ----------
    viewerTarget?.let { attachment ->
        AttachmentViewerDialog(attachment = attachment, onDismiss = { viewerTarget = null })
    }

    // ---------- 导出回答 ----------
    exportTarget?.let { message ->
        ExportFormatDialog(
            onDismiss = { exportTarget = null },
            onPick = { format ->
                exportTarget = null
                runCatching { AnswerExporter.share(context, message.displayText, format) }
                    .onFailure {
                        Toast.makeText(context, it.message ?: "导出失败", Toast.LENGTH_SHORT).show()
                    }
            }
        )
    }
}

/** 导出格式选择：Markdown / 纯文本 / Word */
@Composable
private fun ExportFormatDialog(
    onDismiss: () -> Unit,
    onPick: (AnswerExportFormat) -> Unit
) {
    val colors = LocalAppColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导出回答", fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AnswerExportFormat.entries.forEach { format ->
                    Text(
                        text = format.label,
                        fontSize = 14.sp,
                        color = colors.textPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.cardBackground)
                            .clickable { onPick(format) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
                Text(
                    "Word 文档由客户端按 Markdown 结构生成（标题 / 列表 / 代码块），不需要联网。",
                    fontSize = 11.sp,
                    color = colors.textHint
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/**
 * 附件查看。
 * - 图片：从本地 uri 重新解码显示；官方 Files API 不提供文件下载，所以本地 uri 是唯一的回看来源
 * - 文档：服务端解析结果不可下载，这里展示元信息与说明
 */
@Composable
private fun AttachmentViewerDialog(
    attachment: MessageAttachment,
    onDismiss: () -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, attachment.uri) {
        val uri = attachment.uri
        if (attachment.isImage && uri != null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(Uri.parse(uri))?.use { stream ->
                        BitmapFactory.decodeStream(stream)?.asImageBitmap()
                    }
                }.getOrNull()
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(attachment.name, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (attachment.isImage) {
                    val image = bitmap
                    if (image != null) {
                        Image(
                            bitmap = image,
                            contentDescription = attachment.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                        )
                    } else {
                        Text(
                            "图片已无法读取（可能被移动，或授权已过期）",
                            fontSize = 12.sp,
                            color = colors.errorTitle
                        )
                    }
                } else {
                    Text(
                        "文档由服务端解析后直接交给模型，官方不提供原始文件与解析结果下载。",
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                }
                Text(
                    "类型：" + if (attachment.isImage) "图片" else "文档",
                    fontSize = 12.sp,
                    color = colors.textHint
                )
                attachment.purpose?.let { purpose ->
                    Text("解析方式：${purposeText(purpose)}", fontSize = 12.sp, color = colors.textHint)
                }
                attachment.fileId?.let { id ->
                    Text("file_id：$id", fontSize = 11.sp, color = colors.textHint)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

private fun purposeText(purpose: String): String = when (purpose) {
    "user_data" -> "原样使用（图片 / 文本）"
    "text_recognition" -> "只提取文字"
    "rich_layout_recognition" -> "保留图表"
    else -> purpose
}

private fun modelHint(model: String, webSearch: Boolean): String {
    val parts = mutableListOf(model)
    if (model != DeepSeekApi.MODEL_FLASH) {
        parts.add("不支持图片/文件/联网")
    }
    if (webSearch) {
        parts.add(if (model == DeepSeekApi.MODEL_FLASH) "联网已开 · 思考模式下为深度思考搜索" else "联网仅 deepseek-flash 支持")
    }
    return parts.joinToString(" · ")
}

@Composable
private fun ToggleChip(
    label: String,
    active: Boolean,
    colors: AppColors,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val background = when {
        !enabled -> colors.textSecondary.copy(alpha = 0.08f)
        active -> colors.balancePrimary.copy(alpha = 0.22f)
        else -> colors.textSecondary.copy(alpha = 0.15f)
    }
    val textColor = when {
        !enabled -> colors.textHint
        active -> colors.balancePrimary
        else -> colors.textSecondary
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = textColor
        )
    }
}

@Composable
private fun SmallAction(
    label: String,
    colors: AppColors,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) colors.cardBackground else colors.textSecondary.copy(alpha = 0.08f))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(label, fontSize = 13.sp, color = if (enabled) colors.textPrimary else colors.textHint)
    }
}

@Composable
private fun AttachmentChip(
    attachment: Attachment,
    colors: AppColors,
    onRemove: () -> Unit,
    onRetry: () -> Unit
) {
    val border = when (attachment.status) {
        Attachment.Status.FAILED -> DangerRed
        Attachment.Status.READY -> SuccessGreen
        else -> colors.textHint
    }
    Column(
        modifier = Modifier
            .width(170.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.cardBackground)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = attachment.name,
                fontSize = 12.sp,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "✕",
                fontSize = 12.sp,
                color = colors.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onRemove() }
                    .padding(horizontal = 4.dp)
            )
        }
        when (attachment.status) {
            Attachment.Status.UPLOADING -> {
                LinearProgressIndicator(
                    progress = { attachment.progress },
                    modifier = Modifier.fillMaxWidth().height(3.dp)
                )
                Text(
                    text = "上传解析中 ${(attachment.progress * 100).toInt()}%",
                    fontSize = 10.sp,
                    color = colors.textSecondary
                )
            }

            Attachment.Status.READY -> Text("已就绪", fontSize = 10.sp, color = SuccessGreen)

            Attachment.Status.FAILED -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = attachment.error ?: "失败",
                    fontSize = 10.sp,
                    color = DangerRed,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "重试",
                    fontSize = 10.sp,
                    color = colors.balancePrimary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onRetry() }
                        .padding(horizontal = 4.dp)
                )
            }

            Attachment.Status.SELECTED -> Text(
                text = attachment.sizeText.ifEmpty { "待发送" },
                fontSize = 10.sp,
                color = colors.textSecondary
            )
        }
        if (attachment.status != Attachment.Status.FAILED) {
            Text(
                text = if (attachment.kind == Attachment.Kind.IMAGE) "图片" else "文档",
                fontSize = 10.sp,
                color = border
            )
        }
    }
}

@Composable
private fun MessageItem(
    msg: ChatMessage,
    index: Int,
    expandedMsgIndex: Int,
    colors: AppColors,
    isLoading: Boolean,
    isLast: Boolean,
    fontScale: Float,
    onToggleReasoning: (Int) -> Unit,
    onOpenAttachment: (MessageAttachment) -> Unit,
    onCopy: () -> Unit,
    onExport: () -> Unit,
    onRegenerate: () -> Unit,
    onSwitchVariant: (Int) -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val isUser = msg.role == "user"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (!isUser && msg.reasoning_content != null && msg.reasoning_content.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.reasoningBackground)
                    .padding(8.dp)
                    .clickable { onToggleReasoning(index) },
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text("深度思考", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.textSecondary)
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (expandedMsgIndex == index) "收起" else "展开",
                        fontSize = 12.sp,
                        color = colors.balancePrimary
                    )
                }
                if (expandedMsgIndex == index) {
                    Text(msg.reasoning_content, fontSize = 12.sp, color = colors.textSecondary)
                }
            }
        }

        // 附件标签（仅用户消息，可点击查看）
        val refs = msg.attachmentsForDisplay
        if (isUser && refs.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                refs.forEach { attachment ->
                    Text(
                        text = (if (attachment.isImage) "🖼 " else "📎 ") + attachment.name,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.balancePrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = 160.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.balancePrimary.copy(alpha = 0.14f))
                            .border(
                                width = 1.dp,
                                color = colors.balancePrimary.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable { onOpenAttachment(attachment) }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            if (isUser) Spacer(Modifier.weight(1f))
            val bubbleText = msg.displayText
            if (bubbleText.isNotEmpty()) {
                SelectionContainer {
                    MarkdownMessageText(
                        markdown = bubbleText,
                        textColor = if (isUser) Color.White else colors.textPrimary,
                        linkColor = if (isUser) Color.White else colors.balancePrimary,
                        codeBackground = if (isUser) Color.White.copy(alpha = 0.20f) else colors.reasoningBackground,
                        fontSize = (14 * fontScale).sp,
                        modifier = Modifier
                            .widthIn(max = 280.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isUser) colors.balancePrimary else colors.cardBackground)
                            .padding(10.dp)
                    )
                }
            }
            if (!isUser) Spacer(Modifier.weight(1f))
        }

        // 回答操作：复制 / 版本切换 / 重新生成
        if (!isUser) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (msg.variantCount > 1) {
                    SmallAction("<", colors, enabled = msg.variantIndex > 0) { onSwitchVariant(-1) }
                    Text(
                        text = "${msg.variantIndex + 1}/${msg.variantCount}",
                        fontSize = 11.sp,
                        color = colors.textSecondary
                    )
                    SmallAction(">", colors, enabled = msg.variantIndex < msg.variantCount - 1) {
                        onSwitchVariant(1)
                    }
                }
                if (msg.displayText.isNotEmpty()) {
                    SmallAction("复制", colors) { onCopy() }
                    SmallAction("导出", colors) { onExport() }
                }
                if (isLast) {
                    SmallAction("重新生成", colors, enabled = !isLoading) { onRegenerate() }
                }
            }
        }

        // 引用来源
        val citations = msg.annotations?.mapNotNull { it.url_citation }?.filter { it.url.isNotEmpty() }
        if (!isUser && !citations.isNullOrEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("参考来源", fontSize = 11.sp, color = colors.textHint)
                citations.take(5).forEachIndexed { citationIndex, citation ->
                    Text(
                        text = "${citationIndex + 1}. ${citation.title.ifEmpty { citation.url }}",
                        fontSize = 11.sp,
                        color = colors.balancePrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { onOpenUrl(citation.url) }
                    )
                }
            }
        }
    }
}
