package com.airbridge.relay.core

import java.time.LocalDate

/** 中国大陆统一放假调休安排。按手机本地日期查询，不联网、不读取用户日历。 */
internal object ChinaWorkCalendar {
    // 月日写作 MMDD 的整数值，跨月区间只对真实日期查询。
    private class Schedule(val holidays: List<IntRange>, val makeUpDays: Set<Int>)

    // 每年按国务院办公厅通知追加。表外年份按周一至周五处理，界面同步提示。
    private val schedules = mapOf(
        // https://www.forestry.gov.cn/c/www/szxx/594663.jhtml
        2025 to Schedule(
            holidays = listOf(101..101, 128..204, 404..406, 501..505, 531..602, 1001..1008),
            makeUpDays = setOf(126, 208, 427, 928, 1011)
        ),
        // https://www.beijing.gov.cn/zhengce/zhengcefagui/202511/t20251104_4258873.html
        2026 to Schedule(
            holidays = listOf(101..103, 215..223, 404..406, 501..505, 619..621, 925..927, 1001..1007),
            makeUpDays = setOf(104, 214, 228, 509, 920, 1010)
        ),
        // https://chinajob.mohrss.gov.cn/h5/c/2026-11-09/635850.shtml
        2027 to Schedule(
            holidays = listOf(101..103, 205..213, 403..405, 501..505, 609..609, 915..915, 1001..1007),
            makeUpDays = setOf(131, 214, 508, 926, 1009)
        )
    )

    fun covers(year: Int) = year in schedules

    fun isWorkday(date: LocalDate): Boolean {
        val schedule = schedules[date.year]
        if (schedule != null) {
            val day = date.monthValue * 100 + date.dayOfMonth
            if (day in schedule.makeUpDays) return true
            if (schedule.holidays.any { day in it }) return false
        }
        return date.dayOfWeek.value <= 5
    }
}
