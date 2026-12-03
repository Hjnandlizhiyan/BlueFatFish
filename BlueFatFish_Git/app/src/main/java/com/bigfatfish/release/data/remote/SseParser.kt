package com.bigfatfish.release.data.remote

/**
 * 极简 SSE 行解析器。
 *
 * 服务端在流式响应中会发送 `data: {...}` 分片，结束发 `data: [DONE]`，
 * 空闲时会发送 `: keep-alive` 注释行，另有空行分隔事件。
 * 这里只关心「数据行」与「结束」，其余一律忽略。
 */
object SseParser {

    sealed interface Line {
        data class Data(val payload: String) : Line
        data object Done : Line
        data object Ignore : Line
    }

    fun parseLine(rawLine: String): Line {
        val line = rawLine.trim()
        if (line.isEmpty()) return Line.Ignore
        // 注释行（: keep-alive）与 event: 等字段一律跳过
        if (!line.startsWith("data:")) return Line.Ignore
        val payload = line.removePrefix("data:").trim()
        if (payload.isEmpty()) return Line.Ignore
        if (payload == "[DONE]") return Line.Done
        return Line.Data(payload)
    }
}
