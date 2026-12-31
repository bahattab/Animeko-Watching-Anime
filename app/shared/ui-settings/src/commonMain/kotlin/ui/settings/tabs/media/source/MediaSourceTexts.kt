/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.settings.tabs.media.source

import androidx.compose.runtime.Composable
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.media_source_arg_bitrate
import me.him188.ani.app.ui.lang.media_source_arg_bitrate_transcode
import me.him188.ani.app.ui.lang.media_source_arg_emby_api_key
import me.him188.ani.app.ui.lang.media_source_arg_emby_user_id
import me.him188.ani.app.ui.lang.media_source_arg_jellyfin_api_key
import me.him188.ani.app.ui.lang.media_source_arg_jellyfin_auth
import me.him188.ani.app.ui.lang.media_source_arg_jellyfin_user_id
import me.him188.ani.app.ui.lang.media_source_arg_password
import me.him188.ani.app.ui.lang.media_source_arg_password_mode_only
import me.him188.ani.app.ui.lang.media_source_arg_play_mode
import me.him188.ani.app.ui.lang.media_source_arg_server_url
import me.him188.ani.app.ui.lang.media_source_arg_transcode
import me.him188.ani.app.ui.lang.media_source_arg_username
import me.him188.ani.app.ui.lang.media_source_desc_bangumi
import me.him188.ani.app.ui.lang.media_source_desc_dmhy
import me.him188.ani.app.ui.lang.media_source_desc_ikaros
import me.him188.ani.app.ui.lang.media_source_desc_json_api
import me.him188.ani.app.ui.lang.media_source_desc_local_cache
import me.him188.ani.app.ui.lang.media_source_desc_rss
import me.him188.ani.app.ui.lang.media_source_desc_selector
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * 内置数据源的描述以及参数说明在当前语言下的文案.
 *
 * 数据源模块不依赖 UI 资源, 自带的说明是固定的中文文本 [text], 因此以原文查找.
 * 来自订阅或用户的文本没有对应的资源, 返回原文.
 */
@Composable
internal fun renderMediaSourceText(text: String): String =
    mediaSourceTextResources[text]?.let { stringResource(it) } ?: text

internal val mediaSourceTextResources: Map<String, StringResource> by lazy {
    mapOf(
        "本地缓存" to Lang.media_source_desc_local_cache,
        "提供观看记录数据" to Lang.media_source_desc_bangumi,
        "通用 CSS Selector 数据源" to Lang.media_source_desc_selector,
        "通用 JSON 接口数据源" to Lang.media_source_desc_json_api,
        "通用 RSS BT 数据源" to Lang.media_source_desc_rss,
        "动漫资源聚合网站" to Lang.media_source_desc_dmhy,
        "专注于 ACGMN 的内容管理系统 (CMS)" to Lang.media_source_desc_ikaros,
        "用户名" to Lang.media_source_arg_username,
        "密码" to Lang.media_source_arg_password,
        "服务器地址\n示例: http://localhost:8096" to Lang.media_source_arg_server_url,
        "User ID, 可在 Emby \"控制台 - 用户\" 中选择一个用户, 在浏览器地址栏找到 \"userId=\" 后面的内容\n示例: cc91f58d951648829c90115520f6adec" to Lang.media_source_arg_emby_user_id,
        "API Key, 可在 Emby \"控制台 - API 秘钥\" 中添加\n示例: b7292a71d51a6bf3a31036086a6d2e23" to Lang.media_source_arg_emby_api_key,
        "播放模式: download 使用原始下载接口; stream 使用流媒体接口" to Lang.media_source_arg_play_mode,
        "仅 stream 模式使用。开启后由服务端转码输出 HLS 流，关闭则直出原流 (static=true)" to Lang.media_source_arg_transcode,
        "仅 stream 模式使用。视频目标码率上限 (Mbps)，默认 20" to Lang.media_source_arg_bitrate,
        "仅 stream 转码模式使用。视频目标码率上限 (Mbps)，默认 20" to Lang.media_source_arg_bitrate_transcode,
        "认证方式: apiKey 使用 User ID 与 API Key; usernamePassword 使用用户名与密码登录" to Lang.media_source_arg_jellyfin_auth,
        "仅 API Key 模式使用。可在 Jellyfin \"控制台 - 用户\" 中选择一个用户, 在浏览器地址栏找到 \"userId=\" 后面的内容" to Lang.media_source_arg_jellyfin_user_id,
        "仅 API Key 模式使用。可在 Jellyfin \"控制台 - API 秘钥\" 中添加" to Lang.media_source_arg_jellyfin_api_key,
        "仅用户名密码模式使用" to Lang.media_source_arg_password_mode_only,
    )
}
