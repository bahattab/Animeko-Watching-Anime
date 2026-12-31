/*
 * Copyright (C) 2024-2025 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.tools

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format.DateTimeFormat
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

private val yyyyMMdd = LocalDateTime.Format {
    year()
    char('-')
    monthNumber()
    char('-')
    day()
    char(' ')
    hour()
    char(':')
    minute()
}

/**
 * @see formatDateTime
 */
// TimeFormatterTest
class TimeFormatter(
    private val formatterWithTime: DateTimeFormat<LocalDateTime> = yyyyMMdd,
    private val formatterWithoutTime: DateTimeFormat<LocalDateTime> = yyyyMMdd,
    private val getTimeNow: () -> Instant = { Clock.System.now() },
    private val strings: TimeFormatterStrings = TimeFormatterStrings.English,
) {
    fun format(timestamp: Long, showTime: Boolean = true): String {
        return format(Instant.fromEpochMilliseconds(timestamp), showTime)
    }

    fun format(instant: Instant, showTime: Boolean = true): String {
        val now = getTimeNow()

        // written by ChatGPT
        return when (val differenceInSeconds = (now - instant).inWholeSeconds) {
            in 0..1L -> strings.justNow
            in 0..59 -> strings.secondsAgo.withValue(differenceInSeconds)
            in -60..0 -> strings.secondsLater.withValue(-differenceInSeconds)
            in 60..<3600 -> strings.minutesAgo.withValue(differenceInSeconds / 60)
            in -3600..-60 -> strings.minutesLater.withValue(-differenceInSeconds / 60)
            in 3600..<86400 -> strings.hoursAgo.withValue(differenceInSeconds / 3600)
            in -86400..<-3600 -> strings.hoursLater.withValue(-differenceInSeconds / 3600)
            in 86400..<86400 * 2 -> strings.daysAgo.withValue(differenceInSeconds / 86400)
            in -86400 * 2..<-86400 -> strings.daysLater.withValue(-differenceInSeconds / 86400)
            else -> getFormatter(showTime).format(instant.toLocalDateTime(TimeZone.currentSystemDefault()))
        }
    }

    private fun getFormatter(showTime: Boolean) =
        if (showTime) formatterWithTime else formatterWithoutTime
}

/**
 * [TimeFormatter] 使用的文案. 除 [justNow] 外都包含一个数值占位符 `%1$s`.
 */
data class TimeFormatterStrings(
    val justNow: String,
    val secondsAgo: String,
    val secondsLater: String,
    val minutesAgo: String,
    val minutesLater: String,
    val hoursAgo: String,
    val hoursLater: String,
    val daysAgo: String,
    val daysLater: String,
) {
    companion object {
        /** 没有本地化资源可用时的文案. */
        val English = TimeFormatterStrings(
            justNow = "Just now",
            secondsAgo = "%1\$s sec ago",
            secondsLater = "in %1\$s sec",
            minutesAgo = "%1\$s min ago",
            minutesLater = "in %1\$s min",
            hoursAgo = "%1\$s hr ago",
            hoursLater = "in %1\$s hr",
            daysAgo = "%1\$s d ago",
            daysLater = "in %1\$s d",
        )
    }
}

private fun String.withValue(value: Long): String = replace("%1\$s", value.toString())
