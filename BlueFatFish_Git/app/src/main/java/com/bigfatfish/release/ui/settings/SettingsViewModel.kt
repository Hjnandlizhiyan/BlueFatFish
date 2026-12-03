package com.bigfatfish.release.ui.settings

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bigfatfish.release.data.local.ChatHistoryStore
import com.bigfatfish.release.data.local.SettingsStore
import com.bigfatfish.release.data.model.AppSettings
import com.bigfatfish.release.export.ExportStorage
import com.bigfatfish.release.ui.theme.ThemeManager
import com.bigfatfish.release.update.ApkInstaller
import com.bigfatfish.release.update.UpdateApi
import com.bigfatfish.release.update.UpdateManager
import com.bigfatfish.release.update.UpdateManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 存储占用概览 */
data class StorageStats(
    val exportCount: Int = 0,
    val exportBytes: Long = 0L,
    val sessionCount: Int = 0
) {
    val exportSizeText: String get() = ExportStorage.sizeText(exportBytes)
}

/** 版本与更新状态 */
data class UpdateUiState(
    val currentVersionName: String = "",
    val currentVersionCode: Int = 0,
    val checking: Boolean = false,
    val downloading: Boolean = false,
    val progress: Float = 0f,
    val available: UpdateManifest? = null,
    val installedApkPath: String = "",
    val message: String = "",
    /** 手动检查发现新版本后是否弹出询问窗口 */
    val showDialog: Boolean = false
) {
    val readyToInstall: Boolean get() = installedApkPath.isNotEmpty()
}

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val context: Context get() = getApplication<Application>().applicationContext

    private val _settings = MutableStateFlow(SettingsStore.defaultSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _storage = MutableStateFlow(StorageStats())
    val storage: StateFlow<StorageStats> = _storage.asStateFlow()

    private val _updateState = MutableStateFlow(UpdateUiState())
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    init {
        load()
        refreshStorage()
        _updateState.value = UpdateUiState(
            currentVersionName = ApkInstaller.currentVersionName(context),
            currentVersionCode = ApkInstaller.currentVersionCode(context),
            available = UpdateManager.available.value
        )
    }

    fun load() {
        viewModelScope.launch {
            val s = SettingsStore.get(context)
            _settings.value = s
            ThemeManager.themeMode.value = s.themeMode
            ThemeManager.skin.value = s.skin
        }
    }

    fun updateThemeMode(mode: String) {
        _settings.value = _settings.value.copy(themeMode = mode)
        ThemeManager.themeMode.value = mode
    }

    fun updateSkin(value: String) {
        _settings.value = _settings.value.copy(skin = value)
        ThemeManager.skin.value = value
    }

    fun updateThreshold(value: String) {
        _settings.value = _settings.value.copy(threshold = value)
    }

    fun updateAlertEnabled(value: Boolean) {
        _settings.value = _settings.value.copy(alertEnabled = value)
    }

    fun updateMaskKey(value: Boolean) {
        _settings.value = _settings.value.copy(maskKey = value)
    }

    fun updateShowIcon(value: Boolean) {
        _settings.value = _settings.value.copy(showIcon = value)
    }

    fun updateShowGroupBuy(value: Boolean) {
        _settings.value = _settings.value.copy(showGroupBuy = value)
    }

    /** 价格数据来源：html（内置脚本，免费）/ fetch_api（官方 Fetch 接口，按次计费） */
    fun updatePricingSource(value: String) {
        _settings.value = _settings.value.copy(
            pricingSource = if (value == "fetch_api") "fetch_api" else "html"
        )
    }

    fun save() {
        viewModelScope.launch {
            SettingsStore.save(context, _settings.value)
            ThemeManager.themeMode.value = _settings.value.themeMode
            ThemeManager.skin.value = _settings.value.skin
            toast("设置已保存")
        }
    }

    // ===================== 存储清理 =====================

    fun refreshStorage() {
        viewModelScope.launch {
            val stats = withContext(Dispatchers.IO) {
                StorageStats(
                    exportCount = ExportStorage.files(context).size,
                    exportBytes = ExportStorage.totalBytes(context),
                    sessionCount = ChatHistoryStore.list(context).size
                )
            }
            _storage.value = stats
        }
    }

    /** 清理导出的 md/txt/docx 缓存 */
    fun cleanExportCache() {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { ExportStorage.clear(context) }
            toast(if (removed > 0) "已清理 $removed 个导出文件" else "没有可清理的导出文件")
            refreshStorage()
        }
    }

    /** 清空全部本地聊天记录 */
    fun clearAllSessions() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { ChatHistoryStore.save(context, emptyList()) }
            toast("已清空全部聊天记录")
            refreshStorage()
        }
    }

    private fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    // ===================== 版本与更新 =====================

    /** 手动检查更新 */
    fun checkUpdate() {
        if (_updateState.value.checking || _updateState.value.downloading) return
        viewModelScope.launch {
            _updateState.update { it.copy(checking = true, message = "") }
            try {
                val manifest = UpdateManager.checkManually(context)
                _updateState.update {
                    it.copy(
                        checking = false,
                        available = manifest,
                        installedApkPath = "",
                        showDialog = manifest != null,
                        message = if (manifest == null) {
                            "已是最新版本"
                        } else {
                            "发现新版本 ${manifest.versionName}"
                        }
                    )
                }
            } catch (e: Exception) {
                _updateState.update {
                    it.copy(checking = false, message = "检查失败：${e.message ?: "网络异常"}")
                }
            }
        }
    }

    /** 下载安装包（边下边校验 SHA-256） */
    fun downloadUpdate() {
        val manifest = _updateState.value.available ?: return
        if (_updateState.value.downloading) return
        viewModelScope.launch {
            _updateState.update { it.copy(downloading = true, progress = 0f, message = "开始下载…") }
            try {
                val apk = UpdateApi.download(UpdateManager.downloadDir(context), manifest) { progress ->
                    _updateState.update { it.copy(progress = progress) }
                }
                UpdateManager.downloadedApk = apk
                _updateState.update {
                    it.copy(
                        downloading = false,
                        progress = 1f,
                        installedApkPath = apk.absolutePath,
                        message = "下载完成，可以安装"
                    )
                }
            } catch (e: Exception) {
                _updateState.update {
                    it.copy(downloading = false, message = e.message ?: "下载失败")
                }
            }
        }
    }

    /** 用户选择"稍后" */
    fun dismissUpdateDialog() {
        _updateState.update { it.copy(showDialog = false) }
    }

    /** 询问窗口里选"立即更新"：下载完直接拉起安装器 */
    fun downloadAndInstall() {
        val manifest = _updateState.value.available ?: return
        if (_updateState.value.downloading) return
        _updateState.update { it.copy(showDialog = false) }
        viewModelScope.launch {
            _updateState.update { it.copy(downloading = true, progress = 0f, message = "开始下载…") }
            try {
                val apk = UpdateApi.download(UpdateManager.downloadDir(context), manifest) { progress ->
                    _updateState.update { it.copy(progress = progress) }
                }
                UpdateManager.downloadedApk = apk
                _updateState.update {
                    it.copy(
                        downloading = false,
                        progress = 1f,
                        installedApkPath = apk.absolutePath,
                        message = "下载完成，准备安装"
                    )
                }
                installUpdate()
            } catch (e: Exception) {
                _updateState.update {
                    it.copy(downloading = false, message = e.message ?: "下载失败")
                }
            }
        }
    }

    /** 校验签名后拉起系统安装器 */
    fun installUpdate() {
        val path = _updateState.value.installedApkPath
        if (path.isEmpty()) {
            toast("请先下载安装包")
            return
        }
        val apk = File(path)
        if (!apk.exists()) {
            toast("安装包已不存在，请重新下载")
            _updateState.update { it.copy(installedApkPath = "", message = "安装包不存在，请重新下载") }
            return
        }
        if (!ApkInstaller.verifySignature(context, apk)) {
            toast("安装包签名与本应用不一致，已拒绝安装")
            _updateState.update { it.copy(message = "安装包签名校验未通过，已拒绝安装") }
            return
        }
        if (!ApkInstaller.isInstallerAllowed(context)) {
            toast("请先允许本应用安装未知应用")
            _updateState.update { it.copy(message = "请在系统设置中允许本应用安装未知应用") }
            ApkInstaller.openInstallerSettings(context)
            return
        }
        runCatching { ApkInstaller.install(context, apk) }
            .onFailure {
                toast("无法启动安装器：${it.message}")
                _updateState.update { state -> state.copy(message = "无法启动安装器：${it.message}") }
            }
    }

    /** 在 Google 上打开安装权限设置页 */
    fun openInstallerPermission() = ApkInstaller.openInstallerSettings(context)
}