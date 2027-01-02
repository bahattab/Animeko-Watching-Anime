/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */


package me.him188.ani.app.domain.autodownload

import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import me.him188.ani.app.data.models.episode.EpisodeCollectionInfo
import me.him188.ani.app.data.models.episode.EpisodeInfo
import me.him188.ani.app.data.models.preference.AutoDownloadSubscription
import me.him188.ani.app.data.models.preference.MediaPreference
import me.him188.ani.app.domain.media.download.isSameLineAs
import me.him188.ani.app.domain.media.download.lineSubjectNames
import me.him188.ani.app.domain.media.selector.MaybeExcludedMedia
import me.him188.ani.app.domain.media.selector.MediaAutoSelectSnapshot
import me.him188.ani.app.domain.media.selector.MediaSelectionDecider
import me.him188.ani.app.domain.media.selector.filter.MediaSelectorFilterSortAlgorithm
import me.him188.ani.datasources.api.EpisodeType
import me.him188.ani.datasources.api.Media
import me.him188.ani.datasources.api.PackedDate
import me.him188.ani.datasources.api.isLocalCache
import me.him188.ani.datasources.api.source.MediaSourceKind
import me.him188.ani.datasources.api.topic.UnifiedCollectionType
import me.him188.ani.datasources.api.topic.isSingleEpisode
import kotlin.time.Instant

/**
 * 需要下载的剧集: 已播出、没看过、没有下载、也没有自动添加过的正片.
 * 没有开启 [AutoDownloadSubscription.downloadAired] 时, 只包含订阅当天及之后播出的; 播出日期未知的无法判断, 不包含.
 */
internal fun AutoDownloadSubscription.wantedEpisodes(
    episodes: List<EpisodeCollectionInfo>,
    downloadedEpisodeIds: Set<Int>,
    today: PackedDate,
): List<EpisodeInfo> {
    val subscribedDate = epochMillisToDate(subscribedAt)
    return episodes.filter { !it.isWatched() }
        .map { it.episodeInfo }
        .filter { episode ->
            val airDate = episode.airDate
            episode.type == EpisodeType.MainStory &&
                    (!airDate.isValid || airDate <= today) &&
                    (downloadAired || (airDate.isValid && airDate >= subscribedDate)) &&
                    episode.episodeId !in downloadedEpisodeIds &&
                    episode.episodeId !in addedEpisodeIds
        }
}

internal fun EpisodeCollectionInfo.isWatched(): Boolean =
    collectionType == UnifiedCollectionType.DONE || collectionType == UnifiedCollectionType.DROPPED

private val UTC8 = TimeZone.of("UTC+8")

/**
 * 与剧集的播出日期一样使用 UTC+8.
 */
internal fun epochMillisToDate(millis: Long): PackedDate {
    val date = Instant.fromEpochMilliseconds(millis).toLocalDateTime(UTC8).date
    return PackedDate(date.year, date.month.number, date.day)
}

/**
 * 是否符合订阅指定的偏好. 字幕组由用户输入, 包含即可, 如 "桜都" 匹配 "桜都字幕组".
 */
internal fun AutoDownloadSubscription.accepts(media: Media): Boolean {
    val properties = media.properties
    return alliance?.let { properties.alliance.contains(it, ignoreCase = true) } != false &&
            resolution?.let { properties.resolution.equals(it, ignoreCase = true) } != false &&
            subtitleLanguageId?.let { it in properties.subtitleLanguageIds } != false
}

private val REVISION_REGEX = Regex("""([\d\s\[【(（._\-话話集])v([2-9])(?![0-9a-z])""", RegexOption.IGNORE_CASE)

/**
 * 标题中的修正版本号, 如 "01v2"、"[V3]". 没有标注时为 1.
 */
internal fun Media.revision(): Int =
    REVISION_REGEX.find(originalTitle)?.groupValues?.get(2)?.toInt() ?: 1

private fun Media.titleWithoutRevision(): String =
    originalTitle.replace(REVISION_REGEX, "$1").filter { it.isLetterOrDigit() }

/**
 * 是否是 [old] 的修正版: 同一字幕组为同一集以相同分辨率和字幕语言发布的单集 BT 资源, 且版本号更高.
 */
internal fun Media.isRevisionOf(old: Media): Boolean =
    kind == MediaSourceKind.BitTorrent && old.kind == MediaSourceKind.BitTorrent &&
            episodeRange?.isSingleEpisode() == true && episodeRange == old.episodeRange &&
            properties.alliance.isNotBlank() && properties.alliance.equals(old.properties.alliance, ignoreCase = true) &&
            properties.resolution.isNotBlank() && properties.resolution.equals(old.properties.resolution, ignoreCase = true) &&
            properties.subtitleLanguageIds.toSet() == old.properties.subtitleLanguageIds.toSet() &&
            revision() > old.revision()

/**
 * 为一集查询到的资源. 排除了 [excludedKeywords]、本地缓存和没有引擎支持的资源; 其余排除规则与选源器相同.
 *
 * @param media 查询到的全部资源
 * @param snapshot 选源器对 [media] 的筛选结果
 * @param defaultPreference 全局偏好, 用于为其他集执行相同的筛选
 */
internal class AutoDownloadCandidates(
    media: List<Media>,
    private val snapshot: MediaAutoSelectSnapshot,
    private val defaultPreference: MediaPreference,
    private val subscription: AutoDownloadSubscription,
    private val excludedKeywords: List<String>,
    private val isSupported: (Media) -> Boolean,
) {
    private val algorithm = MediaSelectorFilterSortAlgorithm()
    private val media = media.filter { it.isAllowed() }
    private val included = snapshot.candidates.filter { it.result.isAllowed() }

    private fun Media.isAllowed(): Boolean =
        !isLocalCache() &&
                excludedKeywords.none { it.isNotBlank() && originalTitle.contains(it.trim(), ignoreCase = true) } &&
                isSupported(this)

    /**
     * 订阅指定的偏好必须满足, 未指定的沿用条目和全局偏好, 与选源器的自动选择一样在没有完全匹配时退而求其次.
     */
    fun choose(): Media? {
        val accepted = included.filter { subscription.accepts(it.result) }
        // 订阅指定的字段已经筛选过, 与之冲突的条目偏好不再参与选择
        val preference = snapshot.preference.run {
            copy(
                alliance = alliance.takeIf { subscription.alliance == null },
                mediaSourceId = mediaSourceId.takeIf { subscription.alliance == null },
                resolution = subscription.resolution?.let { accepted.firstOrNull()?.result?.properties?.resolution } ?: resolution,
                subtitleLanguageId = subscription.subtitleLanguageId ?: subtitleLanguageId,
            )
        }
        val preferred = algorithm.filterByPreference(accepted, preference).filterIsInstance<MaybeExcludedMedia.Included>()
        val chosen = preferred.find(preference) ?: accepted.find(preference) ?: return null
        return accepted.map { it.result }.bestRevisionOf(chosen) ?: chosen
    }

    private fun List<MaybeExcludedMedia.Included>.find(preference: MediaPreference): Media? =
        MediaSelectionDecider.findByPreference(
            this,
            preference,
            map { it.result.properties.alliance }.distinct().sorted(),
            snapshot.context,
            snapshot.settings,
        )

    /**
     * 与 [chosen] 同一线路、同样分辨率和字幕语言的条目级资源, 修正版在前.
     */
    fun line(chosen: Media, subjectNames: Collection<String>): List<Media> {
        val chosenNames = chosen.lineSubjectNames()
        return algorithm.filterMediaListForSubject(media, defaultPreference, snapshot.settings, snapshot.context)
            .mapNotNull { it.result }
            .filter {
                it.properties.resolution == chosen.properties.resolution &&
                        it.properties.subtitleLanguageIds.toSet() == chosen.properties.subtitleLanguageIds.toSet() &&
                        it.isSameLineAs(chosen, chosenNames, subjectNames)
            }
            .sortedByDescending { it.revision() }
    }

    /**
     * 选源器为 [episode] 选源时是否会保留 [media].
     */
    fun isIncludedFor(media: Media, episode: EpisodeInfo): Boolean = algorithm.filterMediaList(
        listOf(media), defaultPreference, snapshot.settings, snapshot.context.copy(episodeInfo = episode),
    ).single() is MaybeExcludedMedia.Included

    fun revisionOf(old: Media): Media? = included.map { it.result }.bestRevisionOf(old)

    /**
     * 除版本号外标题相同的优先, 其次版本号高的优先.
     */
    private fun List<Media>.bestRevisionOf(old: Media): Media? {
        val title = old.titleWithoutRevision()
        return filter { it.isRevisionOf(old) }
            .maxWithOrNull(compareBy({ it.titleWithoutRevision() == title }, { it.revision() }))
    }
}
