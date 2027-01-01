/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.data.persistent

import androidx.datastore.core.DataStore
import kotlinx.coroutines.delay
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import java.io.IOException
import java.nio.file.AccessDeniedException
import kotlin.time.Duration.Companion.milliseconds

/**
 * 写入时系统拒绝替换文件则稍后重试.
 *
 * DataStore 先写临时文件再替换原文件. 在 Windows 上, 杀毒软件或索引服务正在读取其中一个文件时, 替换会短暂失败,
 * 而更新设置的调用方通常不处理异常, 会导致应用崩溃.
 */
internal fun <T> DataStore<T>.retryDeniedWrites(): DataStore<T> = RetryDeniedWritesDataStore(this)

private class RetryDeniedWritesDataStore<T>(
    private val delegate: DataStore<T>,
) : DataStore<T> by delegate {
    override suspend fun updateData(transform: suspend (t: T) -> T): T {
        for (retryDelay in RETRY_DELAYS) {
            try {
                return delegate.updateData(transform)
            } catch (e: IOException) {
                if (generateSequence<Throwable>(e) { it.cause }.none { it is AccessDeniedException }) throw e
                logger.warn(e) { "Could not replace the data file, retrying in $retryDelay" }
                delay(retryDelay)
            }
        }
        return delegate.updateData(transform)
    }

    private companion object {
        private val logger = logger<RetryDeniedWritesDataStore<*>>()
        private val RETRY_DELAYS = listOf(50, 100, 250, 500, 1000).map { it.milliseconds }
    }
}
