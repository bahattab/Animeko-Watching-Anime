/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.library

import androidx.datastore.core.DataStore
import kotlinx.serialization.Serializable

/**
 * 应用在媒体库里创建的文件, 以绝对路径为键. 只有记录在此并且没有被别人修改的文件才可以替换或删除.
 */
@Serializable
data class MediaLibraryRecords(
    val files: Map<String, MediaLibraryRecord> = emptyMap(),
) {
    companion object {
        val Empty = MediaLibraryRecords()
    }
}

/**
 * @property source 创建时来源文件的状态. 内容由应用生成时为 `null`
 * @property target 创建后目标文件的状态, 与现状不同表示被别人修改过
 * @property episodeId `null` 表示属于整部作品的文件
 * @property releaseId 来源下载的 id. 内容由应用生成时为 `null`
 */
@Serializable
data class MediaLibraryRecord(
    val source: MediaLibraryFileState?,
    val target: MediaLibraryFileState,
    val subjectId: Int,
    val episodeId: Int?,
    val releaseId: String?,
)

@Serializable
data class MediaLibraryFileState(val size: Long, val modifiedMillis: Long)

/**
 * 单独成类, 使 Koin 能按类型区分它与其他 [DataStore].
 */
class MediaLibraryRecordStore(val data: DataStore<MediaLibraryRecords>)
