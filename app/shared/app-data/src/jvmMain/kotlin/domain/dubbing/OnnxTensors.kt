/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtSession

internal fun OrtSession.Result.tensor(name: String): OnnxTensor = get(name).get() as OnnxTensor

internal fun OrtSession.Result.floats(name: String): FloatArray = tensor(name).floats()

internal fun OnnxTensor.floats(): FloatArray {
    val buffer = floatBuffer
    return FloatArray(buffer.remaining()).also(buffer::get)
}
