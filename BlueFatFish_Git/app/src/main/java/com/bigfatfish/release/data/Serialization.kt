package com.bigfatfish.release.data

import kotlinx.serialization.json.Json

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    // 请求体里为 null 的可选字段直接省略，避免向官方接口发送 "tools": null 之类的空值
    explicitNulls = false
}
