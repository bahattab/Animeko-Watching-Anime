/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.library

import kotlinx.coroutines.flow.StateFlow
import me.him188.ani.app.data.models.preference.MediaLibraryServer

/**
 * 把下载完成的剧集整理到用户选择的媒体库目录. 平台不支持时 Koin 中没有此接口.
 */
interface MediaLibrary {
    val organizeState: StateFlow<MediaLibraryOrganizeState>

    /**
     * 整理所有已经下载完成的剧集, 进度见 [organizeState]. 正在整理时无效果.
     */
    fun organizeAll()

    /**
     * 检查 [path] 能否用作媒体库目录.
     * @return 不能使用的原因, 可以使用时为 `null`
     */
    suspend fun checkDirectory(path: String): MediaLibraryDirectoryProblem?

    suspend fun testServer(server: MediaLibraryServer): MediaServerResult
}

enum class MediaLibraryDirectoryProblem {
    /**
     * 不是有效的绝对路径.
     */
    INVALID,
    NOT_FOUND,
    NOT_WRITABLE,

    /**
     * 在应用的下载目录内. 应用会清理该目录里不认识的文件.
     */
    INSIDE_DOWNLOADS,
}

sealed interface MediaLibraryOrganizeState {
    data object Idle : MediaLibraryOrganizeState

    data class Running(val done: Int, val total: Int) : MediaLibraryOrganizeState

    data class Finished(val result: MediaLibraryOrganizeResult) : MediaLibraryOrganizeState

    data class DirectoryUnavailable(val problem: MediaLibraryDirectoryProblem) : MediaLibraryOrganizeState
}

/**
 * 整理一集的结果.
 */
enum class MediaLibraryExportStatus {
    ADDED,
    ALREADY_THERE,

    /**
     * 目标位置有不属于应用的文件, 保持原样.
     */
    CONFLICT,
    FAILED,

    /**
     * 下载内容不是单个普通视频文件, 或该集不属于媒体库能表示的类型.
     */
    SKIPPED,
}

data class MediaLibraryOrganizeResult(
    val added: Int = 0,
    val alreadyThere: Int = 0,
    val conflicts: Int = 0,
    val failed: Int = 0,
    val skipped: Int = 0,
) {
    operator fun plus(status: MediaLibraryExportStatus): MediaLibraryOrganizeResult = when (status) {
        MediaLibraryExportStatus.ADDED -> copy(added = added + 1)
        MediaLibraryExportStatus.ALREADY_THERE -> copy(alreadyThere = alreadyThere + 1)
        MediaLibraryExportStatus.CONFLICT -> copy(conflicts = conflicts + 1)
        MediaLibraryExportStatus.FAILED -> copy(failed = failed + 1)
        MediaLibraryExportStatus.SKIPPED -> copy(skipped = skipped + 1)
    }
}
