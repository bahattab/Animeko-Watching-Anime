/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import me.him188.ani.utils.logging.info
import me.him188.ani.utils.logging.logger
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.time.measureTime

/**
 * 用 LiteRT-LM 在 CPU 上运行 [DubbingTranslationModel].
 *
 * 运行库第一次加载模型时, 在模型旁边生成一个与模型差不多大的缓存文件. 有了缓存后加载只需不到一秒, 而且权重映射自文件, 不占用堆内存.
 */
internal class LiteRtTextGenerator private constructor(
    private val engine: Engine,
    private val executor: ExecutorService,
) : TextGenerator {
    override suspend fun generate(prompt: String): String = executor.runCancellable { onCancel ->
        engine.createConversation(ConversationConfig(samplerConfig = GREEDY)).use { conversation ->
            val cancellation = Cancellation(conversation)
            onCancel(cancellation::cancel)
            try {
                conversation.sendMessage(prompt).contents.contents
                    .filterIsInstance<Content.Text>().joinToString("") { it.text }.trim()
            } finally {
                cancellation.finish()
            }
        }
    }

    /** 生成结束后不能再访问 [conversation]. */
    private class Cancellation(private var conversation: Conversation?) {
        @Synchronized
        fun cancel() {
            conversation?.cancelProcess()
        }

        @Synchronized
        fun finish() {
            conversation = null
        }
    }

    /** 等待正在进行的生成结束后释放. */
    override fun close() {
        executor.execute { engine.close() }
        executor.shutdown()
    }

    companion object {
        private val logger = logger<LiteRtTextGenerator>()

        /** 每次选择最可能的词, 翻译不需要随机性. */
        private val GREEDY = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0)

        /** 提示词和译文的总长度上限. */
        private const val MAX_TOKENS = 1024

        suspend fun load(model: File): LiteRtTextGenerator {
            val executor = Executors.newSingleThreadExecutor { runnable ->
                Thread(runnable, "dubbing-translation").apply { isDaemon = true }
            }
            try {
                return executor.runCancellable {
                    val engine = Engine(
                        EngineConfig(
                            model.path, Backend.CPU(dubbingThreadCount()),
                            maxNumTokens = MAX_TOKENS, cacheDir = model.parentFile.path,
                        ),
                    )
                    val elapsed = measureTime { engine.initialize() }
                    logger.info { "Loaded translation model in $elapsed" }
                    LiteRtTextGenerator(engine, executor)
                }
            } catch (e: Throwable) {
                executor.shutdown()
                throw e
            }
        }

        /**
         * 在执行器的线程上运行阻塞的 [block]. 取消时立即返回, 并调用 [block] 注册的回调让它尽快结束.
         */
        private suspend fun <T> ExecutorService.runCancellable(block: (onCancel: (() -> Unit) -> Unit) -> T): T =
            suspendCancellableCoroutine { continuation ->
                execute {
                    if (!continuation.isActive) return@execute
                    continuation.resumeWith(
                        runCatching { block { action -> continuation.invokeOnCancellation { action() } } },
                    )
                }
            }
    }
}
