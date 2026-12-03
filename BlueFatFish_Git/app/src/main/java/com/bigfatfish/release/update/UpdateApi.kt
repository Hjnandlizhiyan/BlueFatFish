package com.bigfatfish.release.update

import com.bigfatfish.release.data.AppJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * 版本检查与安装包下载。
 *
 * 清单托管在发布方站点上，走 HTTPS；多个源依次尝试（主域名 / 备用域名），
 * 任何一步失败都不会影响应用正常使用。
 */
object UpdateApi {

    /** 依次尝试的清单地址；换域名时只改这里 */
    private val manifestUrls = listOf(
        "https://www.deepseeklover.com/updates/bluefatfish/update.json",
        "https://deepseeklover.com/updates/bluefatfish/update.json",
        // 站点不可达时回退到 GitHub Release 的 latest 附件（发行时同步上传了 update.json）
        "https://github.com/Hjnandlizhiyan/BlueFatFish/releases/latest/download/update.json"
    )

    private const val USER_AGENT = "BlueFatFish-Android"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    /** 拉取清单（多源回退），全部失败则抛异常 */
    suspend fun fetchManifest(): UpdateManifest = withContext(Dispatchers.IO) {
        var lastError: Exception? = null
        for (url in manifestUrls) {
            try {
                val request = Request.Builder()
                    .url("$url?t=${System.currentTimeMillis()}")
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .header("Cache-Control", "no-cache")
                    .get()
                    .build()
                downloadClient.newCall(request).execute().use { response ->
                    val body = response.body?.string() ?: ""
                    if (response.code != 200) throw IOException("HTTP ${response.code}")
                    val manifest = AppJson.decodeFromString<UpdateManifest>(body)
                    if (!manifest.isValid) throw IllegalStateException("更新清单格式不正确")
                    return@withContext manifest
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IOException("无法获取更新信息")
    }

    /**
     * 下载安装包到 `filesDir/updates/`，边下边算 SHA-256，下载完成后校验。
     *
     * @param onProgress 0..1
     */
    suspend fun download(
        targetDir: File,
        manifest: UpdateManifest,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.IO) {
        targetDir.mkdirs()
        // 沿用发布时的文件名（如 BlueFatFish_20261203-122153.apk），便于对照下载到的是哪一次构建
        val publishedName = manifest.apkUrl
            .substringAfterLast('/')
            .substringBefore('?')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifEmpty { "update-${manifest.versionName}.apk" }
        val apk = File(targetDir, publishedName)
        if (apk.exists()) apk.delete()
        // 清掉其它旧安装包，避免缓存堆积
        targetDir.listFiles { f -> f.isFile && f.extension == "apk" && f.name != publishedName }
            ?.forEach { runCatching { it.delete() } }

        val request = Request.Builder()
            .url(manifest.apkUrl)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        val digest = MessageDigest.getInstance("SHA-256")
        try {
            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("下载失败：HTTP ${response.code}")
                val body = response.body ?: throw IOException("下载失败：响应为空")
                val total = if (manifest.sizeBytes > 0) manifest.sizeBytes else body.contentLength()
                var written = 0L
                body.byteStream().use { input ->
                    apk.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var lastPercent = -1
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            written += read
                            if (total > 0) {
                                val percent = ((written * 100) / total).toInt()
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    onProgress((written.toFloat() / total).coerceIn(0f, 1f))
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: IOException) {
            apk.delete()
            throw Exception("下载失败：${e.message ?: "网络异常"}")
        }

        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actual.equals(manifest.sha256, ignoreCase = true)) {
            apk.delete()
            throw IllegalStateException("安装包校验失败（SHA-256 不匹配）")
        }
        onProgress(1f)
        apk
    }
}
