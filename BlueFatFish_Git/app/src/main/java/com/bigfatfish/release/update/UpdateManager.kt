package com.bigfatfish.release.update

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 更新检查的全局状态与节流。
 *
 * 启动时静默检查一次，**6 小时内不重复**；检查失败静默忽略，绝不影响正常使用。
 * 首页与设置页通过 [available] 感知"有新版本"。
 */
object UpdateManager {

    private const val PREFS = "update_prefs"
    private const val KEY_LAST_CHECK = "last_check_at"
    private const val CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _available = MutableStateFlow<UpdateManifest?>(null)
    val available: StateFlow<UpdateManifest?> = _available.asStateFlow()

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    /** 已下载待安装的安装包（进程内缓存） */
    @Volatile
    var downloadedApk: java.io.File? = null

    fun currentVersionCode(context: Context): Int = ApkInstaller.currentVersionCode(context)

    fun currentVersionName(context: Context): String = ApkInstaller.currentVersionName(context)

    fun downloadDir(context: Context) = java.io.File(context.filesDir, "updates")

    /**
     * 检查更新。
     * @return 有更新时返回清单；已是最新返回 null
     */
    suspend fun checkForUpdate(): UpdateManifest? {
        _checking.value = true
        try {
            val manifest = UpdateApi.fetchManifest()
            val current = currentVersionCodeCached
            return if (manifest.versionCode > current) {
                _available.value = manifest
                manifest
            } else {
                _available.value = null
                downloadedApk = null
                null
            }
        } finally {
            _checking.value = false
        }
    }

    /** 需要在调用前由 UI 注入当前版本号 */
    @Volatile
    var currentVersionCodeCached: Int = 0

    /** 启动时静默检查（带节流） */
    fun checkInBackground(context: Context) {
        currentVersionCodeCached = ApkInstaller.currentVersionCode(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_CHECK, 0L)
        val now = System.currentTimeMillis()
        if (now - last < CHECK_INTERVAL_MS) return
        scope.launch {
            // 只有检查成功才记录时间：失败（断网、站点抖动）不应该占用 6 小时窗口
            runCatching { checkForUpdate() }
                .onSuccess { prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply() }
        }
    }

    /** 手动检查（忽略节流） */
    suspend fun checkManually(context: Context): UpdateManifest? {
        currentVersionCodeCached = ApkInstaller.currentVersionCode(context)
        return checkForUpdate()
    }

    fun dismiss() {
        _available.value = null
    }
}
