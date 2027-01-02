/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload

import me.him188.ani.app.domain.autodownload.event.episodeEventModule
import me.him188.ani.app.domain.autodownload.library.mediaLibraryModule
import me.him188.ani.app.domain.autodownload.remote.remoteNotificationModule
import me.him188.ani.app.platform.Context
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * 与应用同生命周期的后台工作. 在 Koin 中以 `bind EpisodeAutomation::class` 注册后, 启动时各在自己的协程中运行.
 * TV 没有下载功能, 不运行这些工作.
 */
fun interface EpisodeAutomation {
    /**
     * 一直运行到协程取消. 抛出的异常只记录日志, 不影响其他工作.
     */
    suspend fun run()
}

fun episodeAutomationModules(getContext: () -> Context): List<Module> = listOf(
    module { single { EpisodeEventBus() } },
    autoDownloadModule(getContext),
    episodeEventModule,
    remoteNotificationModule,
    mediaLibraryModule,
)
