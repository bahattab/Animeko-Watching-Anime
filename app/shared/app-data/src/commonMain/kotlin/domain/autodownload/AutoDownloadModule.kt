/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */


package me.him188.ani.app.domain.autodownload

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import me.him188.ani.app.data.persistent.dataStores
import me.him188.ani.app.data.repository.subject.SubjectCollectionRepository
import me.him188.ani.app.data.repository.user.SettingsRepository
import me.him188.ani.app.domain.media.fetch.MediaSourceManager
import me.him188.ani.app.domain.media.fetch.createFetchFetchSession
import me.him188.ani.app.domain.media.selector.MediaSelectorFactory
import me.him188.ani.app.domain.watchtogether.LocalPlaybackBridge
import me.him188.ani.app.domain.watchtogether.LocalPosition
import me.him188.ani.app.platform.Context
import me.him188.ani.app.platform.MeteredNetworkDetector
import org.koin.core.module.Module
import org.koin.dsl.binds
import org.koin.dsl.module

internal fun autoDownloadModule(getContext: () -> Context): Module = module {
    single {
        val settings = get<SettingsRepository>()
        val subjects = get<SubjectCollectionRepository>()
        val sources = get<MediaSourceManager>()
        val playback = get<LocalPlaybackBridge>()
        DefaultAutoDownloadService(
            settings = settings.autoDownloadSettings,
            defaultMediaPreference = settings.defaultMediaPreference.flow,
            loadSubject = { id -> subjects.fetchSubjectCollection(id)?.let { subjects.subjectCollectionFlow(id).first() } },
            createFetchSession = { request -> sources.createFetchFetchSession(flowOf(request)) },
            selectors = MediaSelectorFactory.withKoin(getKoin()),
            downloadManager = get(),
            addDownload = get(),
            deleteCache = get(),
            persistedDownloads = getContext().dataStores.mediaCacheMetadataStore.data,
            isMeteredNetwork = get<MeteredNetworkDetector>().isMeteredNetworkFlow,
            isPlaying = { subjectId, episodeId ->
                playback.localPosition() == LocalPosition.InPlayer(subjectId, episodeId)
            },
        )
    } binds arrayOf(AutoDownloadService::class, EpisodeAutomation::class)
}
