package com.bigfatfish.release.ui.chat

import androidx.compose.foundation.layout.heightIn

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigfatfish.release.ui.theme.LocalAppColors

@Composable
fun ChatSettingsDialog(
    chatViewModel: ChatViewModel,
    onDismiss: () -> Unit
) {
    val state by chatViewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalAppColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("聊天设置", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            // 悬浮框在小屏上放不下：限制最大高度并整体可滚动
            val screenHeight = LocalConfiguration.current.screenHeightDp.dp
            Column(
                modifier = Modifier
                    .heightIn(max = screenHeight * 0.6f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 上下文条数限制
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("上下文条数限制", fontSize = 14.sp, color = colors.textPrimary)
                        Spacer(Modifier.weight(1f))
                        Text(
                            if (state.contextLimit == 0) "不限" else "${state.contextLimit} 条",
                            fontSize = 14.sp,
                            color = colors.balancePrimary
                        )
                    }
                    Slider(
                        value = state.contextLimit.toFloat(),
                        onValueChange = { chatViewModel.updateContextLimit(it.toInt()) },
                        valueRange = 0f..50f
                    )
                }

                // 保留历史对话
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("保留历史对话", fontSize = 14.sp, color = colors.textPrimary)
                        Spacer(Modifier.weight(1f))
                        Text(
                            if (state.historyCount == 0) "无限" else "保留 ${state.historyCount} 段",
                            fontSize = 14.sp,
                            color = colors.balancePrimary
                        )
                    }
                    val sliderValue = if (state.historyCount == 0) 0f else (31 - state.historyCount).toFloat()
                    Slider(
                        value = sliderValue,
                        onValueChange = { v ->
                            val intV = v.toInt()
                            chatViewModel.updateHistoryCount(if (intV == 0) 0 else 31 - intV)
                        },
                        valueRange = 0f..30f
                    )
                }

                // 请求超时
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("请求超时", fontSize = 14.sp, color = colors.textPrimary)
                        Spacer(Modifier.weight(1f))
                        Text("${state.timeoutSeconds} 秒", fontSize = 14.sp, color = colors.balancePrimary)
                    }
                    Slider(
                        value = state.timeoutSeconds.toFloat(),
                        onValueChange = { chatViewModel.updateTimeoutSeconds(it.toInt()) },
                        valueRange = 10f..120f
                    )
                }

                // 默认模型
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("默认模型", fontSize = 14.sp, color = colors.textPrimary)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ModelButton(
                            label = "deepseek-flash",
                            selected = state.defaultModel == "deepseek-flash",
                            colors = colors
                        ) { chatViewModel.setDefaultModel("deepseek-flash") }
                        ModelButton(
                            label = "deepseek-v4-pro",
                            selected = state.defaultModel == "deepseek-v4-pro",
                            colors = colors
                        ) { chatViewModel.setDefaultModel("deepseek-v4-pro") }
                    }
                }

                // 文档解析方式
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("文档解析方式", fontSize = 14.sp, color = colors.textPrimary)
                    ModelButton(
                        label = "只提取文字（text_recognition）",
                        selected = state.documentPurpose != "rich_layout_recognition",
                        colors = colors
                    ) { chatViewModel.setDocumentPurpose("text_recognition") }
                    ModelButton(
                        label = "保留图表（rich_layout_recognition）",
                        selected = state.documentPurpose == "rich_layout_recognition",
                        colors = colors
                    ) { chatViewModel.setDocumentPurpose("rich_layout_recognition") }
                    Text(
                        "保留图表会把文档中的图裁出来一并交给模型，token 消耗更高。",
                        fontSize = 11.sp,
                        color = colors.textHint
                    )
                }

                // 字体大小
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("回答字体大小", fontSize = 14.sp, color = colors.textPrimary)
                        Spacer(Modifier.weight(1f))
                        Text(
                            fontScaleLabel(state.fontScale),
                            fontSize = 14.sp,
                            color = colors.balancePrimary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FontOption("小", 0.9f, state.fontScale, colors) { chatViewModel.setFontScale(it) }
                        FontOption("标准", 1.0f, state.fontScale, colors) { chatViewModel.setFontScale(it) }
                        FontOption("大", 1.15f, state.fontScale, colors) { chatViewModel.setFontScale(it) }
                        FontOption("特大", 1.3f, state.fontScale, colors) { chatViewModel.setFontScale(it) }
                    }
                    Text(
                        "回答正文预览",
                        fontSize = (14 * state.fontScale).sp,
                        color = colors.textPrimary
                    )
                }

                // 深度思考默认开启
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("深度思考默认开启", fontSize = 14.sp, color = colors.textPrimary)
                    Spacer(Modifier.weight(1f))
                    Switch(
                        checked = state.deepThinkDefault,
                        onCheckedChange = { chatViewModel.setDeepThinkDefault(it) }
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
        confirmButton = {
            TextButton(onClick = {
                chatViewModel.saveSettings()
                onDismiss()
            }) { Text("完成") }
        }
    )
}

@Composable
private fun RowScope.FontOption(
    label: String,
    value: Float,
    selected: Float,
    colors: com.bigfatfish.release.ui.theme.AppColors,
    onSelect: (Float) -> Unit
) {
    val isSelected = kotlin.math.abs(selected - value) < 0.01f
    Text(
        text = label,
        fontSize = 13.sp,
        color = if (isSelected) Color.White else colors.textSecondary,
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) colors.balancePrimary else colors.cardBackground)
            .clickable { onSelect(value) }
            .padding(vertical = 8.dp),
        textAlign = TextAlign.Center
    )
}

private fun fontScaleLabel(scale: Float): String = when {
    scale < 0.95f -> "小"
    scale < 1.1f -> "标准"
    scale < 1.25f -> "大"
    else -> "特大"
}

@Composable
private fun ModelButton(
    label: String,
    selected: Boolean,
    colors: com.bigfatfish.release.ui.theme.AppColors,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) colors.balancePrimary else colors.cardBackground,
            contentColor = if (selected) Color.White else colors.textPrimary
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 34.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(label, fontSize = 13.sp)
    }
}