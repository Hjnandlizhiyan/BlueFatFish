package com.bigfatfish.release.data.remote

import com.bigfatfish.release.data.model.PricingItem
import com.bigfatfish.release.data.model.PricingModel
import com.bigfatfish.release.data.model.RemotePricing

/**
 * 解析 DeepSeek 官网「模型 & 价格」页（Docusaurus 渲染的 HTML）。
 *
 * 采用「尽力而为」策略：任一项解析失败即返回 null / 空列表，
 * 由调用方回退到内置数据，避免官网改版时出现错误结果。
 *
 * 时段规则文字部分统一交给 [PricingRuleParser]，与 Markdown 解析器共用一套逻辑。
 */
object PricingHtmlParser {

    private val priceRowRegex = Regex(
        """<td>(空闲|高峰)时段</td><td>([\d.]+)元</td><td>([\d.]+)元</td>"""
    )
    private val modelRegex = Regex(
        """>模型</td><td>(deepseek-[\w-]+)(?:<sup>.*?</sup>)?</td><td>(deepseek-[\w-]+)"""
    )
    private val versionRegex = Regex(
        """>模型版本</td><td>([^<]+)</td><td>([^<]+)</td>"""
    )

    fun parse(html: String): RemotePricing? {
        val windows = PricingRuleParser.extractWindows(html)
        val models = parseModels(html)
        if (windows.isEmpty() || models.isEmpty()) return null
        return RemotePricing(
            windows = windows,
            models = models,
            updatedAt = System.currentTimeMillis(),
            source = "html"
        )
    }

    private fun parseModels(html: String): List<PricingModel> {
        val nameMatch = modelRegex.find(html) ?: return emptyList()
        val name1 = nameMatch.groupValues[1]
        val name2 = nameMatch.groupValues[2]

        val versionMatch = versionRegex.find(html)
        val version1 = versionMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val version2 = versionMatch?.groupValues?.getOrNull(2)?.trim().orEmpty()

        val rows = priceRowRegex.findAll(html).map { match ->
            Triple(match.groupValues[1], match.groupValues[2], match.groupValues[3])
        }.toList()

        // 预期 6 行，顺序：缓存命中(空闲/高峰)、缓存未命中(空闲/高峰)、输出(空闲/高峰)
        if (rows.size < 6) return emptyList()
        val labels = listOf("输入（缓存命中）", "输入（缓存未命中）", "输出")
        val items1 = mutableListOf<PricingItem>()
        val items2 = mutableListOf<PricingItem>()
        for (i in labels.indices) {
            val idleRow = rows[i * 2]
            val peakRow = rows[i * 2 + 1]
            if (idleRow.first != "空闲" || peakRow.first != "高峰") return emptyList()
            items1.add(PricingItem(labels[i], peak = peakRow.second, idle = idleRow.second))
            items2.add(PricingItem(labels[i], peak = peakRow.third, idle = idleRow.third))
        }
        return listOf(
            PricingModel(name1, version1, items1),
            PricingModel(name2, version2, items2)
        )
    }
}
