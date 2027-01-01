/*
 * Copyright (C) 2024-2025 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.episode

import me.him188.ani.app.data.network.SubjectService
import me.him188.ani.app.data.models.subject.preferredDisplayName as subjectPreferredDisplayName
import me.him188.ani.app.data.repository.subject.RestrictedSubjectIds
import me.him188.ani.app.domain.usecase.UseCase
import me.him188.ani.client.models.AniSubjectRecommendation
import me.him188.ani.utils.platform.Uuid


class SubjectRecommendation(
    val subjectId: Int,
    val name: String,
    val nameCn: String?,
    val desc1: String,
    val desc2: String,
    val imageUrl: String,
) {
    val uniqueId: String = Uuid.randomString()
}

/**
 * 根据用户偏好选择的显示名称, 与 [subjectPreferredDisplayName] 同一约定.
 * @param useOriginalTitle 为 `true` 时优先显示原名 ([SubjectRecommendation.name]).
 */
fun SubjectRecommendation.preferredDisplayName(useOriginalTitle: Boolean): String =
    if (useOriginalTitle) {
        name.ifBlank { nameCn.orEmpty() }
    } else {
        nameCn.takeIf { !it.isNullOrBlank() } ?: name
    }

fun interface GetSubjectRecommendationUseCase : UseCase {
    suspend operator fun invoke(subjectId: Int): List<SubjectRecommendation>
}

class GetSubjectRecommendationUseCaseImpl(
    private val service: SubjectService,
    private val restrictedSubjectIds: RestrictedSubjectIds,
) : GetSubjectRecommendationUseCase {
    override suspend fun invoke(subjectId: Int): List<SubjectRecommendation> {
        return service.getSubjectRecommendations(subjectId, 15).toSubjectRecommendations(restrictedSubjectIds.get())
    }
}

/**
 * 只保留番剧条目.
 *
 * 服务端会在推荐中插入广告, 其中有成人内容. 广告带有外部链接, 条目 ID 为负数或缺失; App 不展示任何广告.
 */
internal fun List<AniSubjectRecommendation>.toSubjectRecommendations(restricted: Set<Int>): List<SubjectRecommendation> =
    mapNotNull { item ->
        val subjectId = item.subjectId?.takeIf { it in 1..Int.MAX_VALUE.toLong() }?.toInt()
        if (subjectId == null || item.uri != null || subjectId in restricted) return@mapNotNull null
        SubjectRecommendation(
            subjectId = subjectId,
            name = item.subjectName,
            nameCn = item.subjectNameCn,
            desc1 = item.desc1,
            desc2 = item.desc2,
            imageUrl = item.imageUrl,
        )
    }
