/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.android.activity

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.R as AppCompatR
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.him188.ani.android.BuildConfig
import me.him188.ani.app.data.repository.RepositoryException
import me.him188.ani.app.data.repository.user.QrLoginRepository
import me.him188.ani.app.data.repository.user.SettingsRepository
import me.him188.ani.app.domain.episode.EpisodeLink
import me.him188.ani.app.domain.episode.ResolveEpisodeLinkUseCase
import me.him188.ani.app.domain.foundation.LoadError
import me.him188.ani.app.navigation.AniNavigator
import me.him188.ani.app.pip.PIPModeChangedListener
import me.him188.ani.app.pip.PictureInPictureHost
import me.him188.ani.app.pip.UserLeaveHintListener
import me.him188.ani.app.platform.AniComponentActivity
import me.him188.ani.app.platform.PermissionManager
import me.him188.ani.app.platform.rememberPlatformWindow
import me.him188.ani.app.ui.exprovider.ExternalContentProviderFactory
import me.him188.ani.app.ui.exprovider.LocalExternalContentProvider
import me.him188.ani.app.ui.foundation.layout.LocalPlatformWindow
import me.him188.ani.app.ui.foundation.theme.SystemBarColorEffect
import me.him188.ani.app.ui.foundation.widgets.LocalToaster
import me.him188.ani.app.ui.foundation.widgets.Toaster
import me.him188.ani.app.ui.foundation.widgets.showLoadError
import me.him188.ani.app.ui.main.AniApp
import me.him188.ani.app.ui.main.AniAppContent
import me.him188.ani.utils.logging.error
import me.him188.ani.utils.logging.logger
import org.koin.android.ext.android.inject
import java.util.concurrent.CopyOnWriteArrayList

class MainActivity : AniComponentActivity(), PictureInPictureHost {
    companion object {
        /**
         * 剧集链接所属的条目 id. 提供时不需要联网查询, 离线也能打开已下载的剧集.
         */
        const val EXTRA_SUBJECT_ID = "me.him188.ani.extra.SUBJECT_ID"
    }

    private val logger = logger<MainActivity>()
    private val aniNavigator = AniNavigator()
    private val resolveEpisodeLink: ResolveEpisodeLinkUseCase by inject()
    private val settingsRepository: SettingsRepository by inject()
    private val permissionManager: PermissionManager by inject()
    private var linkNavigationJob: Job? = null
    private val toaster = object : Toaster {
        override fun toast(text: String) {
            Toast.makeText(this@MainActivity, text, Toast.LENGTH_LONG).show()
        }
    }

    private val externalContentProviderFactory: ExternalContentProviderFactory by inject()

    private val userLeaveHintListeners = CopyOnWriteArrayList<UserLeaveHintListener>()
    private val pipModeChangedListeners = CopyOnWriteArrayList<PIPModeChangedListener>()

    override fun registerUserLeaveHintListener(listener: UserLeaveHintListener): AutoCloseable {
        userLeaveHintListeners.add(listener)
        return AutoCloseable { userLeaveHintListeners.remove(listener) }
    }

    override fun registerPictureInPictureModeChangedListener(listener: PIPModeChangedListener): AutoCloseable {
        pipModeChangedListeners.add(listener)
        return AutoCloseable { pipModeChangedListeners.remove(listener) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        userLeaveHintListeners.forEach { it.onUserLeaveHint() }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipModeChangedListeners.forEach { it.onChanged(isInPictureInPictureMode) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)

        handleStartIntent(intent)
    }

    private fun handleStartIntent(intent: Intent) {
        val data = intent.data ?: return
        if (data.scheme != "ani") return
        when (data.host) {
            "subjects", "episodes" -> {
                val link = EpisodeLink.parse(data.toString()) ?: return
                linkNavigationJob?.cancel()
                val subjectId = intent.getIntExtra(EXTRA_SUBJECT_ID, 0)
                if (link is EpisodeLink.Episode && subjectId > 0) {
                    linkNavigationJob = navigateWhenReady("episode link") {
                        navigateEpisodeDetails(subjectId, link.episodeId)
                    }
                    return
                }
                linkNavigationJob = navigateWhenReady("episode link") {
                    val resolution = resolveEpisodeLink(link)
                    resolution.error?.let { toaster.showLoadError(it) }
                    val destination = resolution.destination ?: return@navigateWhenReady
                    val episodeId = destination.episodeId
                    if (episodeId == null) {
                        navigateSubjectDetails(destination.subjectId, placeholder = null)
                    } else {
                        navigateEpisodeDetails(destination.subjectId, episodeId)
                    }
                }
            }

            "qr-login" -> {
                val requestId = QrLoginRepository.parseRequestId(data.toString()) ?: return
                linkNavigationJob?.cancel()
                linkNavigationJob = navigateWhenReady("QR login confirm") { navigateQrLoginConfirm(requestId) }
            }
        }
    }

    /**
     * 第一个自动下载订阅出现时请求通知权限, 让用户知道后台下载的结果.
     */
    private fun requestNotificationPermissionOnFirstSubscription() {
        lifecycleScope.launch {
            settingsRepository.autoDownloadSettings.flow
                .map { settings -> settings.subscriptions.any { it.enabled } }
                .distinctUntilChanged()
                .drop(1) // 启动时已有的状态
                .filter { it }
                .collect { permissionManager.requestNotificationPermission(this@MainActivity) }
        }
    }

    private fun navigateWhenReady(destination: String, action: suspend AniNavigator.() -> Unit): Job =
        lifecycleScope.launch {
            try {
                if (!aniNavigator.isBackStackReady()) {
                    aniNavigator.awaitBackStack()
                    delay(1000) // 等待初始化好, 否则跳转可能无效
                }
                aniNavigator.action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error(e) { "Failed to navigate to $destination" }
                toaster.showLoadError(LoadError.fromException(RepositoryException.wrapOrThrowCancellation(e)))
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(AppCompatR.style.Theme_AppCompat_DayNight_NoActionBar) // 启动画面只用到应用开始绘制为止
        super.onCreate(savedInstanceState)
        handleStartIntent(intent)
        requestNotificationPermissionOnFirstSubscription()

        enableEdgeToEdge(
            // 透明状态栏
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            // 透明导航栏
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )

        // 允许画到 system bars
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val externalContentProvider = externalContentProviderFactory.create(this, lifecycleScope)

        setContent {
            AniApp {
                val externalComponentProviderUpdated by rememberUpdatedState(externalContentProvider)

                SystemBarColorEffect()

                CompositionLocalProvider(
                    LocalToaster provides toaster,
                    LocalPlatformWindow provides rememberPlatformWindow(this),
                    LocalExternalContentProvider provides externalComponentProviderUpdated,
                ) {
                    // Expose Modifier.testTag as resource-id in accessibility/uiautomator dumps,
                    // so UI-automation agents can locate elements by stable ids (debug only).
                    @OptIn(ExperimentalComposeUiApi::class)
                    val rootModifier = if (BuildConfig.DEBUG) {
                        Modifier.semantics { testTagsAsResourceId = true }
                    } else {
                        Modifier
                    }
                    Box(rootModifier) {
                        AniAppContent(aniNavigator)
                    }
                }
            }
        }
    }
}
