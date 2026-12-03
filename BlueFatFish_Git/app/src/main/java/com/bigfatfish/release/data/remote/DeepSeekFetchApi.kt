package com.bigfatfish.release.data.remote

import com.bigfatfish.release.data.AppJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 官方 Fetch 接口：把网页抓取成 Markdown 正文。
 *
 * `POST /v1/tools/fetch`，按次计费（5 元 / 1000 次成功请求），
 * 只有返回 200 且拿到正文才计费，失败不计费。
 */
object DeepSeekFetchApi {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val JSON = "application/json".toMediaType()

    @Serializable
    data class FetchedPage(
        val title: String = "",
        val content: String = ""
    )

    @Serializable
    private data class FetchRequest(val url: String)

    suspend fun fetch(apiKey: String, url: String): FetchedPage = withContext(Dispatchers.IO) {
        val body = AppJson.encodeToString(FetchRequest(url))
        val request = Request.Builder()
            .url("${DeepSeekApi.BASE_URL}/v1/tools/fetch")
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(body.toRequestBody(JSON))
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string() ?: ""
                if (response.code != 200) throw fetchError(response.code, text)
                AppJson.decodeFromString<FetchedPage>(text)
            }
        } catch (e: IOException) {
            throw Exception("抓取失败：用户未联网")
        }
    }

    private fun fetchError(code: Int, body: String): Exception {
        val message = when (code) {
            400 -> "请求参数不合法"
            401 -> "密钥无效"
            402 -> "账户余额不足，无法使用 Fetch 接口"
            403 -> "该链接被安全策略拒绝"
            404 -> "未能获取网页内容"
            408 -> "读取超时"
            413 -> "请求体过大"
            429 -> "请求过于频繁（QPS 超限）"
            500 -> "服务内部错误"
            504 -> "下游请求超时"
            else -> "HTTP $code: ${body.take(160)}"
        }
        return Exception(message)
    }
}
