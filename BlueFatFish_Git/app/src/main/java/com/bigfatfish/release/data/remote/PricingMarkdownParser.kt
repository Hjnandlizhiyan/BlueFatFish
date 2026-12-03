package com.bigfatfish.release.data.remote

import com.bigfatfish.release.data.model.PricingItem
import com.bigfatfish.release.data.model.PricingModel
import com.bigfatfish.release.data.model.RemotePricing

/**
 * 解析官方 Fetch API 返回的 Markdown 版「模型 & 价格」页。
 *
 * 与 [PricingHtmlParser] 一样是「尽力而为」：任一步失败即返回 null，
 * 由调用方回退到 HTML 脚本或内置数据。
 *
 * 真实页面结构（2026-12 抓取，见 test/resources/pricing-sample.md）有几个坑：
 * - 表格行**没有**首尾竖线：`模型 | deepseek-flash(1) | deepseek-v4-pro`
 * - 模型名带脚注角标：`deepseek-flash(1)`，需要先清洗
 * - 计价项标签会跨行：`价格(2) | 百万tokens输入` + 下一行 `（缓存命中）`
 * - 同一计价项的高峰行**不带标签**，必须沿用上一行的标签
 * - 页面里还有 Search/Fetch、OCR、语音等多张表，靠「必须出现空闲/高峰时段」过滤
 */
object PricingMarkdownParser {

    private val modelIdRegex = Regex("""^deepseek-[a-z0-9.\-]+$""")
    private val versionRegex = Regex("""^DeepSeek-V[\w.\-]+$""")
    private val priceRegex = Regex("""^(\d+(?:\.\d+)?)\s*元?$""")
    private val footnoteRefRegex = Regex("""\(\d+\)""")
    private val supRegex = Regex("""<sup>.*?</sup>""", RegexOption.DOT_MATCHES_ALL)
    private val footnoteLineRegex = Regex("""^\(\d+\)""")

    private val labels = listOf("输入（缓存命中）", "输入（缓存未命中）", "输出")

    fun parse(markdown: String): RemotePricing? {
        val windows = PricingRuleParser.extractWindows(markdown)
        val models = parseModels(markdown) ?: return null
        if (windows.isEmpty()) return null
        return RemotePricing(
            windows = windows,
            models = models,
            updatedAt = System.currentTimeMillis(),
            source = "fetch_api"
        )
    }

    private fun parseModels(markdown: String): List<PricingModel>? {
        var names: List<String>? = null
        var versions: List<String>? = null
        // label -> ("idle"|"peak") -> (第一列价格, 第二列价格)
        val collected = mutableMapOf<String, MutableMap<String, Pair<String, String>>>()

        // 跨行累积的标签文本（"百万tokens输入" 与 "（缓存命中）" 分处两行）
        val pending = StringBuilder()
        // 最近一次成功识别的计价项，供「不带标签的高峰行」复用
        var lastLabel: String? = null

        for (rawLine in markdown.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            // 标题视为表格分界，清掉遗留标签
            if (line.startsWith("#")) {
                pending.setLength(0)
                lastLabel = null
                continue
            }
            // 脚注正文（(1) …）不参与解析
            if (footnoteLineRegex.containsMatchIn(line)) continue

            if (!line.contains('|')) {
                // 表格内的续行标签：短文本才累积，避免把正文段落吸进来
                if (line.length <= 40) pending.append(' ').append(line)
                continue
            }

            val cells = line.split('|').map { cleanCell(it) }.filter { it.isNotEmpty() }
            if (cells.isEmpty()) continue

            if (names == null) {
                val ids = cells.mapNotNull { modelIdOf(it) }
                if (ids.size >= 2) names = ids.take(2)
            }
            if (versions == null) {
                val vers = cells.filter { versionRegex.matches(it) }
                if (vers.size >= 2) versions = vers.take(2)
            }

            val period = cells.firstOrNull { it == "空闲时段" || it == "高峰时段" }
            val prices = cells.mapNotNull { priceRegex.find(it)?.groupValues?.get(1) }
            if (period == null || prices.size < 2) {
                pending.append(' ').append(cells.joinToString(" "))
                continue
            }

            val candidate = pending.toString() + " " + cells.joinToString(" ")
            val label = classify(candidate) ?: lastLabel
            if (label == null) {
                pending.setLength(0)
                continue
            }
            lastLabel = label
            val slot = if (period == "空闲时段") "idle" else "peak"
            val bucket = collected.getOrPut(label) { mutableMapOf() }
            if (!bucket.containsKey(slot)) {
                bucket[slot] = prices[0] to prices[1]
            }
            pending.setLength(0)
        }

        val modelNames = names ?: return null
        val modelVersions = versions ?: listOf("", "")

        val items1 = mutableListOf<PricingItem>()
        val items2 = mutableListOf<PricingItem>()
        for (label in labels) {
            val bucket = collected[label] ?: return null
            val idle = bucket["idle"] ?: return null
            val peak = bucket["peak"] ?: return null
            // 前一列价格属于 deepseek-flash，后一列属于 deepseek-v4-pro
            items1.add(PricingItem(label, peak = peak.first, idle = idle.first))
            items2.add(PricingItem(label, peak = peak.second, idle = idle.second))
        }

        return listOf(
            PricingModel(modelNames[0], modelVersions.getOrElse(0) { "" }, items1),
            PricingModel(modelNames[1], modelVersions.getOrElse(1) { "" }, items2)
        )
    }

    /** 去掉脚注角标、`<sup>` 标签与首尾空白 */
    private fun cleanCell(cell: String): String {
        return cell
            .replace(supRegex, "")
            .replace(footnoteRefRegex, "")
            .trim()
    }

    private fun modelIdOf(cell: String): String? =
        if (modelIdRegex.matches(cell)) cell else null

    private fun classify(text: String): String? = when {
        text.contains("缓存命中") && !text.contains("未命中") -> labels[0]
        text.contains("未命中") -> labels[1]
        text.contains("输出") -> labels[2]
        else -> null
    }
}
