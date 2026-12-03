package com.bigfatfish.release.data.remote

import com.bigfatfish.release.data.model.PricingWindow

/**
 * 从「高峰时段」规则描述文字中解析时段窗口。
 *
 * 官方当前措辞（HTML 与 Markdown 一致）例如：
 * 「北京时间周一至周五（不含中国法定节假日）9:00 - 12:00、14:00 - 18:00 为高峰时段」
 *
 * 兼容旧措辞：「高峰时段为北京时间……（其余为空闲时段）」
 */
object PricingRuleParser {

    private val rulePatterns = listOf(
        Regex("""北京时间(.+?)为高峰时段"""),
        Regex("""高峰时段为北京时间(.+?)（其余为空闲时段）""")
    )

    private val timeRangeRegex = Regex("""(\d{1,2}):(\d{2})\s*[-–~至]\s*(\d{1,2}):(\d{2})""")

    private val dayRangeRegex = Regex("""周([一二三四五六日天])\s*至\s*周([一二三四五六日天])""")

    private val dayNameMap = mapOf(
        '一' to 1, '二' to 2, '三' to 3, '四' to 4,
        '五' to 5, '六' to 6, '日' to 7, '天' to 7
    )

    /** 从整页文本中定位规则句并解析时段窗口；找不到返回空列表 */
    fun extractWindows(text: String): List<PricingWindow> {
        val ruleText = rulePatterns
            .asSequence()
            .mapNotNull { it.find(text)?.groupValues?.get(1) }
            .firstOrNull()
            ?: return emptyList()
        return parseWindows(ruleText)
    }

    fun parseWindows(ruleText: String): List<PricingWindow> {
        val windows = mutableListOf<PricingWindow>()
        var currentDays: List<Int>? = null
        for (segment in ruleText.split("、", "，", ",")) {
            val days = parseDays(segment)
            if (days != null) currentDays = days
            val timeMatch = timeRangeRegex.find(segment) ?: continue
            val startMinute = timeMatch.groupValues[1].toInt() * 60 + timeMatch.groupValues[2].toInt()
            val endMinute = timeMatch.groupValues[3].toInt() * 60 + timeMatch.groupValues[4].toInt()
            val daysForSegment = days ?: currentDays ?: (1..7).toList()
            windows.add(PricingWindow(daysForSegment.sorted(), startMinute, endMinute))
        }
        return windows
    }

    /** 解析「周一至周五」「周一至周日」「周一、周三」「每天」等表述，返回 ISO 星期（1=周一） */
    fun parseDays(text: String): List<Int>? {
        if (text.contains("每天") || text.contains("每日") ||
            text.contains("周一至周日") || text.contains("周一至周天")
        ) {
            return (1..7).toList()
        }
        val range = dayRangeRegex.find(text)
        if (range != null) {
            val start = dayNameMap[range.groupValues[1][0]] ?: return null
            val end = dayNameMap[range.groupValues[2][0]] ?: return null
            return if (start <= end) (start..end).toList() else ((start..7) + (1..end)).toList()
        }
        val singles = Regex("""周([一二三四五六日天])""").findAll(text)
            .mapNotNull { dayNameMap[it.groupValues[1][0]] }
            .toList()
        return if (singles.isNotEmpty()) singles else null
    }
}
