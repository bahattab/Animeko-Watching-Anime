/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.videoplayer.player

import org.openani.mediamp.MediampPlayer
import org.openani.mediamp.mpv.MPVHandle
import kotlin.math.log10

/**
 * 在用户设置的音量之外, 再把视频的声音乘以 [volume]. 不改变播放器显示的音量. 不是 mpv 后端时什么也不做.
 *
 * @param volume 范围 `0..1`, `1` 是原本的音量.
 */
fun MediampPlayer.setMpvVolumeGain(volume: Float) {
    (impl as? MPVHandle)?.setPropertyDouble("volume-gain", volumeToDecibels(volume))
}

/** mpv 的 `volume-gain` 以分贝为单位, 默认允许的最小值是 [MIN_VOLUME_GAIN]. */
internal fun volumeToDecibels(volume: Float): Double =
    if (volume <= 0f) MIN_VOLUME_GAIN else (20 * log10(volume.toDouble())).coerceIn(MIN_VOLUME_GAIN, 0.0)

private const val MIN_VOLUME_GAIN = -96.0
