/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.data.repository.subject

/**
 * 本地已知的成人条目 ID.
 *
 * App 在任何界面都不展示成人条目, 也不允许打开或播放. 服务端的搜索, 热度排行和收藏接口带有成人标记, 可以直接过滤;
 * 推荐, 时间表, 关联条目等接口没有标记, 用此列表过滤. 未知的成人条目在打开时由
 * [SubjectCollectionRepository.subjectCollectionFlow] 拒绝, 之后就会出现在此列表中.
 */
fun interface RestrictedSubjectIds {
    suspend fun get(): Set<Int>
}
