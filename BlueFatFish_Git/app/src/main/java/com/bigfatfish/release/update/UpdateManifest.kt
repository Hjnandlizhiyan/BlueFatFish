package com.bigfatfish.release.update

import kotlinx.serialization.Serializable

/**
 * 自更新清单（由发行方托管在站点上）。
 *
 * 示例：
 * ```json
 * {
 *   "versionCode": 20,
 *   "versionName": "1.0.20",
 *   "apkUrl": "https://www.deepseeklover.com/updates/bluefatfish/BlueFatFish-1.0.20.apk",
 *   "sha256": "…",
 *   "sizeBytes": 3607109,
 *   "notes": "修复…",
 *   "publishedAt": "2026-12-03T02:00:00Z"
 * }
 * ```
 *
 * 客户端只信任 `versionCode` 与 `sha256`；签名另由 [ApkInstaller] 与已安装应用比对。
 */
@Serializable
data class UpdateManifest(
    val versionCode: Int = 0,
    val versionName: String = "",
    val apkUrl: String = "",
    val sha256: String = "",
    val sizeBytes: Long = 0,
    val notes: String = "",
    val publishedAt: String = ""
) {
    val isValid: Boolean
        get() = versionCode > 0 && versionName.isNotEmpty() && apkUrl.startsWith("https://") && sha256.length == 64
}
