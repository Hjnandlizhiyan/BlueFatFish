package com.bigfatfish.release.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigfatfish.release.data.remote.FilesApi
import com.bigfatfish.release.ui.theme.DangerRed
import com.bigfatfish.release.ui.theme.LocalAppColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 已上传文件列表：查看用过哪些附件、占用多少空间，支持单个删除与批量删除。
 *
 * 这些文件属于 API Key 所在账号，聊天历史里只保存 `file_id`；
 * 删除后再次发送引用该文件的历史消息会失败（聊天页会提示重新上传）。
 * 官方不提供原文件与解析结果下载，所以这里只能查看元信息。
 */
@Composable
fun FileManagerScreen(
    viewModel: FileManagerViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalAppColors.current
    var deleteTarget by remember { mutableStateOf<FilesApi.UploadedFile?>(null) }
    var detailTarget by remember { mutableStateOf<FilesApi.UploadedFile?>(null) }
    var showBatchConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground)
            .statusBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp, start = 20.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onBack,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.blueGreyBtn.copy(alpha = colors.btnBgAlpha),
                    contentColor = colors.blueGreyBtn
                ),
                shape = RoundedCornerShape(8.dp),
                contentPadding = ButtonDefaults.ContentPadding,
                modifier = Modifier.heightIn(min = 32.dp)
            ) { Text("返回", fontSize = 14.sp) }
            Spacer(Modifier.weight(1f))
            Text("已上传文件", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            Spacer(Modifier.weight(1f))
            Button(
                onClick = { viewModel.toggleSelectionMode() },
                enabled = state.files.isNotEmpty() && !state.batchDeleting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.balancePrimary.copy(alpha = colors.btnBgAlpha),
                    contentColor = colors.balancePrimary
                ),
                shape = RoundedCornerShape(8.dp),
                contentPadding = ButtonDefaults.ContentPadding,
                modifier = Modifier.heightIn(min = 32.dp)
            ) { Text(if (state.selectionMode) "完成" else "选择", fontSize = 14.sp) }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.cardBackground)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "共 ${state.files.size} 个文件 · 合计 ${formatBytes(state.totalBytes)}",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = colors.textPrimary
            )
            Text(state.quotaHint, fontSize = 11.sp, color = colors.textHint)
            if (state.selectionMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { viewModel.toggleSelectAll() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.balancePrimary.copy(alpha = colors.btnBgAlpha),
                            contentColor = colors.balancePrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 36.dp),
                        contentPadding = ButtonDefaults.ContentPadding
                    ) { Text(if (state.allSelected) "取消全选" else "全选", fontSize = 13.sp) }
                    Button(
                        onClick = { showBatchConfirm = true },
                        enabled = state.canDeleteSelected,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.dangerBtn.copy(alpha = colors.btnBgAlpha),
                            contentColor = colors.dangerBtn
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 36.dp),
                        contentPadding = ButtonDefaults.ContentPadding
                    ) {
                        Text(
                            if (state.batchDeleting) "删除中…" else "删除所选（${state.selected.size}）",
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        when {
            !state.hasKey -> HintBlock("未绑定 API Key", "请先在首页绑定 API Key，文件列表按账号查询")
            state.errorMessage.isNotEmpty() -> HintBlock("加载失败", state.errorMessage)
            state.isLoading && state.files.isEmpty() -> HintBlock("加载中", "正在获取账号下的文件列表…")
            state.files.isEmpty() -> HintBlock("暂无已上传文件", "在聊天页添加图片或文档后，上传的文件会出现在这里")
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.files, key = { it.id }) { file ->
                        FileRow(
                            file = file,
                            deleting = state.deletingId == file.id,
                            selectionMode = state.selectionMode,
                            selected = file.id in state.selected,
                            onOpen = { detailTarget = file },
                            onToggleSelected = { viewModel.toggleSelected(file.id) },
                            onDelete = { deleteTarget = file }
                        )
                    }
                    item { Spacer(Modifier.height(12.dp)) }
                }
            }
        }
    }

    deleteTarget?.let { file ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除文件") },
            text = { Text("确定从账号中删除「${file.filename}」吗？引用该文件的历史对话将无法继续使用它。") },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    viewModel.delete(file)
                }) { Text("删除", color = DangerRed) }
            }
        )
    }

    if (showBatchConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchConfirm = false },
            title = { Text("批量删除") },
            text = { Text("确定删除选中的 ${state.selected.size} 个文件吗？此操作不可撤销。") },
            dismissButton = {
                TextButton(onClick = { showBatchConfirm = false }) { Text("取消") }
            },
            confirmButton = {
                TextButton(onClick = {
                    showBatchConfirm = false
                    viewModel.deleteSelected()
                }) { Text("删除", color = DangerRed) }
            }
        )
    }

    detailTarget?.let { file ->
        FileDetailDialog(file = file, onDismiss = { detailTarget = null })
    }
}

/** 官方不提供原文件与解析结果下载，这里只能看到元信息 */
@Composable
private fun FileDetailDialog(
    file: FilesApi.UploadedFile,
    onDismiss: () -> Unit
) {
    val colors = LocalAppColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(file.filename, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DetailRow("解析方式", purposeLabel(file.purpose))
                DetailRow("大小", formatBytes(file.bytes))
                DetailRow("上传时间", formatTime(file.created_at))
                DetailRow("file_id", file.id)
                Spacer(Modifier.height(4.dp))
                Text(
                    "文件内容保存在 DeepSeek 账号侧，官方不提供原文件与解析结果下载；" +
                        "聊天里引用的就是这个 file_id。删除后历史对话再次引用会失败。",
                    fontSize = 11.sp,
                    color = colors.textHint
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    val colors = LocalAppColors.current
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, fontSize = 12.sp, color = colors.textSecondary, modifier = Modifier.weight(1f))
        Text(
            value,
            fontSize = 12.sp,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.6f)
        )
    }
}

@Composable
private fun HintBlock(title: String, subtitle: String) {
    val colors = LocalAppColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, fontSize = 16.sp, color = colors.textSecondary)
        Text(subtitle, fontSize = 12.sp, color = colors.textHint)
    }
}

@Composable
private fun FileRow(
    file: FilesApi.UploadedFile,
    deleting: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    onOpen: () -> Unit,
    onToggleSelected: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LocalAppColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.balancePrimary.copy(alpha = 0.10f) else colors.cardBackground)
            .clickable { if (selectionMode) onToggleSelected() else onOpen() }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (selectionMode) {
                Text(
                    text = if (selected) "☑" else "☐",
                    fontSize = 16.sp,
                    color = if (selected) colors.balancePrimary else colors.textHint,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
            Text(
                text = file.filename,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(purposeLabel(file.purpose), fontSize = 11.sp, color = colors.balancePrimary)
        }
        Text(
            text = "${formatBytes(file.bytes)} · ${formatTime(file.created_at)} 上传",
            fontSize = 12.sp,
            color = colors.textSecondary
        )
        Text(
            text = file.id,
            fontSize = 10.sp,
            color = colors.textHint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!selectionMode) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Button(
                    onClick = onDelete,
                    enabled = !deleting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.dangerBtn.copy(alpha = colors.btnBgAlpha),
                        contentColor = colors.dangerBtn
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.heightIn(min = 32.dp),
                    contentPadding = ButtonDefaults.ContentPadding
                ) { Text(if (deleting) "删除中…" else "删除", fontSize = 13.sp) }
            }
        }
    }
}

private fun purposeLabel(purpose: String): String = when (purpose) {
    FilesApi.PURPOSE_USER_DATA -> "图片 / 文本"
    FilesApi.PURPOSE_TEXT_RECOGNITION -> "文档 · 纯文字"
    FilesApi.PURPOSE_RICH_LAYOUT -> "文档 · 含图表"
    else -> purpose
}

private fun formatBytes(bytes: Long): String = when {
    bytes <= 0 -> "0 B"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    bytes < 1024L * 1024 * 1024 -> String.format(Locale.getDefault(), "%.1f MB", bytes / 1024.0 / 1024.0)
    else -> String.format(Locale.getDefault(), "%.2f GB", bytes / 1024.0 / 1024.0 / 1024.0)
}

private fun formatTime(epochSeconds: Long): String {
    if (epochSeconds <= 0) return "—"
    return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(epochSeconds * 1000))
}
