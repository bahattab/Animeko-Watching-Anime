/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import me.him188.ani.app.data.models.preference.RemoteNotificationChannel
import me.him188.ani.app.data.models.preference.RemoteNotificationChannelType
import me.him188.ani.app.domain.autodownload.EpisodeEvent
import me.him188.ani.datasources.api.EpisodeSort
import me.him188.ani.utils.ktor.asScopedHttpClient
import me.him188.ani.utils.ktor.registerLogging
import me.him188.ani.utils.logging.Logger
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class RemoteNotificationMessageTest {
    @Test
    fun `message names the subject and the episode`() = runTest {
        val aired = RemoteNotificationMessage.of(
            EpisodeEvent.Aired(1, "Show", "https://img", 2, EpisodeSort(5), "Name"),
        )
        assertEquals("Show", aired.title)
        assertTrue("05" in aired.body, aired.body)
        assertTrue(aired.body.endsWith("\nName"), aired.body)
        assertEquals("https://img", aired.imageUrl)

        val downloaded = RemoteNotificationMessage.of(
            EpisodeEvent.Downloaded(1, "Show", "file:///cover", 2, EpisodeSort(5), "", "d"),
        )
        assertFalse("\n" in downloaded.body)
        assertNotEquals(aired.body.substringBefore("\n"), downloaded.body)
        assertEquals(null, downloaded.imageUrl)
    }

    @Test
    fun `test message is sent once and no secret is logged`() = runTest {
        val logs = mutableListOf<String>()
        val logger = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Logger::class.java)) { _, method, args ->
            if (method.returnType == Boolean::class.javaPrimitiveType) {
                true
            } else {
                logs += args.orEmpty().joinToString()
                null
            }
        } as Logger
        val bodies = mutableListOf<String>()
        val client = HttpClient(
            MockEngine {
                bodies += it.body.toByteArray().decodeToString()
                if (bodies.size == 1) respond("{}") else throw IOException(it.url.toString())
            },
        ) { install(HttpTimeout) }
        client.registerLogging(logger)
        val sender = RemoteNotificationSender(client.asScopedHttpClient())
        val channel = RemoteNotificationChannel(
            "id", RemoteNotificationChannelType.TELEGRAM, token = "secret-token", target = "secret-chat",
        )

        assertEquals(RemoteNotificationResult.Success, sender.sendTest(channel))
        assertTrue("Animeko" in bodies.single())
        assertEquals(RemoteNotificationResult.Unreachable, sender.sendTest(channel))

        assertEquals(2, bodies.size)
        assertEquals(2, logs.size)
        assertFalse(logs.any { "secret" in it }, logs.toString())
    }
}
