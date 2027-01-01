/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.videoplayer.media

import androidx.media3.exoplayer.ExoPlayer
import org.openani.mediamp.MediampPlayer

/**
 * 设置视频声音的音量, 不影响系统音量和应用内的其他声音. 不是 ExoPlayer 后端时什么也不做.
 *
 * @param volume 范围 `0..1`, `1` 是原本的音量.
 */
fun MediampPlayer.setExoPlayerVolume(volume: Float) {
    (impl as? ExoPlayer)?.volume = volume
}
