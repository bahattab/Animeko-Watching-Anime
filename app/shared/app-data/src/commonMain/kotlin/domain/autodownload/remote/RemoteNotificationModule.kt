/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.remote

import me.him188.ani.app.data.repository.user.SettingsRepository
import me.him188.ani.app.domain.autodownload.EpisodeAutomation
import me.him188.ani.app.domain.foundation.HttpClientProvider
import me.him188.ani.app.domain.foundation.get
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

internal val remoteNotificationModule: Module = module {
    single { RemoteNotificationSender(get<HttpClientProvider>().get()) }
    single {
        RemoteNotificationAutomation(
            get<SettingsRepository>().episodeNotificationSettings.flow,
            get(),
            get(),
        )
    } bind EpisodeAutomation::class
}
