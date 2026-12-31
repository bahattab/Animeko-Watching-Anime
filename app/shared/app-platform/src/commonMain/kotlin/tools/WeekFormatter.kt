/*
 * Copyright (C) 2024-2025 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.tools

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format.MonthNames
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

class WeekFormatter(
    private val getTimeNow: () -> Instant = { Clock.System.now() },
) {
    fun format(
        instance: Instant,
        strings: WeekFormatterStrings,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): String {
        return format(instance.toLocalDateTime(timeZone).date, strings, timeZone)
    }

    /**
     * 如果是本周内, 则显示周几;
     * 如果是下周, 则显示下周几;
     * 其他情况, 包括任意过去时间, 都显示为日期, 会尽量省略年份.
     */
    fun format(
        targetDate: LocalDate,
        strings: WeekFormatterStrings,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): String {
        val now = getTimeNow().toLocalDateTime(timeZone).date

        val startOfThisWeek = now.minus(now.dayOfWeek.ordinal, DateTimeUnit.DAY)
        val startOfNextWeek = startOfThisWeek.plus(7, DateTimeUnit.DAY)

        return when {
            targetDate in startOfThisWeek..<startOfNextWeek -> {
                val dayOfWeek = targetDate.dayOfWeek
                when (dayOfWeek.ordinal - now.dayOfWeek.ordinal) {
                    0 -> strings.today
                    1 -> strings.tomorrow
                    2 -> strings.dayAfterTomorrow
                    else -> strings.thisWeekday.withArgs(strings.weekdays[dayOfWeek.ordinal])
                }
            }

            targetDate >= startOfNextWeek && targetDate < startOfNextWeek.plus(7, DateTimeUnit.DAY) -> {
                val dayOfWeek = targetDate.dayOfWeek
                strings.nextWeekday.withArgs(strings.weekdays[dayOfWeek.ordinal])
            }

            else -> {
                val format = if (targetDate.year == now.year) strings.monthDay else strings.date
                format.withArgs(
                    targetDate.year.toString(),
                    targetDate.month.number.toString(),
                    targetDate.day.toString(),
                    MonthNames.ENGLISH_ABBREVIATED.names[targetDate.month.number - 1],
                )
            }
        }
    }

    companion object {
        val System = WeekFormatter()
    }
}

/**
 * [WeekFormatter] 使用的文案.
 *
 * @property weekdays 周一到周日
 * @property thisWeekday 本周的某天, `%1$s` 为 [weekdays] 中的一项
 * @property nextWeekday 下周的某天, `%1$s` 为 [weekdays] 中的一项
 * @property monthDay 今年的日期. 占位符依次为年、月、日和英文月份缩写, 各语言只引用自己需要的
 * @property date 其他年份的日期, 占位符与 [monthDay] 相同
 */
data class WeekFormatterStrings(
    val today: String,
    val tomorrow: String,
    val dayAfterTomorrow: String,
    val weekdays: List<String>,
    val thisWeekday: String,
    val nextWeekday: String,
    val monthDay: String,
    val date: String,
) {
    init {
        require(weekdays.size == 7) { "weekdays must have 7 items, but got ${weekdays.size}" }
    }
}

private fun String.withArgs(vararg args: String): String =
    args.foldIndexed(this) { index, acc, arg -> acc.replace("%${index + 1}\$s", arg) }
