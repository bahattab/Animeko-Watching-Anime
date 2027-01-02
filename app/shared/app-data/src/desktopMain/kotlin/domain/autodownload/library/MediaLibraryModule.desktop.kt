/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.library

import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess
import kotlinx.coroutines.flow.first
import me.him188.ani.app.data.repository.subject.SubjectCollectionRepository
import me.him188.ani.app.data.repository.user.SettingsRepository
import me.him188.ani.app.domain.autodownload.EpisodeAutomation
import me.him188.ani.app.domain.autodownload.EpisodeEventBus
import me.him188.ani.app.domain.foundation.HttpClientProvider
import me.him188.ani.app.domain.foundation.get
import me.him188.ani.app.domain.media.cache.storage.MediaSaveDirProvider
import me.him188.ani.app.domain.media.download.MediaDownloadManager
import org.koin.core.module.Module
import org.koin.dsl.binds
import org.koin.dsl.module
import java.nio.file.Path

internal actual val mediaLibraryModule: Module = module {
    single {
        val client = get<HttpClientProvider>().get()
        val subjects = get<SubjectCollectionRepository>()
        val downloads = get<MediaDownloadManager>()
        val downloadDirectory = Path.of(get<MediaSaveDirProvider>().saveDir)
        DesktopMediaLibrary(
            settings = get<SettingsRepository>().mediaLibrarySettings.flow,
            events = get<EpisodeEventBus>().events,
            getCaches = { downloads.findCaches { true } },
            downloadDirectory = downloadDirectory,
            exporter = MediaLibraryExporter(
                records = get<MediaLibraryRecordStore>().data,
                loadSubject = { subjects.subjectCollectionFlow(it).first() },
                downloadImage = { url ->
                    client.use {
                        val response = get(url)
                        if (response.status.isSuccess()) response.readRawBytes() else null
                    }
                },
            ),
            server = MediaServerClient(client),
        )
    } binds arrayOf(MediaLibrary::class, EpisodeAutomation::class)
}
