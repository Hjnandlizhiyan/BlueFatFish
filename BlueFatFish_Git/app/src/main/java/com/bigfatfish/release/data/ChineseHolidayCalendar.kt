package com.bigfatfish.release.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * 中国法定节假日表（北京时间）。
 *
 * 用途：DeepSeek 官方计费规则为「北京时间周一至周五（**不含中国法定节假日**）
 * 9:00–12:00、14:00–18:00 为高峰时段」，节假日落在工作日也应算空闲时段。
 *
 * 数据来源：国务院办公厅《关于 2026 年部分节假日安排的通知》
 * （国办发明电〔2025〕7 号，https://www.gov.cn/zhengce/zhengceku/202511/content_7047091.htm）
 *
 * 维护说明：
 * - 每年国务院办公厅会发布次年放假安排，需要在表格里追加新年度的日期
 * - 只登记「放假」的日期；调休上班的周末（如 2026-01-04、2026-02-14）按字面规则仍属周末，
 *   本来就不在周一至周五的高峰窗口内，无需特殊处理
 * - 表中没有的年份会退化为「只按星期几判断」，不会报错
 */
object ChineseHolidayCalendar {

    /** 内置表格覆盖的年份 */
    val tableYears: Set<Int> = setOf(2026)

    private val beijingZone: TimeZone = TimeZone.getTimeZone("Asia/Shanghai")
    private val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = beijingZone
    }

    /** 2026 年放假日期（元旦 / 春节 / 清明 / 劳动节 / 端午 / 中秋 / 国庆，共 33 天） */
    private val holidays2026: Set<String> = buildSet {
        // 一、元旦：1 月 1 日至 3 日
        addAll(days("2026-01-01", 3))
        // 二、春节：2 月 15 日至 23 日（9 天）
        addAll(days("2026-02-15", 9))
        // 三、清明节：4 月 4 日至 6 日
        addAll(days("2026-04-04", 3))
        // 四、劳动节：5 月 1 日至 5 日（5 天）
        addAll(days("2026-05-01", 5))
        // 五、端午节：6 月 19 日至 21 日
        addAll(days("2026-06-19", 3))
        // 六、中秋节：9 月 25 日至 27 日
        addAll(days("2026-09-25", 3))
        // 七、国庆节：10 月 1 日至 7 日（7 天）
        addAll(days("2026-10-01", 7))
    }

    private val holidays: Set<String> = holidays2026

    /** 生成从 start 开始连续 count 天的日期键 */
    private fun days(start: String, count: Int): List<String> {
        val out = ArrayList<String>(count)
        val calendar = Calendar.getInstance(beijingZone).apply {
            time = keyFormat.parse(start) ?: return emptyList()
        }
        repeat(count) {
            out.add(keyFormat.format(calendar.time))
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }
        return out
    }

    /** 是否法定节假日；传入的 calendar 应已设为北京时间 */
    fun isHoliday(calendar: Calendar): Boolean = isHoliday(keyFormat.format(calendar.time))

    /** 日期键形如 2026-10-01 */
    fun isHoliday(dateKey: String): Boolean = dateKey in holidays

    /** 某年是否已有节假日表，用于界面上提示数据新鲜度 */
    fun hasTableFor(year: Int): Boolean = year in tableYears

    /** 展示用：内置表格覆盖的年份描述 */
    fun coverageText(): String = tableYears.sorted().joinToString("、") + " 年"
}
