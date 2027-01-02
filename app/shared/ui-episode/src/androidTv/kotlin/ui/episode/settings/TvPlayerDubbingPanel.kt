package me.him188.ani.tv.ui.episode.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import me.him188.ani.app.data.models.preference.DubbingLanguage
import me.him188.ani.app.domain.dubbing.DubbingModelState
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.settings_live_dubbing_retry
import me.him188.ani.app.ui.lang.settings_live_dubbing_use_mobile_data
import me.him188.ani.app.ui.lang.video_player_off
import me.him188.ani.app.ui.media.renderDubbingLanguage
import me.him188.ani.app.ui.media.renderLiveDubbingMessage
import me.him188.ani.tv.ui.episode.TvDubbingState
import me.him188.ani.tv.ui.episode.TvEpisodeIntent
import me.him188.ani.tv.ui.episode.components.TvPlayerOptionPanelLayout
import me.him188.ani.tv.ui.episode.presentation.TvPlayerPanel
import me.him188.ani.tv.ui.foundation.text.Text
import me.him188.ani.tv.ui.foundation.widgets.TvOptionDefaults
import me.him188.ani.tv.ui.foundation.widgets.TvOptionRow
import org.jetbrains.compose.resources.stringResource

/** 选择配音的语言. 选择后自动下载模型并开始配音. */
@Composable
internal fun TvPlayerDubbingPanel(
    state: TvDubbingState,
    onIntent: (TvEpisodeIntent) -> Boolean,
    listState: LazyListState,
    entryModifier: Modifier,
    modifier: Modifier = Modifier,
) {
    val selected = state.settings.language.takeIf { state.settings.enabled }
    val message = renderLiveDubbingMessage(
        state.settings.enabled, state.modelState, state.isWaitingForWifi, state.status, state.modelBytes,
    )
    TvPlayerOptionPanelLayout(TvPlayerPanel.Dubbing, listState, modifier) {
        items(listOf(null) + DubbingLanguage.entries, key = { it?.name ?: "OFF" }) { language ->
            TvOptionRow(
                language?.let { renderDubbingLanguage(it) } ?: stringResource(Lang.video_player_off),
                modifier = (if (language == selected) entryModifier else Modifier)
                    .testTag("tv-dubbing-${language?.name ?: "OFF"}"),
                selected = language == selected,
            ) { onIntent(TvEpisodeIntent.SetDubbing(language)) }
        }
        if (message != null) {
            item("message") {
                Text(
                    message,
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("tv-dubbing-message"),
                    color = TvOptionDefaults.Muted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (selected != null && state.isWaitingForWifi) {
            item("metered") {
                TvOptionRow(stringResource(Lang.settings_live_dubbing_use_mobile_data)) {
                    onIntent(TvEpisodeIntent.DownloadDubbingOnMeteredNetwork)
                }
            }
        } else if (selected != null && state.modelState == DubbingModelState.Failed) {
            item("retry") {
                TvOptionRow(stringResource(Lang.settings_live_dubbing_retry)) {
                    onIntent(TvEpisodeIntent.RetryDubbingDownload)
                }
            }
        }
    }
}
