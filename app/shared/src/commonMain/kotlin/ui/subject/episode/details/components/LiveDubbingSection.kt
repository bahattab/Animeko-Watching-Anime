package me.him188.ani.app.ui.subject.episode.details.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.him188.ani.app.data.models.preference.DubbingLanguage
import me.him188.ani.app.data.models.preference.LiveDubbingSettings
import me.him188.ani.app.domain.dubbing.DubbingModelState
import me.him188.ani.app.domain.dubbing.LiveDubbingService
import me.him188.ani.app.domain.dubbing.LiveDubbingStatus
import me.him188.ani.app.ui.foundation.text.Text
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.settings_live_dubbing_retry
import me.him188.ani.app.ui.lang.settings_live_dubbing_use_mobile_data
import me.him188.ani.app.ui.lang.subject_episode_dubbing
import me.him188.ani.app.ui.media.renderDubbingLanguage
import me.him188.ani.app.ui.media.renderLiveDubbingMessage
import me.him188.ani.app.ui.media.toggleLanguage
import org.jetbrains.compose.resources.stringResource

/**
 * 播放器下方的配音按钮, 每种语言一个. 点击后自动下载模型并开始配音, 再次点击关闭.
 */
@Composable
fun LiveDubbingSection(
    service: LiveDubbingService,
    settings: LiveDubbingSettings,
    onUpdate: (LiveDubbingSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val modelState by service.models.state.collectAsStateWithLifecycle()
    val isWaitingForWifi by service.autoDownloader.isWaitingForWifi.collectAsStateWithLifecycle()
    val status by service.status.collectAsStateWithLifecycle()
    LiveDubbingSection(
        settings, onUpdate, modelState, isWaitingForWifi, status,
        modelBytes = service.models.totalSize,
        onRetryDownload = service.autoDownloader::retry,
        onUseMeteredNetwork = service.autoDownloader::useMeteredNetwork,
        modifier,
    )
}

@Composable
internal fun LiveDubbingSection(
    settings: LiveDubbingSettings,
    onUpdate: (LiveDubbingSettings) -> Unit,
    modelState: DubbingModelState,
    isWaitingForWifi: Boolean,
    status: LiveDubbingStatus,
    modelBytes: Long,
    onRetryDownload: () -> Unit,
    onUseMeteredNetwork: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier.fillMaxWidth().testTag(LiveDubbingSectionTestTags.SECTION),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, Modifier.size(20.dp))
                    Text(
                        stringResource(Lang.subject_episode_dubbing),
                        style = MaterialTheme.typography.titleSmall,
                        softWrap = false,
                    )
                }
                for (language in DubbingLanguage.entries) {
                    val isSelected = settings.enabled && settings.language == language
                    FilterChip(
                        selected = isSelected,
                        onClick = { onUpdate(settings.toggleLanguage(language)) },
                        label = { Text(renderDubbingLanguage(language), softWrap = false) },
                        modifier = Modifier.testTag(LiveDubbingSectionTestTags.language(language)),
                        leadingIcon = if (isSelected) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, Modifier.size(18.dp)) }
                        } else null,
                    )
                }
            }
            renderLiveDubbingMessage(settings.enabled, modelState, isWaitingForWifi, status, modelBytes)?.let {
                Text(
                    it,
                    Modifier.padding(bottom = 4.dp).testTag(LiveDubbingSectionTestTags.MESSAGE),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (settings.enabled) {
                when {
                    isWaitingForWifi -> TextButton(
                        onUseMeteredNetwork,
                        Modifier.testTag(LiveDubbingSectionTestTags.USE_METERED),
                    ) {
                        Text(stringResource(Lang.settings_live_dubbing_use_mobile_data))
                    }

                    modelState == DubbingModelState.Failed -> TextButton(
                        onRetryDownload,
                        Modifier.testTag(LiveDubbingSectionTestTags.RETRY),
                    ) {
                        Text(stringResource(Lang.settings_live_dubbing_retry))
                    }

                    modelState is DubbingModelState.Downloading -> LinearProgressIndicator(
                        progress = { modelState.progress },
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    )
                }
            }
        }
    }
}

internal object LiveDubbingSectionTestTags {
    const val SECTION = "liveDubbingSection"
    const val MESSAGE = "liveDubbingMessage"
    const val RETRY = "liveDubbingSectionRetry"
    const val USE_METERED = "liveDubbingSectionUseMetered"
    fun language(language: DubbingLanguage) = "liveDubbingLanguage-${language.name}"
}
