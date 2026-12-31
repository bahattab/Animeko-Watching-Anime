/*
 * Copyright (C) 2024-2025 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.tools

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.exploration_schedule_next_weekday
import me.him188.ani.app.ui.lang.exploration_schedule_this_weekday
import me.him188.ani.app.ui.lang.exploration_schedule_weekday_friday
import me.him188.ani.app.ui.lang.exploration_schedule_weekday_monday
import me.him188.ani.app.ui.lang.exploration_schedule_weekday_saturday
import me.him188.ani.app.ui.lang.exploration_schedule_weekday_sunday
import me.him188.ani.app.ui.lang.exploration_schedule_weekday_thursday
import me.him188.ani.app.ui.lang.exploration_schedule_weekday_tuesday
import me.him188.ani.app.ui.lang.exploration_schedule_weekday_wednesday
import me.him188.ani.app.ui.lang.notification_time_hours_ago
import me.him188.ani.app.ui.lang.notification_time_just_now
import me.him188.ani.app.ui.lang.notification_time_minutes_ago
import me.him188.ani.app.ui.lang.notification_time_month_day
import me.him188.ani.app.ui.lang.time_date
import me.him188.ani.app.ui.lang.time_day_after_tomorrow
import me.him188.ani.app.ui.lang.time_days_ago
import me.him188.ani.app.ui.lang.time_days_later
import me.him188.ani.app.ui.lang.time_hours_later
import me.him188.ani.app.ui.lang.time_minutes_later
import me.him188.ani.app.ui.lang.time_seconds_ago
import me.him188.ani.app.ui.lang.time_seconds_later
import me.him188.ani.app.ui.lang.time_today
import me.him188.ani.app.ui.lang.time_tomorrow
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

val LocalTimeFormatter = androidx.compose.runtime.compositionLocalOf<TimeFormatter> {
    error("No TimeFormatter provided")
}

/**
 * @see TimeFormatter
 * @see LocalTimeFormatter
 *
 * @param showTime 当距今比较远时, 是否展示时间
 */
@Composable
fun formatDateTime(
    timestamp: Long, // millis
    showTime: Boolean = true,
): String {
    val formatter by rememberUpdatedState(LocalTimeFormatter.current)
    return remember(formatter, timestamp, showTime) {
        if (timestamp == 0L) ""
        else formatter.format(timestamp, showTime)
    }
}

@Composable
fun formatDateTime(
    dateTime: LocalDateTime,
    showTime: Boolean = true,
): String {
    val formatter by rememberUpdatedState(LocalTimeFormatter.current)
    return remember(formatter, dateTime, showTime) {
        val instant = dateTime.toInstant(TimeZone.currentSystemDefault())
        if (instant.toEpochMilliseconds() == 0L) ""
        else formatter.format(instant, showTime)
    }
}

/**
 * @see WeekFormatter
 */
@Composable
fun formatDateAsWeek(
    timestamp: Long, // millis
    showTime: Boolean = true,
): String {
    val strings = weekFormatterStrings()
    return remember(timestamp, showTime, strings) {
        if (timestamp == 0L) ""
        else WeekFormatter.System.format(Instant.fromEpochMilliseconds(timestamp), strings)
    }
}

/**
 * 使用当前语言的文案的 [TimeFormatter].
 */
@Composable
fun rememberTimeFormatter(): TimeFormatter {
    val strings = TimeFormatterStrings(
        justNow = stringResource(Lang.notification_time_just_now),
        secondsAgo = stringResource(Lang.time_seconds_ago),
        secondsLater = stringResource(Lang.time_seconds_later),
        minutesAgo = stringResource(Lang.notification_time_minutes_ago),
        minutesLater = stringResource(Lang.time_minutes_later),
        hoursAgo = stringResource(Lang.notification_time_hours_ago),
        hoursLater = stringResource(Lang.time_hours_later),
        daysAgo = stringResource(Lang.time_days_ago),
        daysLater = stringResource(Lang.time_days_later),
    )
    return remember(strings) { TimeFormatter(strings = strings) }
}

/**
 * @see rememberTimeFormatter
 */
suspend fun getTimeFormatterStrings(): TimeFormatterStrings = TimeFormatterStrings(
    justNow = getString(Lang.notification_time_just_now),
    secondsAgo = getString(Lang.time_seconds_ago),
    secondsLater = getString(Lang.time_seconds_later),
    minutesAgo = getString(Lang.notification_time_minutes_ago),
    minutesLater = getString(Lang.time_minutes_later),
    hoursAgo = getString(Lang.notification_time_hours_ago),
    hoursLater = getString(Lang.time_hours_later),
    daysAgo = getString(Lang.time_days_ago),
    daysLater = getString(Lang.time_days_later),
)

/**
 * [WeekFormatter] 在当前语言下的文案.
 */
@Composable
fun weekFormatterStrings(): WeekFormatterStrings = WeekFormatterStrings(
    today = stringResource(Lang.time_today),
    tomorrow = stringResource(Lang.time_tomorrow),
    dayAfterTomorrow = stringResource(Lang.time_day_after_tomorrow),
    weekdays = listOf(
        stringResource(Lang.exploration_schedule_weekday_monday),
        stringResource(Lang.exploration_schedule_weekday_tuesday),
        stringResource(Lang.exploration_schedule_weekday_wednesday),
        stringResource(Lang.exploration_schedule_weekday_thursday),
        stringResource(Lang.exploration_schedule_weekday_friday),
        stringResource(Lang.exploration_schedule_weekday_saturday),
        stringResource(Lang.exploration_schedule_weekday_sunday),
    ),
    thisWeekday = stringResource(Lang.exploration_schedule_this_weekday),
    nextWeekday = stringResource(Lang.exploration_schedule_next_weekday),
    monthDay = stringResource(Lang.notification_time_month_day),
    date = stringResource(Lang.time_date),
)
