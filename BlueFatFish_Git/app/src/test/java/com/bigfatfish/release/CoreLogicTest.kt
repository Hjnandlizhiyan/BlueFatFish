package com.bigfatfish.release

import com.bigfatfish.release.data.AppJson
import com.bigfatfish.release.data.model.ChatMessage
import com.bigfatfish.release.data.model.ChatRequestBody
import com.bigfatfish.release.data.model.ContentBlock
import com.bigfatfish.release.data.model.ImageUrlDetail
import com.bigfatfish.release.data.model.MessageContent
import com.bigfatfish.release.data.model.ThinkingConfig
import com.bigfatfish.release.data.model.ToolDeclaration
import com.bigfatfish.release.data.remote.FilesApi
import com.bigfatfish.release.data.remote.PricingMarkdownParser
import com.bigfatfish.release.data.remote.PricingRuleParser
import com.bigfatfish.release.data.remote.SseParser
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 纯逻辑单元测试：序列化兼容、SSE 解析、价格 Markdown 解析。
 * 这些是最容易在联调时出错、又不需要设备就能验证的部分。
 */
class CoreLogicTest {

    // ===================== 消息内容序列化 =====================

    @Test
    fun `纯文本消息编码为字符串`() {
        val message = ChatMessage(role = "user", content = "你好")
        val json = AppJson.encodeToString(message)
        assertEquals("""{"role":"user","content":"你好"}""", json)
    }

    @Test
    fun `旧版字符串内容可以解码`() {
        val message = AppJson.decodeFromString<ChatMessage>("""{"role":"user","content":"旧数据"}""")
        assertEquals("旧数据", message.plainText)
        assertTrue(message.content is MessageContent.Text)
    }

    @Test
    fun `旧会话结构可以完整解码`() {
        val raw = """
            [{"id":"s1","title":"旧对话","updatedAt":1700000000000,
              "messages":[{"id":"m1","role":"user","content":"你好"},
                          {"id":"m2","role":"assistant","content":"你好，有什么可以帮你？"}]}]
        """.trimIndent()
        val sessions = AppJson.decodeFromString<List<com.bigfatfish.release.data.model.ChatSession>>(raw)
        assertEquals(1, sessions.size)
        assertEquals("旧对话", sessions[0].title)
        assertEquals("你好", sessions[0].messages[0].plainText)
        assertEquals(2, sessions[0].messages.size)
    }

    @Test
    fun `内容块数组编码带 type 判别字段`() {
        val message = ChatMessage(
            role = "user",
            content = MessageContent.Blocks(
                listOf(
                    ContentBlock.Text("看看这个"),
                    ContentBlock.File(file_id = "file-api-1")
                )
            )
        )
        val json = AppJson.encodeToString(message)
        assertTrue(json.contains(""""type":"text""""))
        assertTrue(json.contains(""""type":"file""""))
        assertTrue(json.contains(""""file_id":"file-api-1""""))
        // 本地展示字段不应进入请求体
        assertTrue(!json.contains("attachment_names"))
    }

    @Test
    fun `图片块结构与官方一致`() {
        val block = ContentBlock.ImageUrl(ImageUrlDetail("data:image/png;base64,AAA", "low"))
        val json = AppJson.encodeToString(ContentBlock.serializer(), block)
        assertEquals(
            """{"type":"image_url","image_url":{"url":"data:image/png;base64,AAA","detail":"low"}}""",
            json
        )

        val decoded = AppJson.decodeFromString(ContentBlock.serializer(), json)
        assertTrue(decoded is ContentBlock.ImageUrl)
    }

    @Test
    fun `联网工具未开启时请求体不含 tools 字段`() {
        val body = ChatRequestBody(
            model = "deepseek-flash",
            messages = listOf(ChatMessage(role = "user", content = "hi")),
            thinking = ThinkingConfig("disabled"),
            tools = null,
            stream = false
        )
        val json = AppJson.encodeToString(body)
        assertTrue(!json.contains("\"tools\""))
    }

    @Test
    fun `开启联网时声明两个服务端工具`() {
        val body = ChatRequestBody(
            model = "deepseek-flash",
            messages = listOf(ChatMessage(role = "user", content = "今天天气")),
            thinking = ThinkingConfig("enabled"),
            tools = listOf(ToolDeclaration.webSearch(), ToolDeclaration.readUrl()),
            stream = true
        )
        val json = AppJson.encodeToString(body)
        assertTrue(json.contains(""""type":"deepseek_web_search""""))
        assertTrue(json.contains(""""type":"deepseek_read_url""""))
        assertTrue(json.contains(""""stream":true"""))
    }

    @Test
    fun `多轮回传保留 server_tool_calls 但去掉本地 id`() {
        val raw = """
            {"role":"assistant","content":"答案",
             "server_tool_calls":[{"index":0,"reasoning_content":"",
               "calls":[{"index":0,"id":"srvtoolu_1","type":"deepseek_read_url","kind":"read_link",
                         "status":"completed","signature":"abc"}]}]}
        """.trimIndent()
        val message = AppJson.decodeFromString<ChatMessage>(raw)
        assertNotNull(message.server_tool_calls)
        assertEquals("abc", message.server_tool_calls!![0].calls[0].signature)
    }

    // ===================== SSE =====================

    @Test
    fun `解析数据行与结束标记`() {
        val data = SseParser.parseLine("""data: {"choices":[]}""")
        assertTrue(data is SseParser.Line.Data)
        assertEquals("""{"choices":[]}""", (data as SseParser.Line.Data).payload)

        assertTrue(SseParser.parseLine("data: [DONE]") is SseParser.Line.Done)
        assertTrue(SseParser.parseLine(": keep-alive") is SseParser.Line.Ignore)
        assertTrue(SseParser.parseLine("") is SseParser.Line.Ignore)
        assertTrue(SseParser.parseLine("event: message") is SseParser.Line.Ignore)
    }

    // ===================== 价格规则 =====================

    @Test
    fun `高峰期规则支持不含法定节假日的新措辞`() {
        val text = "北京时间周一至周五（不含中国法定节假日）9:00 - 12:00、14:00 - 18:00 为高峰时段"
        val windows = PricingRuleParser.extractWindows(text)
        assertEquals(2, windows.size)
        assertEquals(listOf(1, 2, 3, 4, 5), windows[0].days)
        assertEquals(9 * 60, windows[0].startMinute)
        assertEquals(12 * 60, windows[0].endMinute)
        assertEquals(14 * 60, windows[1].startMinute)
        assertEquals(18 * 60, windows[1].endMinute)
    }

    @Test
    fun `高峰期规则兼容旧措辞`() {
        val text = "高峰时段为北京时间周一至周五 09:00-12:00（其余为空闲时段）"
        val windows = PricingRuleParser.extractWindows(text)
        assertEquals(1, windows.size)
        assertEquals(9 * 60, windows[0].startMinute)
    }

    // ===================== 价格 Markdown 解析 =====================

    @Test
    fun `解析官方 Markdown 价目表`() {
        val markdown = """
            北京时间周一至周五（不含中国法定节假日）9:00 - 12:00、14:00 - 18:00 为高峰时段；其余时段为空闲时段。

            | 模型 | 模型 | 模型 | deepseek-flash | deepseek-v4-pro |
            | --- | --- | --- | --- | --- |
            | 模型版本 | 模型版本 | 模型版本 | DeepSeek-V4.1-Flash-1017 | DeepSeek-V4-Pro-0813 |
            | 价格 | 百万tokens输入（缓存命中） | 空闲时段 | 0.02元 | 0.15元 |
            | 价格 | 百万tokens输入（缓存命中） | 高峰时段 | 0.04元 | 0.30元 |
            | 价格 | 百万tokens输入（缓存未命中） | 空闲时段 | 1元 | 4.5元 |
            | 价格 | 百万tokens输入（缓存未命中） | 高峰时段 | 2元 | 9.0元 |
            | 价格 | 百万tokens输出 | 空闲时段 | 4元 | 13.5元 |
            | 价格 | 百万tokens输出 | 高峰时段 | 8元 | 27.0元 |
        """.trimIndent()

        val pricing = PricingMarkdownParser.parse(markdown)
        assertNotNull(pricing)
        assertEquals(2, pricing!!.windows.size)
        assertEquals(2, pricing.models.size)
        assertEquals("fetch_api", pricing.source)

        val flash = pricing.models[0]
        assertEquals("deepseek-flash", flash.model)
        assertEquals("DeepSeek-V4.1-Flash-1017", flash.version)
        assertEquals(3, flash.items.size)
        assertEquals("0.02", flash.items[0].idle)
        assertEquals("0.04", flash.items[0].peak)
        assertEquals("27.0", pricing.models[1].items[2].peak)
    }

    @Test
    fun `缺少规则句或表格时返回 null`() {
        assertNull(PricingMarkdownParser.parse("这里没有任何价目表"))
    }

    @Test
    fun `解析真实抓取的官网 Markdown 快照`() {
        val text = resource("pricing-sample.md")

        val pricing = PricingMarkdownParser.parse(text)
        assertNotNull(pricing)
        assertEquals("fetch_api", pricing!!.source)

        // 时段规则来自脚注里的那句话
        assertEquals(2, pricing.windows.size)
        assertEquals(listOf(1, 2, 3, 4, 5), pricing.windows[0].days)
        assertEquals(9 * 60, pricing.windows[0].startMinute)
        assertEquals(14 * 60, pricing.windows[1].startMinute)

        // 两个模型、每个三条计价项
        assertEquals(2, pricing.models.size)
        val flash = pricing.models[0]
        assertEquals("deepseek-flash", flash.model)
        assertEquals("DeepSeek-V4.1-Flash-1017", flash.version)
        assertEquals(3, flash.items.size)
        assertEquals("0.02", flash.items[0].idle)
        assertEquals("0.04", flash.items[0].peak)
        assertEquals("1", flash.items[1].idle)
        assertEquals("2", flash.items[1].peak)
        assertEquals("4", flash.items[2].idle)
        assertEquals("8", flash.items[2].peak)

        val pro = pricing.models[1]
        assertEquals("deepseek-v4-pro", pro.model)
        assertEquals("DeepSeek-V4-Pro-0813", pro.version)
        assertEquals("0.15", pro.items[0].idle)
        assertEquals("0.30", pro.items[0].peak)
        assertEquals("27.0", pro.items[2].peak)
    }

    // ===================== 上传表单 =====================

    @Test
    fun `multipart 表单中 purpose 必须排在 file 之前`() {
        val fileBody = "dummy".toRequestBody("application/pdf".toMediaType())
        val multipart = FilesApi.buildUploadMultipart(
            purpose = FilesApi.PURPOSE_TEXT_RECOGNITION,
            fileName = "a.pdf",
            fileBody = fileBody
        )
        assertEquals(2, multipart.size)
        val first = multipart.part(0).headers?.get("Content-Disposition").orEmpty()
        val second = multipart.part(1).headers?.get("Content-Disposition").orEmpty()
        assertTrue(first.contains("""name="purpose""""))
        assertTrue(second.contains("""name="file""""))
        assertTrue(second.contains("""filename="a.pdf""""))
    }

    // ===================== 真实抓包夹具 =====================

    private fun resource(name: String): String =
        javaClass.classLoader!!.getResourceAsStream(name)!!
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

    @Test
    fun `解析真实流式响应分片`() {
        val text = resource("chat-stream.sse")
        val content = StringBuilder()
        var finishReason: String? = null
        var usage: com.bigfatfish.release.data.model.Usage? = null
        var chunkCount = 0
        var done = false

        for (line in text.lineSequence()) {
            when (val parsed = SseParser.parseLine(line)) {
                is SseParser.Line.Ignore -> Unit
                is SseParser.Line.Done -> done = true
                is SseParser.Line.Data -> {
                    val chunk = AppJson.decodeFromString<com.bigfatfish.release.data.model.ChatStreamChunk>(parsed.payload)
                    chunkCount++
                    chunk.usage?.let { usage = it }
                    val choice = chunk.choices.firstOrNull() ?: continue
                    content.append(choice.delta.content.orEmpty())
                    choice.finish_reason?.let { finishReason = it }
                }
            }
        }

        assertTrue(done)
        assertTrue("分片数量应大于 10，实际 $chunkCount", chunkCount > 10)
        assertEquals("stop", finishReason)
        assertTrue("正文不应为空", content.isNotEmpty())
        // 真实响应用的是 OpenAI 字段名 prompt_tokens / completion_tokens
        assertNotNull(usage)
        assertEquals(8, usage!!.inputTokens)
        assertEquals(33, usage!!.outputTokens)
        assertEquals(41, usage!!.totalTokens)
    }

    @Test
    fun `解析真实官网 HTML 快照`() {
        val html = resource("pricing-sample.html")
        val pricing = com.bigfatfish.release.data.remote.PricingHtmlParser.parse(html)
        assertNotNull(pricing)
        assertEquals("html", pricing!!.source)
        assertEquals(2, pricing.windows.size)
        assertEquals(9 * 60, pricing.windows[0].startMinute)
        assertEquals(2, pricing.models.size)
        assertEquals("deepseek-flash", pricing.models[0].model)
        assertEquals("DeepSeek-V4.1-Flash-1017", pricing.models[0].version)
        assertEquals("deepseek-v4-pro", pricing.models[1].model)
        assertEquals("0.02", pricing.models[0].items[0].idle)
        assertEquals("0.04", pricing.models[0].items[0].peak)
        assertEquals("27.0", pricing.models[1].items[2].peak)
    }

    @Test
    fun `解析真实联网工具响应`() {
        val json = resource("chat-websearch.json")
        val response = AppJson.decodeFromString<com.bigfatfish.release.data.model.ChatResponse>(json)
        val message = response.choices.first().message

        val step = message.server_tool_calls!!.first()
        val call = step.calls.first()
        assertEquals("deepseek_web_search", call.type)
        assertEquals("search", call.kind)
        assertEquals("search", call.action!!.type)
        assertTrue(call.action!!.queries!!.size >= 2)
        assertTrue(call.sources!!.isNotEmpty())
        assertEquals("completed", call.status)

        assertTrue(message.annotations!!.isNotEmpty())
        val citation = message.annotations!!.first().url_citation!!
        assertTrue(citation.url.startsWith("https://"))
        assertTrue(citation.end_index > citation.start_index)

        assertEquals(2, response.usage!!.server_tool_use!!.tool_search)
    }

    @Test
    fun `解析真实流式联网搜索分片`() {
        val text = resource("websearch-stream.sse")
        val events = mutableListOf<com.bigfatfish.release.data.model.ServerToolEvent>()
        var finishedCalls: List<com.bigfatfish.release.data.model.ServerToolCallStep>? = null
        var finishedAnnotations: List<com.bigfatfish.release.data.model.UrlCitation>? = null
        var usage: com.bigfatfish.release.data.model.Usage? = null
        var finishReason: String? = null

        for (line in text.lineSequence()) {
            val parsed = SseParser.parseLine(line)
            if (parsed !is SseParser.Line.Data) continue
            val chunk = AppJson.decodeFromString<com.bigfatfish.release.data.model.ChatStreamChunk>(parsed.payload)
            chunk.usage?.let { usage = it }
            val choice = chunk.choices.firstOrNull() ?: continue
            choice.server_tool_event?.let { events.add(it) }
            choice.finish_reason?.let {
                finishReason = it
                finishedCalls = choice.delta.server_tool_calls
                finishedAnnotations = choice.delta.annotations
            }
        }

        assertEquals("stop", finishReason)

        // 三种进度事件：思考结束 → 调用开始 → 调用完成
        val started = events.firstOrNull { it.type == com.bigfatfish.release.data.model.ServerToolEvent.CALL_STARTED }
        val completed = events.firstOrNull { it.type == com.bigfatfish.release.data.model.ServerToolEvent.CALL_COMPLETED }
        assertNotNull(events.firstOrNull { it.type == com.bigfatfish.release.data.model.ServerToolEvent.STEP_REASONING_DONE })
        assertNotNull(started)
        assertNotNull(completed)

        assertEquals("deepseek_web_search", started!!.call!!.type)
        assertEquals("search", started!!.call!!.action!!.type)
        assertTrue(started!!.call!!.action!!.queries!!.isNotEmpty())
        assertEquals("completed", completed!!.call!!.status)
        assertTrue(completed!!.call!!.sources!!.isNotEmpty())

        // 完整的工具调用与引用只在最后一个分片下发
        assertNotNull(finishedCalls)
        assertTrue(finishedCalls!!.isNotEmpty())
        assertNotNull(finishedAnnotations)
        assertTrue(finishedAnnotations!!.isNotEmpty())
        assertTrue((usage!!.server_tool_use!!.tool_search) >= 1)
    }

    // ===================== Markdown 渲染 =====================

    @Test
    fun `markdown 标题与列表被解析`() {
        val blocks = com.bigfatfish.release.markdown.parseMarkdownBlocks(
            "### 🧸 周边信息\n\n- 材质：聚酯纤维\n- 全高：170mm"
        )
        assertEquals(3, blocks.size)
        val heading = blocks[0] as com.bigfatfish.release.markdown.MarkdownBlock.Heading
        assertEquals(3, heading.level)
        assertEquals("🧸 周边信息", heading.text)
        val first = blocks[1] as com.bigfatfish.release.markdown.MarkdownBlock.ListItem
        assertEquals("•", first.marker)
        assertTrue(first.text.contains("聚酯纤维"))
    }

    @Test
    fun `星号列表不会被当成斜体`() {
        val blocks = com.bigfatfish.release.markdown.parseMarkdownBlocks("* 第一条\n* 第二条")
        assertEquals(2, blocks.size)
        assertTrue(blocks.all { it is com.bigfatfish.release.markdown.MarkdownBlock.ListItem })
    }

    @Test
    fun `行内粗体、公式与代码被分词`() {
        val tokens = com.bigfatfish.release.markdown.tokenizeInline("**作曲**。公式 \$x^2+y^2\$ 与 `code`")
        assertEquals(com.bigfatfish.release.markdown.InlineKind.BOLD, tokens[0].kind)
        assertEquals("作曲", tokens[0].text)
        assertTrue(tokens.any { it.kind == com.bigfatfish.release.markdown.InlineKind.MATH && it.text == "x^2+y^2" })
        assertTrue(tokens.any { it.kind == com.bigfatfish.release.markdown.InlineKind.CODE && it.text == "code" })
    }

    @Test
    fun `代码块保留原样`() {
        val blocks = com.bigfatfish.release.markdown.parseMarkdownBlocks("```kotlin\nval a = 1\n```")
        assertEquals(1, blocks.size)
        val code = blocks[0] as com.bigfatfish.release.markdown.MarkdownBlock.Code
        assertEquals("kotlin", code.language)
        assertEquals("val a = 1", code.code)
    }

    @Test
    fun `链接标记被识别并带出地址`() {
        val tokens = com.bigfatfish.release.markdown.tokenizeInline("见 [文档](https://example.com)")
        val link = tokens.first { it.kind == com.bigfatfish.release.markdown.InlineKind.LINK }
        assertEquals("文档", link.text)
        assertEquals("https://example.com", link.href)
    }

    // ===================== 回答版本 =====================

    @Test
    fun `回答版本可以累积与切换`() {
        val first = ChatMessage(id = "a1", role = "assistant", content = "第一次")
        val twoVersions = first.withNewVariant(
            com.bigfatfish.release.data.model.MessageVariant(
                com.bigfatfish.release.data.model.MessageContent.Text("第二次")
            )
        )
        assertEquals(2, twoVersions.variantCount)
        assertEquals(1, twoVersions.variantIndex)
        assertEquals("第二次", twoVersions.plainText)

        val back = twoVersions.withVariant(0)
        assertEquals("第一次", back.plainText)
        assertEquals(0, back.variantIndex)
    }

    @Test
    fun `版本列表会随会话一起序列化`() {
        val message = ChatMessage(id = "a1", role = "assistant", content = "v1")
            .withNewVariant(
                com.bigfatfish.release.data.model.MessageVariant(
                    com.bigfatfish.release.data.model.MessageContent.Text("v2")
                )
            )
        val json = AppJson.encodeToString(message)
        assertTrue(json.contains("variants"))
        val decoded = AppJson.decodeFromString<ChatMessage>(json)
        assertEquals(2, decoded.variantCount)
        assertEquals("v2", decoded.plainText)
    }

    // ===================== 文档导出 =====================

    private fun unzip(bytes: ByteArray): Map<String, String> {
        val result = mutableMapOf<String, String>()
        java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                result[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                entry = zip.nextEntry
            }
        }
        return result
    }

    @Test
    fun `导出的 docx 含必要部件且 XML 转义正确`() {
        val bytes = com.bigfatfish.release.export.DocxExporter.build(
            "### 标题\n\n正文 **加粗** & <尖括号>\n\n- 列表项"
        )
        val entries = unzip(bytes)
        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("_rels/.rels"))
        assertTrue(entries.containsKey("word/document.xml"))
        assertTrue(entries.containsKey("word/styles.xml"))
        assertTrue(entries.containsKey("word/_rels/document.xml.rels"))

        val doc = entries.getValue("word/document.xml")
        assertTrue(doc.contains("Heading3"))
        assertTrue(doc.contains("<w:b/>"))
        assertTrue(doc.contains("&amp;"))
        assertTrue(doc.contains("&lt;尖括号&gt;"))
        assertTrue(doc.contains("标题"))
        assertTrue(doc.contains("列表项"))
    }

    @Test
    fun `纯文本导出会去掉 Markdown 标记`() {
        val plain = com.bigfatfish.release.markdown.markdownToPlainText("### 标题\n\n- **要点**：`code`")
        assertTrue(plain.contains("标题"))
        assertTrue(plain.contains("• 要点：code"))
        assertFalse(plain.contains("**"))
        assertFalse(plain.contains("#"))
    }

    // ===================== 法定节假日 =====================

    private fun beijing(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): java.util.Calendar =
        java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Shanghai")).apply {
            clear()
            set(year, month - 1, day, hour, minute, 0)
        }

    @Test
    fun `法定节假日不算高峰时段`() {
        val windows = com.bigfatfish.release.ui.price.DeepSeekPricing.DEFAULT_WINDOWS
        // 元旦 2026-01-02（周五）10:00
        org.junit.Assert.assertFalse(
            com.bigfatfish.release.ui.price.DeepSeekPricing.isPeak(beijing(2026, 1, 2, 10), windows)
        )
        // 春节 2026-02-17（周二）10:00
        org.junit.Assert.assertFalse(
            com.bigfatfish.release.ui.price.DeepSeekPricing.isPeak(beijing(2026, 2, 17, 10), windows)
        )
        // 国庆 2026-10-06（周二）15:00
        org.junit.Assert.assertFalse(
            com.bigfatfish.release.ui.price.DeepSeekPricing.isPeak(beijing(2026, 10, 6, 15), windows)
        )
        // 中秋 2026-09-25（周五）10:00
        org.junit.Assert.assertFalse(
            com.bigfatfish.release.ui.price.DeepSeekPricing.isPeak(beijing(2026, 9, 25, 10), windows)
        )
    }

    @Test
    fun `节假日结束后的工作日恢复高峰计费`() {
        val windows = com.bigfatfish.release.ui.price.DeepSeekPricing.DEFAULT_WINDOWS
        // 元旦后第一个工作日 2026-01-05（周一）
        org.junit.Assert.assertTrue(
            com.bigfatfish.release.ui.price.DeepSeekPricing.isPeak(beijing(2026, 1, 5, 10), windows)
        )
        // 春节后 2026-02-24（周二）
        org.junit.Assert.assertTrue(
            com.bigfatfish.release.ui.price.DeepSeekPricing.isPeak(beijing(2026, 2, 24, 10), windows)
        )
        // 国庆后 2026-10-08（周四）
        org.junit.Assert.assertTrue(
            com.bigfatfish.release.ui.price.DeepSeekPricing.isPeak(beijing(2026, 10, 8, 15), windows)
        )
        // 同一工作日的午休仍然空闲
        org.junit.Assert.assertFalse(
            com.bigfatfish.release.ui.price.DeepSeekPricing.isPeak(beijing(2026, 10, 8, 13), windows)
        )
    }

    @Test
    fun `节假日表覆盖信息可用于界面提示`() {
        assertTrue(com.bigfatfish.release.data.ChineseHolidayCalendar.hasTableFor(2026))
        org.junit.Assert.assertFalse(com.bigfatfish.release.data.ChineseHolidayCalendar.hasTableFor(2027))
        assertTrue(com.bigfatfish.release.data.ChineseHolidayCalendar.isHoliday("2026-10-01"))
        org.junit.Assert.assertFalse(com.bigfatfish.release.data.ChineseHolidayCalendar.isHoliday("2026-10-08"))
        assertTrue(com.bigfatfish.release.data.ChineseHolidayCalendar.coverageText().contains("2026"))
    }
}
