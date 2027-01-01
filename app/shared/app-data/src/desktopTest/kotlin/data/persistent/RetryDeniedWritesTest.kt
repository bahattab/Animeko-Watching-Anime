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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import java.io.IOException
import java.nio.file.AccessDeniedException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RetryDeniedWritesTest {
    private val denied = IOException("Unable to rename", AccessDeniedException("settings.tmp"))

    private class FakeDataStore(private val failures: Int, private val failure: IOException) : DataStore<Int> {
        override val data = MutableStateFlow(0)
        var attempts = 0

        override suspend fun updateData(transform: suspend (t: Int) -> Int): Int {
            val newData = transform(data.value)
            if (attempts++ < failures) throw failure
            data.value = newData
            return newData
        }
    }

    @Test
    fun `retries when the file is briefly locked and applies the change once`() = runTest {
        val store = FakeDataStore(failures = 3, denied)
        assertEquals(1, store.retryDeniedWrites().updateData { it + 1 })
        assertEquals(4, store.attempts)
        assertEquals(1, store.data.value)
    }

    @Test
    fun `gives up when the file stays locked`() = runTest {
        val store = FakeDataStore(failures = Int.MAX_VALUE, denied)
        assertFailsWith<IOException> { store.retryDeniedWrites().updateData { it + 1 } }
        assertEquals(6, store.attempts)
        assertEquals(0, store.data.value)
    }

    @Test
    fun `does not retry other failures`() = runTest {
        val store = FakeDataStore(failures = 1, IOException("disk full"))
        assertFailsWith<IOException> { store.retryDeniedWrites().updateData { it + 1 } }
        assertEquals(1, store.attempts)
    }
}
