package com.bigfatfish.release.ui.settings

import androidx.compose.foundation.layout.heightIn

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigfatfish.release.ui.theme.AppColors
import com.bigfatfish.release.ui.theme.LocalAppColors
import com.bigfatfish.release.ui.theme.TealBtn

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenFiles: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    val update by viewModel.updateState.collectAsStateWithLifecycle()
    val colors = LocalAppColors.current

    var confirmCleanExports by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }

    // 每次进入设置页刷新一次占用情况（导出/聊天都可能在别处发生）
    LaunchedEffect(Unit) { viewModel.refreshStorage() }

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
                    containerColor = colors.tealBtn.copy(alpha = colors.btnBgAlpha),
                    contentColor = colors.tealBtn
                ),
                contentPadding = ButtonDefaults.ContentPadding,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.heightIn(min = 32.dp)
            ) { Text("返回", fontSize = 14.sp) }
            Spacer(Modifier.weight(1f))
            Text("设置", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(32.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ---------- 主题 ----------
            SettingCard(colors) {
                Text("主题", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.textPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeOption("跟随系统", "system", settings.themeMode, colors) { viewModel.updateThemeMode("system") }
                    ThemeOption("浅色", "light", settings.themeMode, colors) { viewModel.updateThemeMode("light") }
                    ThemeOption("深色", "dark", settings.themeMode, colors) { viewModel.updateThemeMode("dark") }
                }
            }

            // ---------- 主题皮肤 ----------
            SettingCard(colors) {
                Text("主题皮肤", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.textPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeOption("经典蓝", "default", settings.skin, colors) { viewModel.updateSkin("default") }
                    ThemeOption("大肥鱼蓝", "fishBlue", settings.skin, colors) { viewModel.updateSkin("fishBlue") }
                }
            }

            // ---------- 低余额阈值 ----------
            SettingCard(colors) {
                Text("低余额阈值", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.textPrimary)
                OutlinedTextField(
                    value = settings.threshold,
                    onValueChange = { viewModel.updateThreshold(it) },
                    placeholder = { Text("输入阈值（如 10），留空关闭提醒") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("低余额提醒", fontSize = 14.sp, color = colors.textPrimary)
                    Spacer(Modifier.weight(1f))
                    Switch(checked = settings.alertEnabled, onCheckedChange = { viewModel.updateAlertEnabled(it) })
                }
            }

            // ---------- Key 显示 ----------
            SettingCard(colors) {
                Text("Key 显示", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.textPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("默认遮罩 Key（关闭则显示明文）", fontSize = 14.sp, color = colors.textPrimary)
                    Spacer(Modifier.weight(1f))
                    Switch(checked = settings.maskKey, onCheckedChange = { viewModel.updateMaskKey(it) })
                }
            }

            // ---------- 首页表情 ----------
            SettingCard(colors) {
                Text("首页表情", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.textPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("显示首页右下角表情", fontSize = 14.sp, color = colors.textPrimary)
                    Spacer(Modifier.weight(1f))
                    Switch(checked = settings.showIcon, onCheckedChange = { viewModel.updateShowIcon(it) })
                }
            }

            // ---------- 价格数据来源 ----------
            SettingCard(colors) {
                Text("价格数据来源", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.textPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeOption("内置脚本（免费）", "html", settings.pricingSource, colors) {
                        viewModel.updatePricingSource("html")
                    }
                    ThemeOption("官方 Fetch（计费）", "fetch_api", settings.pricingSource, colors) {
                        viewModel.updatePricingSource("fetch_api")
                    }
                }
                Text(
                    "官方 Fetch 接口每个成功请求约 0.005 元（5 元/1000 次），失败不计费；" +
                        "内置脚本免费，但依赖官网页面结构，解析失败时回退内置参考数据。",
                    fontSize = 11.sp,
                    color = colors.textHint
                )
            }

            // ---------- 附件文件 ----------
            SettingCard(colors) {
                Text("附件文件", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.textPrimary)
                Text(
                    "查看账号下已上传的图片与文档，可删除以释放配额（25 GiB / 10000 个）。" +
                        "原始文件与解析结果不支持下载。",
                    fontSize = 11.sp,
                    color = colors.textHint
                )
                Button(
                    onClick = onOpenFiles,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.balancePrimary.copy(alpha = colors.btnBgAlpha),
                        contentColor = colors.balancePrimary
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().height(40.dp)
                ) { Text("已上传文件", fontSize = 14.sp) }
            }

            // ---------- 玩偶参团 ----------
            SettingCard(colors) {
                Text("玩偶参团", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.textPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("显示首页玩偶参团入口", fontSize = 14.sp, color = colors.textPrimary)
                    Spacer(Modifier.weight(1f))
                    Switch(checked = settings.showGroupBuy, onCheckedChange = { viewModel.updateShowGroupBuy(it) })
                }
            }

            // ---------- 版本与更新 ----------
            SettingCard(colors) {
                Text("版本与更新", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.textPrimary)
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "当前版本 ${update.currentVersionName}（${update.currentVersionCode}）",
                            fontSize = 14.sp,
                            color = colors.textPrimary
                        )
                        val status = update.message.ifEmpty {
                            update.available?.let { "发现新版本 ${it.versionName}" } ?: ""
                        }
                        if (status.isNotEmpty()) {
                            Text(
                                status,
                                fontSize = 11.sp,
                                color = if (update.available != null) colors.balancePrimary else colors.textHint
                            )
                        }
                    }
                    val busy = update.checking || update.downloading
                    Button(
                        onClick = {
                            when {
                                update.readyToInstall -> viewModel.installUpdate()
                                update.available != null -> viewModel.downloadUpdate()
                                else -> viewModel.checkUpdate()
                            }
                        },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.balancePrimary.copy(alpha = colors.btnBgAlpha),
                            contentColor = colors.balancePrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = ButtonDefaults.ContentPadding,
                        modifier = Modifier.heightIn(min = 32.dp)
                    ) {
                        Text(
                            when {
                                update.checking -> "检查中…"
                                update.downloading -> "下载 ${(update.progress * 100).toInt()}%"
                                update.readyToInstall -> "安装"
                                update.available != null -> "下载"
                                else -> "检查更新"
                            },
                            fontSize = 13.sp
                        )
                    }
                }

                if (update.downloading) {
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { update.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp)
                    )
                }

                val manifest = update.available
                if (manifest != null) {
                    if (manifest.notes.isNotEmpty()) {
                        Text(
                            manifest.notes,
                            fontSize = 11.sp,
                            color = colors.textSecondary,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val remoteFileName = manifest.apkUrl.substringAfterLast('/').substringBefore('?')
                    Text(
                        "$remoteFileName · ${com.bigfatfish.release.export.ExportStorage.sizeText(manifest.sizeBytes)}",
                        fontSize = 11.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "下载后校验 SHA-256 与签名",
                        fontSize = 11.sp,
                        color = colors.textHint
                    )
                }
                Text(
                    "更新来自 deepseeklover.com，不走应用商店；首次安装需在系统设置里允许「安装未知应用」。",
                    fontSize = 11.sp,
                    color = colors.textHint
                )
            }

            // ---------- 存储清理 ----------
            SettingCard(colors) {
                Text("存储清理", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.textPrimary)

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("导出的回答文件", fontSize = 14.sp, color = colors.textPrimary)
                        Text(
                            "共 ${storage.exportCount} 个 · ${storage.exportSizeText}",
                            fontSize = 11.sp,
                            color = colors.textHint
                        )
                    }
                    Button(
                        onClick = { confirmCleanExports = true },
                        enabled = storage.exportCount > 0,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.dangerBtn.copy(alpha = colors.btnBgAlpha),
                            contentColor = colors.dangerBtn
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = ButtonDefaults.ContentPadding,
                        modifier = Modifier.heightIn(min = 32.dp)
                    ) { Text("清理", fontSize = 13.sp) }
                }

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("本地聊天记录", fontSize = 14.sp, color = colors.textPrimary)
                        Text(
                            "共 ${storage.sessionCount} 段会话",
                            fontSize = 11.sp,
                            color = colors.textHint
                        )
                    }
                    Button(
                        onClick = { confirmClearHistory = true },
                        enabled = storage.sessionCount > 0,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.dangerBtn.copy(alpha = colors.btnBgAlpha),
                            contentColor = colors.dangerBtn
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = ButtonDefaults.ContentPadding,
                        modifier = Modifier.heightIn(min = 32.dp)
                    ) { Text("清空", fontSize = 13.sp) }
                }

                Text(
                    "导出文件保存在应用缓存目录，超过 ${com.bigfatfish.release.export.ExportStorage.RETENTION_DAYS} 天会在下次导出时自动清理。",
                    fontSize = 11.sp,
                    color = colors.textHint
                )
            }

            Button(
                onClick = { viewModel.save() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.tealBtn.copy(alpha = colors.btnBgAlpha),
                    contentColor = colors.tealBtn
                ),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) { Text("保存设置", fontSize = 16.sp) }

            Text(
                text = "官方QQ群：305402575",
                fontSize = 14.sp,
                color = colors.textSecondary
            )

            Spacer(Modifier.height(20.dp))
        }
    }

    if (confirmCleanExports) {
        AlertDialog(
            onDismissRequest = { confirmCleanExports = false },
            title = { Text("清理导出文件") },
            text = {
                Text(
                    "将删除 ${storage.exportCount} 个已导出的 md / txt / docx 文件" +
                        "（共 ${storage.exportSizeText}）。已分享出去的文件不受影响。"
                )
            },
            dismissButton = {
                TextButton(onClick = { confirmCleanExports = false }) { Text("取消") }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmCleanExports = false
                    viewModel.cleanExportCache()
                }) { Text("清理", color = colors.dangerBtn) }
            }
        )
    }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text("清空聊天记录") },
            text = { Text("将删除本地保存的全部 ${storage.sessionCount} 段会话，此操作不可撤销。") },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }) { Text("取消") }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearHistory = false
                    viewModel.clearAllSessions()
                }) { Text("清空", color = colors.dangerBtn) }
            }
        )
    }

    // 手动检查发现新版本时询问，用户可以选择"稍后"
    if (update.showDialog) {
        update.available?.let { manifest ->
            AlertDialog(
                onDismissRequest = { viewModel.dismissUpdateDialog() },
                title = {
                    Text(
                        "发现新版本 ${manifest.versionName}",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "当前版本 ${update.currentVersionName} → ${manifest.versionName}",
                            fontSize = 13.sp,
                            color = colors.textPrimary
                        )
                        if (manifest.notes.isNotEmpty()) {
                            Text(manifest.notes, fontSize = 12.sp, color = colors.textSecondary)
                        }
                        Text(
                            manifest.apkUrl.substringAfterLast('/').substringBefore('?'),
                            fontSize = 11.sp,
                            color = colors.textSecondary
                        )
                        Text(
                            "更新包 ${com.bigfatfish.release.export.ExportStorage.sizeText(manifest.sizeBytes)}" +
                                " · 下载后校验 SHA-256 与签名",
                            fontSize = 11.sp,
                            color = colors.textHint
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissUpdateDialog() }) { Text("稍后") }
                },
                confirmButton = {
                    TextButton(onClick = { viewModel.downloadAndInstall() }) {
                        Text("立即更新", color = colors.balancePrimary)
                    }
                }
            )
        }
    }
}

@Composable
private fun SettingCard(colors: AppColors, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.cardBackground)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

@Composable
private fun RowScope.ThemeOption(
    label: String,
    mode: String,
    selected: String,
    colors: AppColors,
    onClick: () -> Unit
) {
    Text(
        text = label,
        fontSize = 14.sp,
        color = if (selected == mode) Color.White else colors.textSecondary,
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected == mode) TealBtn else colors.pageBackground)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        textAlign = TextAlign.Center
    )
}