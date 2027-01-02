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
import me.him188.ani.app.data.models.subject.SplitSeason
import me.him188.ani.app.data.models.subject.SubjectCollectionInfo
import me.him188.ani.datasources.api.EpisodeSort
import me.him188.ani.datasources.api.EpisodeType

/**
 * 一个条目对应媒体库里的哪部作品的哪一季. Bangumi 每季一个条目, 媒体服务器把各季放在同一部作品下.
 */
internal data class MediaLibraryShow(
    /**
     * 去掉季度标记的名字, 未经 [sanitizeFileName] 处理.
     */
    val title: String,
    val originalTitle: String,
    val season: Int,
)

/**
 * 在作品里的位置. [season] 为 0 表示特别篇.
 */
internal data class MediaLibraryEpisodeNumber(val season: Int, val episode: Int)

/**
 * 相对于媒体库根目录的位置. 各部分都是合法的单个文件名.
 */
internal data class MediaLibraryEpisodePath(
    val showFolder: String,
    val seasonFolder: String,
    /**
     * 视频文件名, 不含扩展名. 字幕和 NFO 以它开头.
     */
    val fileStem: String,
)

internal fun mediaLibraryShow(subject: SubjectCollectionInfo): MediaLibraryShow {
    val info = subject.subjectInfo
    // 拆成几段的一季以季名为准, 段名 (如 "夺还篇") 不属于作品名
    val baseNames = subject.relations.splitSeason?.baseNames.orEmpty().filter { it.isNotBlank() }
    fun baseOf(name: String) = baseNames.filter { name.startsWith(it) }.maxByOrNull { it.length } ?: name

    val title = splitSeasonMarker(baseOf(info.displayName))
    val originalTitle = splitSeasonMarker(baseOf(info.name.ifBlank { info.displayName }))
    return MediaLibraryShow(
        title = title.first,
        originalTitle = originalTitle.first,
        season = title.second ?: originalTitle.second ?: 1,
    )
}

private val SEASON_MARKERS = listOf(
    Regex("""第\s*[0-9０-９一二三四五六七八九十]+\s*[季期]"""),
    Regex("""(?:season|シーズン)\s*[0-9]+""", RegexOption.IGNORE_CASE),
    Regex("""[0-9]+(?:st|nd|rd|th)\s*season""", RegexOption.IGNORE_CASE),
    Regex("""(?<=\s)S[0-9]+(?=\s|$)""", RegexOption.IGNORE_CASE),
    Regex("""[ⅡⅢⅣⅤⅥⅦⅧⅨⅩ]"""),
    // 罗马数字可能是名字的一部分, 如 "Vガンダム", 只接受单独成词的
    Regex("""(?<=\s)(?:II|III|IV|V|VI|VII|VIII|IX|X)(?=\s|$)"""),
)

private val TRAILING_SEPARATORS = charArrayOf(' ', '　', '-', '–', '—', ':', '：', '~', '～', '/', '(', '（', '[', '【', '「')

/**
 * @return 季度标记之前的作品名, 以及季度编号. 没有标记时为原名与 `null`
 */
private fun splitSeasonMarker(name: String): Pair<String, Int?> {
    val marker = SEASON_MARKERS.mapNotNull { it.find(name) }.minByOrNull { it.range.first }
    val season = marker?.let { SplitSeason.seasonNumbersOf(it.value).firstOrNull() }?.takeIf { it > 0 }
    val title = marker?.let { name.substring(0, it.range.first).trimEnd(*TRAILING_SEPARATORS) }
    // 标记在开头时无法得到作品名
    return if (season == null || title.isNullOrBlank()) name.trim() to null else title.trim() to season
}

/**
 * 特别篇都在 Season 00, 各季的编号错开以免重复: 第一季的 SP1 为 1, 第二季的为 201.
 * 正片中间的 12.5 集没有对应的整数, 第一季记为 1125, 第二季记为 2125.
 *
 * @return 媒体库无法表示时为 `null`, 例如 OP, PV 和没有序号的剧集
 */
internal fun mediaLibraryEpisodeNumber(
    episode: EpisodeInfo,
    season: Int,
    splitSeason: SplitSeason?,
): MediaLibraryEpisodeNumber? {
    fun special(number: Float): MediaLibraryEpisodeNumber {
        val index = when {
            number % 1f != 0f -> season * 1000 + (number * 10).toInt()
            season > 1 -> season * 100 + number.toInt()
            else -> number.toInt()
        }
        return MediaLibraryEpisodeNumber(season = 0, index)
    }

    val type = episode.type ?: when (val sort = episode.sort) {
        is EpisodeSort.Normal -> EpisodeType.MainStory
        is EpisodeSort.Special -> sort.type
        is EpisodeSort.Unknown -> return null
    }
    val sort = episode.sort.number
    return when (type) {
        EpisodeType.MainStory -> {
            val number = when {
                splitSeason == null -> episode.ep?.number ?: sort ?: return null
                sort == null -> return null
                sort % 1f != 0f || sort == 0f -> sort
                else -> splitSeason.seasonNumberOf(sort.toInt()).toFloat()
            }
            if (number < 0f) return null
            if (number % 1f != 0f) special(number) else MediaLibraryEpisodeNumber(season, number.toInt())
        }

        EpisodeType.SP, EpisodeType.OVA, EpisodeType.OAD -> special(sort ?: return null)
        EpisodeType.OP, EpisodeType.ED, EpisodeType.PV, EpisodeType.MAD -> null
    }
}

/**
 * @param year 作品首季的年份, 未知时为 `null`
 */
internal fun mediaLibraryEpisodePath(
    title: String,
    year: Int?,
    number: MediaLibraryEpisodeNumber,
): MediaLibraryEpisodePath {
    val name = sanitizeFileName(title)
    fun Int.pad() = toString().padStart(2, '0')
    return MediaLibraryEpisodePath(
        showFolder = if (year == null) name else "$name ($year)",
        seasonFolder = "Season ${number.season.pad()}",
        fileStem = "$name S${number.season.pad()}E${number.episode.pad()}",
    )
}

/**
 * 用于设置页展示整理后的位置.
 */
fun mediaLibraryExamplePath(directory: String, title: String, year: Int): String {
    val path = mediaLibraryEpisodePath(title, year, MediaLibraryEpisodeNumber(1, 5))
    val separator = if ('\\' in directory) '\\' else '/'
    return listOf(directory.trimEnd('/', '\\'), path.showFolder, path.seasonFolder, "${path.fileStem}.mkv")
        .joinToString(separator.toString())
}

private const val RESERVED_CHARS = "\\/:*?\"<>|"
private val WINDOWS_DEVICE_NAMES = setOf("CON", "PRN", "AUX", "NUL", "CONIN$", "CONOUT$") +
        "123456789¹²³".flatMap { listOf("COM$it", "LPT$it") }

/**
 * 转换为在 Windows, Linux 和 macOS 上都合法的单个文件名, 结果不为空, 不含路径分隔符, 首尾没有点和空格.
 *
 * @param maxBytes UTF-8 长度上限. 常见文件系统限制文件名为 255 字节, 剩余部分留给年份, 集数, 语言和扩展名
 */
internal fun sanitizeFileName(name: String, maxBytes: Int = 120, fallback: String = "Unknown"): String {
    val cleaned = name
        .filterNot { it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' } // 文字方向控制符会让文件名显示错乱
        .map { if (it in RESERVED_CHARS || it.isISOControl()) ' ' else it }
        .joinToString("")
        .replace(Regex("""\s+"""), " ")
        .trimDotsAndSpaces()
        .truncateUtf8(maxBytes)
        .trimDotsAndSpaces()
        .ifEmpty { fallback }
    val base = cleaned.substringBefore('.').trimEnd()
    return if (base.uppercase() in WINDOWS_DEVICE_NAMES) base + "_" + cleaned.removePrefix(base) else cleaned
}

private fun String.trimDotsAndSpaces() = trim { it == '.' || it.isWhitespace() }

private fun String.truncateUtf8(maxBytes: Int): String {
    var bytes = 0
    var end = 0
    while (end < length) {
        val isPair = this[end].isHighSurrogate() && end + 1 < length && this[end + 1].isLowSurrogate()
        val next = if (isPair) end + 2 else end + 1
        bytes += substring(end, next).encodeToByteArray().size
        if (bytes > maxBytes) break
        end = next
    }
    return substring(0, end)
}

internal val MEDIA_LIBRARY_VIDEO_EXTENSIONS = setOf(
    "mp4", "mkv", "avi", "mpeg", "mpg", "mov", "flv", "wmv", "webm", "rm", "rmvb", "ts", "m2ts", "m4v",
)

private val SUBTITLE_EXTENSIONS = setOf("ass", "ssa", "srt", "vtt", "sub", "idx", "sup")

private val SUBTITLE_LANGUAGES = buildMap {
    fun language(tag: String, vararg names: String) = names.forEach { put(it, tag) }
    language("zh-CN", "sc", "chs", "gb", "zh-cn", "zh-hans", "hans", "scjp", "jpsc", "简", "简体", "简中", "简日")
    language("zh-TW", "tc", "cht", "big5", "zh-tw", "zh-hant", "hant", "tcjp", "jptc", "繁", "繁体", "繁體", "繁中", "繁日")
    language("zh-HK", "zh-hk")
    language("zh", "zh", "chi", "zho")
    language("ja", "ja", "jp", "jpn")
    language("en", "en", "eng")
    language("ar", "ar", "ara")
    language("ko", "ko", "kor", "kr")
}

/**
 * 判断 [fileName] 是否为视频 [videoStem] (不含扩展名) 的字幕.
 *
 * @return 字幕文件名在视频名之后的部分, 含扩展名, 例如 `.zh-CN.ass`; 语言未知时保留原有标记. 不是该视频的字幕时为 `null`
 */
internal fun subtitleSuffix(fileName: String, videoStem: String): String? {
    val extension = fileName.substringAfterLast('.', "").lowercase()
    if (extension !in SUBTITLE_EXTENSIONS) return null
    val stem = fileName.substringBeforeLast('.')
    if (!stem.startsWith(videoStem, ignoreCase = true)) return null
    val remainder = stem.substring(videoStem.length)
    if (remainder.isEmpty()) return ".$extension"
    // "01.5" 是另一集, 不是 "01" 的字幕
    if (remainder[0] !in "._-[( " || remainder.getOrNull(1)?.isDigit() == true) return null

    val tokens = remainder.lowercase().split(Regex("""[^\p{L}\p{N}-]+""")).map { it.trim('-') }.filter { it.isNotEmpty() }
    val label = tokens.firstNotNullOfOrNull { SUBTITLE_LANGUAGES[it] }
        ?: sanitizeFileName(tokens.joinToString("."), maxBytes = 40, fallback = "")
    return if (label.isEmpty()) ".$extension" else ".$label.$extension"
}
