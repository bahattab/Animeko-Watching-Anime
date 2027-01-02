/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.library

import me.him188.ani.app.data.models.episode.EpisodeInfo
import me.him188.ani.app.data.models.subject.SubjectInfo
import me.him188.ani.datasources.api.PackedDate

/**
 * Kodi 格式的 `tvshow.nfo`. Jellyfin 和 Emby 也读取此格式.
 */
internal fun tvShowNfo(show: MediaLibraryShow, subject: SubjectInfo): String = nfo("tvshow") {
    element("title", show.title)
    element("originaltitle", show.originalTitle)
    element("plot", subject.summary)
    // 后续季度的日期不是作品的首播日期
    if (show.season == 1) element("premiered", subject.airDate.toNfoDate())
    if (subject.ratingInfo.scoreFloat > 0f) {
        element("rating", subject.ratingInfo.score)
        raw("""<ratings><rating name="bangumi" max="10" default="true"><value>${subject.ratingInfo.score.escapeXml()}</value><votes>${subject.ratingInfo.total}</votes></rating></ratings>""")
    }
    bangumiId(subject.subjectId)
}

/**
 * 与视频同名的单集 NFO.
 */
internal fun episodeNfo(
    show: MediaLibraryShow,
    number: MediaLibraryEpisodeNumber,
    episode: EpisodeInfo,
): String = nfo("episodedetails") {
    element("title", episode.nameCn.ifBlank { episode.name }.ifBlank { "Episode ${number.episode}" })
    element("originaltitle", episode.name)
    element("showtitle", show.title)
    element("season", number.season.toString())
    element("episode", number.episode.toString())
    element("plot", episode.desc)
    element("aired", episode.airDate.toNfoDate())
    bangumiId(episode.episodeId)
}

private class NfoBuilder(private val output: StringBuilder) {
    fun raw(line: String) {
        output.append("  ").append(line).append('\n')
    }

    fun element(name: String, value: String) {
        if (value.isNotBlank()) raw("<$name>${value.trim().escapeXml()}</$name>")
    }

    fun bangumiId(id: Int) = raw("""<uniqueid type="bangumi" default="true">$id</uniqueid>""")
}

private fun nfo(root: String, content: NfoBuilder.() -> Unit): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""").append('\n')
    append("<$root>\n")
    NfoBuilder(this).content()
    append("</$root>\n")
}

private fun PackedDate.toNfoDate(): String {
    if (isInvalid || year == 0 || month == 0 || day == 0) return ""
    fun Int.pad(length: Int) = toString().padStart(length, '0')
    return "${year.pad(4)}-${month.pad(2)}-${day.pad(2)}"
}

/**
 * 转义标记字符, 并去掉 XML 1.0 不允许出现的字符.
 */
internal fun String.escapeXml(): String = buildString {
    val source = this@escapeXml
    source.forEachIndexed { index, c ->
        when {
            c == '&' -> append("&amp;")
            c == '<' -> append("&lt;")
            c == '>' -> append("&gt;")
            c == '"' -> append("&quot;")
            c == '\'' -> append("&apos;")
            c < ' ' && c != '\n' && c != '\t' -> {}
            c == '\uFFFE' || c == '\uFFFF' -> {}
            c.isHighSurrogate() -> if (source.getOrNull(index + 1)?.isLowSurrogate() == true) append(c)
            c.isLowSurrogate() -> if (source.getOrNull(index - 1)?.isHighSurrogate() == true) append(c)
            else -> append(c)
        }
    }
}
