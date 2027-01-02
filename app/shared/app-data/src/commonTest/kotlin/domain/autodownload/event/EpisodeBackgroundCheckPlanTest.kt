/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.event

import me.him188.ani.app.data.models.preference.AutoDownloadSettings
import me.him188.ani.app.data.models.preference.AutoDownloadSubscription
import me.him188.ani.app.data.models.preference.EpisodeNotificationSettings
import me.him188.ani.app.data.models.preference.RemoteNotificationChannel
import me.him188.ani.app.data.models.preference.RemoteNotificationChannelType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours

class EpisodeBackgroundCheckPlanTest {
    private val silent = EpisodeNotificationSettings(newEpisodes = false)
    private fun subscribed(enabled: Boolean = true) =
        AutoDownloadSettings(subscriptions = listOf(AutoDownloadSubscription(1, "Subject", enabled = enabled)))

    @Test
    fun `nothing to check`() {
        assertNull(planEpisodeBackgroundCheck(AutoDownloadSettings(), silent, canNotify = true))
        assertNull(planEpisodeBackgroundCheck(subscribed(enabled = false), silent, canNotify = true))
        assertNull(
            planEpisodeBackgroundCheck(AutoDownloadSettings(), EpisodeNotificationSettings(), canNotify = false),
        )
    }

    @Test
    fun `subscription without new episode notification follows metered setting`() {
        assertEquals(
            EpisodeBackgroundCheckPlan(3.hours, requiresUnmeteredNetwork = true),
            planEpisodeBackgroundCheck(subscribed(), silent, canNotify = true),
        )
        assertEquals(
            EpisodeBackgroundCheckPlan(6.hours, requiresUnmeteredNetwork = false),
            planEpisodeBackgroundCheck(
                subscribed().copy(allowMeteredNetwork = true, checkIntervalHours = 6), silent, canNotify = true,
            ),
        )
    }

    @Test
    fun `new episode check works on any network`() {
        assertEquals(
            EpisodeBackgroundCheckPlan(3.hours, requiresUnmeteredNetwork = false),
            planEpisodeBackgroundCheck(AutoDownloadSettings(), EpisodeNotificationSettings(), canNotify = true),
        )
    }

    @Test
    fun `remote channel works without local notification permission`() {
        val channel = RemoteNotificationChannel(id = "1", type = RemoteNotificationChannelType.entries.first(), enabled = true)
        assertEquals(
            EpisodeBackgroundCheckPlan(3.hours, requiresUnmeteredNetwork = false),
            planEpisodeBackgroundCheck(
                AutoDownloadSettings(), silent.copy(remoteChannels = listOf(channel)), canNotify = false,
            ),
        )
    }

    @Test
    fun `interval is at least one hour`() {
        assertEquals(
            1.hours,
            planEpisodeBackgroundCheck(subscribed().copy(checkIntervalHours = 0), silent, canNotify = true)?.interval,
        )
    }
}
