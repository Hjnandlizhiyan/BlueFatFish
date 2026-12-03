package com.bigfatfish.release.data.remote

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.bigfatfish.release.data.AppJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 官方 Files API：`POST /files` 上传图片与文档，返回 `file_id` 供对话引用。
 *
 * 关键约束（来自官方文档，易踩坑）：
 * - multipart 表单里 **`purpose` 必须排在 `file` 之前**，否则返回 400
 * - 文档上传时服务端同步解析，上传+解析各 120 秒，因此超时要放宽到 300 秒量级
 * - 单文件：图片 64 MiB、PDF/Word/PPT 100 MiB、纯文本与表格 32 MiB
 */
object FilesApi {

    const val PURPOSE_USER_DATA = "user_data"
    const val PURPOSE_TEXT_RECOGNITION = "text_recognition"
    const val PURPOSE_RICH_LAYOUT = "rich_layout_recognition"

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        // 上传 120s + 解析 120s，留出余量
        .callTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .build()

    @Serializable
    data class UploadedFile(
        val id: String,
        val `object`: String = "file",
        val bytes: Long = 0,
        val created_at: Long = 0,
        val filename: String = "",
        val purpose: String = "",
        val expires_at: Long? = null
    )

    @Serializable
    private data class FileList(
        val data: List<UploadedFile> = emptyList(),
        val has_more: Boolean = false
    )

    /**
     * 上传文件并（对文档）等待解析完成。
     *
     * @param purpose 图片/文本用 user_data；PDF/Word/PPT 用 text_recognition 或 rich_layout_recognition
     * @param onProgress 上传进度回调，可能在 IO 线程调用
     */
    suspend fun upload(
        context: Context,
        uri: Uri,
        apiKey: String,
        purpose: String,
        fileName: String? = null,
        mimeType: String? = null,
        onProgress: (Float) -> Unit = {}
    ): UploadedFile = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val displayName = fileName
            ?: queryDisplayName(context, uri)
            ?: "upload"
        val size = querySize(context, uri)
        val body = UriRequestBody(
            context = context,
            uri = uri,
            contentType = mimeType ?: resolver.getType(uri) ?: "application/octet-stream",
            contentLength = size,
            onProgress = onProgress
        )
        val multipart = buildUploadMultipart(
            purpose = purpose,
            fileName = displayName,
            fileBody = body
        )

        val request = Request.Builder()
            .url("${DeepSeekApi.BASE_URL}/files")
            .header("Authorization", "Bearer $apiKey")
            .post(multipart)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string() ?: ""
                if (response.code != 200) throw uploadError(response.code, text)
                AppJson.decodeFromString<UploadedFile>(text)
            }
        } catch (e: IOException) {
            // 服务端在收到完整请求体前断开（常见于密钥无效）也会抛 IOException，
            // 因此这里不直接把原因归为「未联网」，由调用方结合密钥预检给出判断
            throw Exception("上传中断：${e.message?.take(80) ?: "连接异常"}")
        }
    }

    /**
     * 列出已上传文件。
     *
     * 官方默认 `order=asc`，只回最早的一页；这里显式按创建时间**倒序**，
     * 让最近上传的文件排在前面（账号文件多时尤其重要）。
     */
    suspend fun list(apiKey: String, limit: Int = 100): List<UploadedFile> =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("${DeepSeekApi.BASE_URL}/files?limit=$limit&order=desc")
                .header("Authorization", "Bearer $apiKey")
                .get()
                .build()
            try {
                client.newCall(request).execute().use { response ->
                    val text = response.body?.string() ?: ""
                    if (response.code != 200) throw uploadError(response.code, text)
                    AppJson.decodeFromString<FileList>(text).data
                }
            } catch (e: IOException) {
                throw Exception("获取文件列表失败：用户未联网")
            }
        }

    /** 删除已上传文件 */
    suspend fun delete(apiKey: String, fileId: String) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${DeepSeekApi.BASE_URL}/files/$fileId")
            .header("Authorization", "Bearer $apiKey")
            .delete()
            .build()
        try {
            client.newCall(request).execute().use { response ->
                if (response.code != 200) {
                    val text = response.body?.string() ?: ""
                    throw uploadError(response.code, text)
                }
            }
        } catch (e: IOException) {
            throw Exception("删除失败：用户未联网")
        }
    }

    // ===================== 内部 =====================

    /**
     * 构造上传表单。
     *
     * **字段顺序不可调换**：官方文档明确要求 `purpose` 必须排在 `file` 之前，
     * 否则返回 400。OkHttp 按 `addFormDataPart` 调用顺序拼装，因此这里固定顺序，
     * 并由单元测试 `multipart 表单中 purpose 必须排在 file 之前` 守护。
     */
    internal fun buildUploadMultipart(
        purpose: String,
        fileName: String,
        fileBody: RequestBody
    ): MultipartBody = MultipartBody.Builder()
        .setType(MultipartBody.FORM)
        .addFormDataPart("purpose", purpose)
        .addFormDataPart("file", fileName, fileBody)
        .build()

    private fun uploadError(code: Int, body: String): Exception {
        val message = when (code) {
            400 -> "文件无法解析或格式不支持（也可能是 purpose 与文件类型不匹配）"
            401 -> "密钥无效"
            408 -> "上传超时，请检查网络后重试"
            413 -> "文件过大"
            429 -> "同时进行的文档解析任务过多，请稍后再试"
            500 -> "解析结果不完整，请重试"
            503 -> "服务繁忙，请稍后再试"
            504 -> "解析超时，请重试"
            else -> "HTTP $code: ${body.take(200)}"
        }
        return Exception(message)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (e: Exception) {
            null
        }
    }

    private fun querySize(context: Context, uri: Uri): Long {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else -1L
                } ?: -1L
        } catch (e: Exception) {
            -1L
        }
    }

    /** 从 ContentResolver 流式读取，避免把上百 MB 文件整体读进内存 */
    private class UriRequestBody(
        private val context: Context,
        private val uri: Uri,
        private val contentType: String,
        private val contentLength: Long,
        private val onProgress: (Float) -> Unit
    ) : RequestBody() {

        private val mediaType: MediaType? = contentType.toMediaTypeOrNull()

        override fun contentType(): MediaType? = mediaType

        override fun contentLength(): Long = contentLength

        override fun writeTo(sink: BufferedSink) {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("无法读取所选文件")
            input.use { stream ->
                val buffer = ByteArray(64 * 1024)
                var written = 0L
                var lastPercent = -1
                while (true) {
                    val read = stream.read(buffer)
                    if (read == -1) break
                    sink.write(buffer, 0, read)
                    written += read
                    if (contentLength > 0) {
                        val percent = ((written * 100) / contentLength).toInt()
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(percent / 100f)
                        }
                    }
                }
            }
        }
    }
}
