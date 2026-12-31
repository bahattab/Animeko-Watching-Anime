/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.subject

import androidx.compose.runtime.Composable
import me.him188.ani.app.data.models.person.PersonWorkInfo
import me.him188.ani.app.data.models.subject.CharacterRole
import me.him188.ani.app.data.models.subject.PersonPosition
import me.him188.ani.app.data.models.subject.nameCn
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.character_role_guest
import me.him188.ani.app.ui.lang.character_role_main
import me.him188.ani.app.ui.lang.character_role_supporting
import me.him188.ani.app.ui.lang.character_role_unknown
import me.him188.ani.app.ui.lang.person_position_1
import me.him188.ani.app.ui.lang.person_position_10
import me.him188.ani.app.ui.lang.person_position_11
import me.him188.ani.app.ui.lang.person_position_13
import me.him188.ani.app.ui.lang.person_position_14
import me.him188.ani.app.ui.lang.person_position_15
import me.him188.ani.app.ui.lang.person_position_16
import me.him188.ani.app.ui.lang.person_position_17
import me.him188.ani.app.ui.lang.person_position_18
import me.him188.ani.app.ui.lang.person_position_19
import me.him188.ani.app.ui.lang.person_position_2
import me.him188.ani.app.ui.lang.person_position_20
import me.him188.ani.app.ui.lang.person_position_21
import me.him188.ani.app.ui.lang.person_position_22
import me.him188.ani.app.ui.lang.person_position_23
import me.him188.ani.app.ui.lang.person_position_24
import me.him188.ani.app.ui.lang.person_position_25
import me.him188.ani.app.ui.lang.person_position_26
import me.him188.ani.app.ui.lang.person_position_27
import me.him188.ani.app.ui.lang.person_position_28
import me.him188.ani.app.ui.lang.person_position_29
import me.him188.ani.app.ui.lang.person_position_3
import me.him188.ani.app.ui.lang.person_position_30
import me.him188.ani.app.ui.lang.person_position_31
import me.him188.ani.app.ui.lang.person_position_32
import me.him188.ani.app.ui.lang.person_position_33
import me.him188.ani.app.ui.lang.person_position_34
import me.him188.ani.app.ui.lang.person_position_35
import me.him188.ani.app.ui.lang.person_position_36
import me.him188.ani.app.ui.lang.person_position_37
import me.him188.ani.app.ui.lang.person_position_38
import me.him188.ani.app.ui.lang.person_position_39
import me.him188.ani.app.ui.lang.person_position_4
import me.him188.ani.app.ui.lang.person_position_40
import me.him188.ani.app.ui.lang.person_position_41
import me.him188.ani.app.ui.lang.person_position_42
import me.him188.ani.app.ui.lang.person_position_43
import me.him188.ani.app.ui.lang.person_position_44
import me.him188.ani.app.ui.lang.person_position_45
import me.him188.ani.app.ui.lang.person_position_46
import me.him188.ani.app.ui.lang.person_position_47
import me.him188.ani.app.ui.lang.person_position_48
import me.him188.ani.app.ui.lang.person_position_49
import me.him188.ani.app.ui.lang.person_position_5
import me.him188.ani.app.ui.lang.person_position_50
import me.him188.ani.app.ui.lang.person_position_51
import me.him188.ani.app.ui.lang.person_position_52
import me.him188.ani.app.ui.lang.person_position_56
import me.him188.ani.app.ui.lang.person_position_57
import me.him188.ani.app.ui.lang.person_position_58
import me.him188.ani.app.ui.lang.person_position_59
import me.him188.ani.app.ui.lang.person_position_6
import me.him188.ani.app.ui.lang.person_position_60
import me.him188.ani.app.ui.lang.person_position_61
import me.him188.ani.app.ui.lang.person_position_62
import me.him188.ani.app.ui.lang.person_position_64
import me.him188.ani.app.ui.lang.person_position_65
import me.him188.ani.app.ui.lang.person_position_66
import me.him188.ani.app.ui.lang.person_position_67
import me.him188.ani.app.ui.lang.person_position_69
import me.him188.ani.app.ui.lang.person_position_7
import me.him188.ani.app.ui.lang.person_position_70
import me.him188.ani.app.ui.lang.person_position_71
import me.him188.ani.app.ui.lang.person_position_72
import me.him188.ani.app.ui.lang.person_position_74
import me.him188.ani.app.ui.lang.person_position_75
import me.him188.ani.app.ui.lang.person_position_76
import me.him188.ani.app.ui.lang.person_position_77
import me.him188.ani.app.ui.lang.person_position_8
import me.him188.ani.app.ui.lang.person_position_80
import me.him188.ani.app.ui.lang.person_position_81
import me.him188.ani.app.ui.lang.person_position_82
import me.him188.ani.app.ui.lang.person_position_83
import me.him188.ani.app.ui.lang.person_position_84
import me.him188.ani.app.ui.lang.person_position_85
import me.him188.ani.app.ui.lang.person_position_86
import me.him188.ani.app.ui.lang.person_position_87
import me.him188.ani.app.ui.lang.person_position_88
import me.him188.ani.app.ui.lang.person_position_89
import me.him188.ani.app.ui.lang.person_position_9
import me.him188.ani.app.ui.lang.person_position_90
import me.him188.ani.app.ui.lang.person_position_91
import me.him188.ani.app.ui.lang.person_position_92
import me.him188.ani.app.ui.lang.person_position_voice
import me.him188.ani.app.ui.lang.subject_tag_action
import me.him188.ani.app.ui.lang.subject_tag_adventure
import me.him188.ani.app.ui.lang.subject_tag_animal_ears
import me.him188.ani.app.ui.lang.subject_tag_animals
import me.him188.ani.app.ui.lang.subject_tag_attack_on_titan
import me.him188.ani.app.ui.lang.subject_tag_band
import me.him188.ani.app.ui.lang.subject_tag_bishoujo
import me.him188.ani.app.ui.lang.subject_tag_bishounen
import me.him188.ani.app.ui.lang.subject_tag_black_and_white
import me.him188.ani.app.ui.lang.subject_tag_boys_love
import me.him188.ani.app.ui.lang.subject_tag_brocon
import me.him188.ani.app.ui.lang.subject_tag_cel_shaded_3d
import me.him188.ani.app.ui.lang.subject_tag_china
import me.him188.ani.app.ui.lang.subject_tag_clay
import me.him188.ani.app.ui.lang.subject_tag_comedy
import me.him188.ani.app.ui.lang.subject_tag_cutout
import me.him188.ani.app.ui.lang.subject_tag_cyberpunk
import me.him188.ani.app.ui.lang.subject_tag_czechia
import me.him188.ani.app.ui.lang.subject_tag_depressing
import me.him188.ani.app.ui.lang.subject_tag_detective_conan
import me.him188.ani.app.ui.lang.subject_tag_doraemon
import me.him188.ani.app.ui.lang.subject_tag_drama
import me.him188.ani.app.ui.lang.subject_tag_eccentric
import me.him188.ani.app.ui.lang.subject_tag_ensemble_cast
import me.him188.ani.app.ui.lang.subject_tag_fantasy
import me.him188.ani.app.ui.lang.subject_tag_food
import me.him188.ani.app.ui.lang.subject_tag_france
import me.him188.ani.app.ui.lang.subject_tag_friendship
import me.him188.ani.app.ui.lang.subject_tag_game_adaptation
import me.him188.ani.app.ui.lang.subject_tag_gender_bender
import me.him188.ani.app.ui.lang.subject_tag_gundam
import me.him188.ani.app.ui.lang.subject_tag_harem
import me.him188.ani.app.ui.lang.subject_tag_healing
import me.him188.ani.app.ui.lang.subject_tag_heartwarming
import me.him188.ani.app.ui.lang.subject_tag_historical
import me.him188.ani.app.ui.lang.subject_tag_hong_kong
import me.him188.ani.app.ui.lang.subject_tag_horror
import me.him188.ani.app.ui.lang.subject_tag_hot_blooded
import me.him188.ani.app.ui.lang.subject_tag_idol
import me.him188.ani.app.ui.lang.subject_tag_ink_wash
import me.him188.ani.app.ui.lang.subject_tag_isekai
import me.him188.ani.app.ui.lang.subject_tag_japan
import me.him188.ani.app.ui.lang.subject_tag_kids
import me.him188.ani.app.ui.lang.subject_tag_large_breasts
import me.him188.ani.app.ui.lang.subject_tag_loli
import me.him188.ani.app.ui.lang.subject_tag_magical_girl
import me.him188.ani.app.ui.lang.subject_tag_maid
import me.him188.ani.app.ui.lang.subject_tag_manga_adaptation
import me.him188.ani.app.ui.lang.subject_tag_mecha
import me.him188.ani.app.ui.lang.subject_tag_moe
import me.him188.ani.app.ui.lang.subject_tag_monogatari_series
import me.him188.ani.app.ui.lang.subject_tag_motion_comic
import me.him188.ani.app.ui.lang.subject_tag_movie
import me.him188.ani.app.ui.lang.subject_tag_music
import me.him188.ani.app.ui.lang.subject_tag_mystery
import me.him188.ani.app.ui.lang.subject_tag_novel_adaptation
import me.him188.ani.app.ui.lang.subject_tag_online_game
import me.him188.ani.app.ui.lang.subject_tag_original
import me.him188.ani.app.ui.lang.subject_tag_otokonoko
import me.him188.ani.app.ui.lang.subject_tag_otome
import me.him188.ani.app.ui.lang.subject_tag_overpowered_hero
import me.him188.ani.app.ui.lang.subject_tag_overpowered_heroine
import me.him188.ani.app.ui.lang.subject_tag_post_apocalyptic
import me.him188.ani.app.ui.lang.subject_tag_pretty_cure
import me.him188.ani.app.ui.lang.subject_tag_pure_love
import me.him188.ani.app.ui.lang.subject_tag_romance
import me.him188.ani.app.ui.lang.subject_tag_rotoscoping
import me.him188.ani.app.ui.lang.subject_tag_royal_court
import me.him188.ani.app.ui.lang.subject_tag_russia
import me.him188.ani.app.ui.lang.subject_tag_school
import me.him188.ani.app.ui.lang.subject_tag_sci_fi
import me.him188.ani.app.ui.lang.subject_tag_seinen
import me.him188.ani.app.ui.lang.subject_tag_short_film
import me.him188.ani.app.ui.lang.subject_tag_shota
import me.him188.ani.app.ui.lang.subject_tag_shoujo
import me.him188.ani.app.ui.lang.subject_tag_shounen
import me.him188.ani.app.ui.lang.subject_tag_siscon
import me.him188.ani.app.ui.lang.subject_tag_slice_of_life
import me.him188.ani.app.ui.lang.subject_tag_south_korea
import me.him188.ani.app.ui.lang.subject_tag_soviet_union
import me.him188.ani.app.ui.lang.subject_tag_sports
import me.him188.ani.app.ui.lang.subject_tag_stop_motion
import me.him188.ani.app.ui.lang.subject_tag_superpowers
import me.him188.ani.app.ui.lang.subject_tag_suspense
import me.him188.ani.app.ui.lang.subject_tag_sword_art_online
import me.him188.ani.app.ui.lang.subject_tag_taiwan
import me.him188.ani.app.ui.lang.subject_tag_tearjerker
import me.him188.ani.app.ui.lang.subject_tag_the_garden_of_sinners
import me.him188.ani.app.ui.lang.subject_tag_thriller
import me.him188.ani.app.ui.lang.subject_tag_time_travel
import me.him188.ani.app.ui.lang.subject_tag_touhou
import me.him188.ani.app.ui.lang.subject_tag_tsundere
import me.him188.ani.app.ui.lang.subject_tag_uniform
import me.him188.ani.app.ui.lang.subject_tag_united_kingdom
import me.him188.ani.app.ui.lang.subject_tag_united_states
import me.him188.ani.app.ui.lang.subject_tag_urban
import me.him188.ani.app.ui.lang.subject_tag_vampire
import me.him188.ani.app.ui.lang.subject_tag_western
import me.him188.ani.app.ui.lang.subject_tag_women
import me.him188.ani.app.ui.lang.subject_tag_workplace
import me.him188.ani.app.ui.lang.subject_tag_wuxia
import me.him188.ani.app.ui.lang.subject_tag_xuanhuan
import me.him188.ani.app.ui.lang.subject_tag_yuri
import me.him188.ani.app.ui.lang.subject_tag_zombie
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * 公共标签在当前语言下的名称. 用户自定义的标签没有翻译, 返回原文.
 *
 * 仅用于显示. 搜索条件和导航参数使用标签原文 [tag].
 */
@Composable
fun renderSubjectTag(tag: String): String = subjectTagResources[tag]?.let { stringResource(it) } ?: tag

/**
 * @see renderSubjectTag
 */
suspend fun getSubjectTagText(tag: String): String = subjectTagResources[tag]?.let { getString(it) } ?: tag

/**
 * 职位在当前语言下的名称. 未知职位返回 `null`.
 */
@Composable
fun renderPersonPosition(position: PersonPosition): String? =
    personPositionResources[position.id]?.let { stringResource(it) } ?: position.nameCn

@Composable
fun renderCharacterRole(role: CharacterRole): String = stringResource(
    when (role) {
        CharacterRole.MAIN -> Lang.character_role_main
        CharacterRole.SUPPORTING -> Lang.character_role_supporting
        CharacterRole.GUEST -> Lang.character_role_guest
        else -> Lang.character_role_unknown
    },
)

/**
 * 人物在一部作品中的参与方式. 顺序和去重规则与 [PersonWorkInfo.roleNames] 相同.
 */
@Composable
fun renderPersonWorkRoles(work: PersonWorkInfo): List<String> {
    val names = mutableListOf<String>()
    if (work.castCount > 0) names.add(stringResource(Lang.person_position_voice))
    for (position in work.positions) {
        renderPersonPosition(position)?.let { names.add(it) }
    }
    return names.distinct()
}

private val personPositionResources: Map<Int, StringResource> by lazy {
    mapOf(
        1 to Lang.person_position_1,
        2 to Lang.person_position_2,
        3 to Lang.person_position_3,
        4 to Lang.person_position_4,
        5 to Lang.person_position_5,
        6 to Lang.person_position_6,
        7 to Lang.person_position_7,
        8 to Lang.person_position_8,
        9 to Lang.person_position_9,
        10 to Lang.person_position_10,
        11 to Lang.person_position_11,
        13 to Lang.person_position_13,
        14 to Lang.person_position_14,
        15 to Lang.person_position_15,
        16 to Lang.person_position_16,
        17 to Lang.person_position_17,
        18 to Lang.person_position_18,
        19 to Lang.person_position_19,
        20 to Lang.person_position_20,
        21 to Lang.person_position_21,
        22 to Lang.person_position_22,
        23 to Lang.person_position_23,
        24 to Lang.person_position_24,
        25 to Lang.person_position_25,
        26 to Lang.person_position_26,
        27 to Lang.person_position_27,
        28 to Lang.person_position_28,
        29 to Lang.person_position_29,
        30 to Lang.person_position_30,
        31 to Lang.person_position_31,
        32 to Lang.person_position_32,
        33 to Lang.person_position_33,
        34 to Lang.person_position_34,
        35 to Lang.person_position_35,
        36 to Lang.person_position_36,
        37 to Lang.person_position_37,
        38 to Lang.person_position_38,
        39 to Lang.person_position_39,
        40 to Lang.person_position_40,
        41 to Lang.person_position_41,
        42 to Lang.person_position_42,
        43 to Lang.person_position_43,
        44 to Lang.person_position_44,
        45 to Lang.person_position_45,
        46 to Lang.person_position_46,
        47 to Lang.person_position_47,
        48 to Lang.person_position_48,
        49 to Lang.person_position_49,
        50 to Lang.person_position_50,
        51 to Lang.person_position_51,
        52 to Lang.person_position_52,
        56 to Lang.person_position_56,
        57 to Lang.person_position_57,
        58 to Lang.person_position_58,
        59 to Lang.person_position_59,
        60 to Lang.person_position_60,
        61 to Lang.person_position_61,
        62 to Lang.person_position_62,
        64 to Lang.person_position_64,
        65 to Lang.person_position_65,
        66 to Lang.person_position_66,
        67 to Lang.person_position_67,
        69 to Lang.person_position_69,
        70 to Lang.person_position_70,
        71 to Lang.person_position_71,
        72 to Lang.person_position_72,
        74 to Lang.person_position_74,
        75 to Lang.person_position_75,
        76 to Lang.person_position_76,
        77 to Lang.person_position_77,
        80 to Lang.person_position_80,
        81 to Lang.person_position_81,
        82 to Lang.person_position_82,
        83 to Lang.person_position_83,
        84 to Lang.person_position_84,
        85 to Lang.person_position_85,
        86 to Lang.person_position_86,
        87 to Lang.person_position_87,
        88 to Lang.person_position_88,
        89 to Lang.person_position_89,
        90 to Lang.person_position_90,
        91 to Lang.person_position_91,
        92 to Lang.person_position_92,
    )
}

private val subjectTagResources: Map<String, StringResource> by lazy {
    mapOf(
        "短片" to Lang.subject_tag_short_film,
        "剧场版" to Lang.subject_tag_movie,
        "动态漫画" to Lang.subject_tag_motion_comic,
        "原创" to Lang.subject_tag_original,
        "漫画改" to Lang.subject_tag_manga_adaptation,
        "游戏改" to Lang.subject_tag_game_adaptation,
        "小说改" to Lang.subject_tag_novel_adaptation,
        "科幻" to Lang.subject_tag_sci_fi,
        "喜剧" to Lang.subject_tag_comedy,
        "百合" to Lang.subject_tag_yuri,
        "校园" to Lang.subject_tag_school,
        "惊悚" to Lang.subject_tag_thriller,
        "后宫" to Lang.subject_tag_harem,
        "机战" to Lang.subject_tag_mecha,
        "悬疑" to Lang.subject_tag_suspense,
        "恋爱" to Lang.subject_tag_romance,
        "奇幻" to Lang.subject_tag_fantasy,
        "推理" to Lang.subject_tag_mystery,
        "运动" to Lang.subject_tag_sports,
        "耽美" to Lang.subject_tag_boys_love,
        "音乐" to Lang.subject_tag_music,
        "战斗" to Lang.subject_tag_action,
        "冒险" to Lang.subject_tag_adventure,
        "萌系" to Lang.subject_tag_moe,
        "穿越" to Lang.subject_tag_time_travel,
        "玄幻" to Lang.subject_tag_xuanhuan,
        "乙女" to Lang.subject_tag_otome,
        "恐怖" to Lang.subject_tag_horror,
        "历史" to Lang.subject_tag_historical,
        "日常" to Lang.subject_tag_slice_of_life,
        "剧情" to Lang.subject_tag_drama,
        "武侠" to Lang.subject_tag_wuxia,
        "美食" to Lang.subject_tag_food,
        "职场" to Lang.subject_tag_workplace,
        "欧美" to Lang.subject_tag_western,
        "日本" to Lang.subject_tag_japan,
        "美国" to Lang.subject_tag_united_states,
        "中国" to Lang.subject_tag_china,
        "法国" to Lang.subject_tag_france,
        "韩国" to Lang.subject_tag_south_korea,
        "俄罗斯" to Lang.subject_tag_russia,
        "英国" to Lang.subject_tag_united_kingdom,
        "苏联" to Lang.subject_tag_soviet_union,
        "香港" to Lang.subject_tag_hong_kong,
        "捷克" to Lang.subject_tag_czechia,
        "台湾" to Lang.subject_tag_taiwan,
        "子供向" to Lang.subject_tag_kids,
        "女性向" to Lang.subject_tag_women,
        "少女向" to Lang.subject_tag_shoujo,
        "少年向" to Lang.subject_tag_shounen,
        "青年向" to Lang.subject_tag_seinen,
        "魔法少女" to Lang.subject_tag_magical_girl,
        "超能力" to Lang.subject_tag_superpowers,
        "偶像" to Lang.subject_tag_idol,
        "网游" to Lang.subject_tag_online_game,
        "末世" to Lang.subject_tag_post_apocalyptic,
        "乐队" to Lang.subject_tag_band,
        "赛博朋克" to Lang.subject_tag_cyberpunk,
        "宫廷" to Lang.subject_tag_royal_court,
        "都市" to Lang.subject_tag_urban,
        "异世界" to Lang.subject_tag_isekai,
        "性转" to Lang.subject_tag_gender_bender,
        "龙傲天" to Lang.subject_tag_overpowered_hero,
        "凤傲天" to Lang.subject_tag_overpowered_heroine,
        "制服" to Lang.subject_tag_uniform,
        "兽耳" to Lang.subject_tag_animal_ears,
        "伪娘" to Lang.subject_tag_otokonoko,
        "吸血鬼" to Lang.subject_tag_vampire,
        "妹控" to Lang.subject_tag_siscon,
        "萝莉" to Lang.subject_tag_loli,
        "傲娇" to Lang.subject_tag_tsundere,
        "女仆" to Lang.subject_tag_maid,
        "巨乳" to Lang.subject_tag_large_breasts,
        "电波" to Lang.subject_tag_eccentric,
        "动物" to Lang.subject_tag_animals,
        "正太" to Lang.subject_tag_shota,
        "兄控" to Lang.subject_tag_brocon,
        "僵尸" to Lang.subject_tag_zombie,
        "群像" to Lang.subject_tag_ensemble_cast,
        "美少女" to Lang.subject_tag_bishoujo,
        "美少年" to Lang.subject_tag_bishounen,
        "热血" to Lang.subject_tag_hot_blooded,
        "治愈" to Lang.subject_tag_healing,
        "温情" to Lang.subject_tag_heartwarming,
        "催泪" to Lang.subject_tag_tearjerker,
        "纯爱" to Lang.subject_tag_pure_love,
        "友情" to Lang.subject_tag_friendship,
        "致郁" to Lang.subject_tag_depressing,
        "黑白" to Lang.subject_tag_black_and_white,
        "水墨" to Lang.subject_tag_ink_wash,
        "定格" to Lang.subject_tag_stop_motion,
        "粘土" to Lang.subject_tag_clay,
        "剪纸" to Lang.subject_tag_cutout,
        "转描" to Lang.subject_tag_rotoscoping,
        "三渲二" to Lang.subject_tag_cel_shaded_3d,
        "高达" to Lang.subject_tag_gundam,
        "东方" to Lang.subject_tag_touhou,
        "空之境界" to Lang.subject_tag_the_garden_of_sinners,
        "柯南" to Lang.subject_tag_detective_conan,
        "光之美少女" to Lang.subject_tag_pretty_cure,
        "哆啦A梦" to Lang.subject_tag_doraemon,
        "物语系列" to Lang.subject_tag_monogatari_series,
        "刀剑神域" to Lang.subject_tag_sword_art_online,
        "进击的巨人" to Lang.subject_tag_attack_on_titan,
    )
}
