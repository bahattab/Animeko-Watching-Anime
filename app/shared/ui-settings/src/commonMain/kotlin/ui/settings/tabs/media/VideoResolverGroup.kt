package me.him188.ani.app.ui.settings.tabs.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import me.him188.ani.app.data.models.preference.VideoResolverSettings
import me.him188.ani.app.data.models.preference.WebViewDriver
import me.him188.ani.app.ui.foundation.LocalPlatform
import me.him188.ani.app.ui.foundation.text.Text
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.settings_video_resolver
import me.him188.ani.app.ui.lang.settings_video_resolver_auto
import me.him188.ani.app.ui.lang.settings_video_resolver_browser_count
import me.him188.ani.app.ui.lang.settings_video_resolver_browser_count_description
import me.him188.ani.app.ui.lang.settings_video_resolver_browser_count_value
import me.him188.ani.app.ui.lang.settings_video_resolver_edge
import me.him188.ani.app.ui.lang.settings_video_resolver_engine
import me.him188.ani.app.ui.lang.settings_video_resolver_engine_description
import me.him188.ani.app.ui.settings.framework.SettingsState
import me.him188.ani.app.ui.settings.framework.components.DropdownItem
import me.him188.ani.app.ui.settings.framework.components.SettingsScope
import me.him188.ani.utils.platform.isDesktop
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SettingsScope.VideoResolverGroup(
    videoResolverSettingsState: SettingsState<VideoResolverSettings>,
    modifier: Modifier = Modifier,
) {
    // There are not many options for the player.
    if (!LocalPlatform.current.isDesktop()) {
        return
    }

    val config by videoResolverSettingsState

    Group(
        title = {
            Text(stringResource(Lang.settings_video_resolver))
        },
        modifier = modifier,
    ) {
        val itemText: @Composable (WebViewDriver) -> Unit = {
            when (it) {
                WebViewDriver.CHROME -> Text("Chrome")
                WebViewDriver.EDGE -> Text(stringResource(Lang.settings_video_resolver_edge))
                WebViewDriver.AUTO -> Text(stringResource(Lang.settings_video_resolver_auto))
            }
        }
        DropdownItem(
            selected = { config.driver },
            values = { WebViewDriver.enabledEntries },
            itemText = itemText,
            exposedItemText = itemText,
            onSelect = {
                videoResolverSettingsState.update(
                    config.copy(
                        driver = it,
                    ),
                )
            },
            title = { Text(stringResource(Lang.settings_video_resolver_engine)) },
            description = { Text(stringResource(Lang.settings_video_resolver_engine_description)) },
        )
        DropdownItem(
            selected = { config.effectiveDataSourceBrowserConcurrency },
            values = { VideoResolverSettings.DataSourceBrowserConcurrencyOptions },
            itemText = { Text(stringResource(Lang.settings_video_resolver_browser_count_value, it.toString())) },
            onSelect = {
                videoResolverSettingsState.update(
                    config.copy(
                        dataSourceBrowserConcurrency = it,
                    ),
                )
            },
            title = { Text(stringResource(Lang.settings_video_resolver_browser_count)) },
            description = { Text(stringResource(Lang.settings_video_resolver_browser_count_description)) },
        )
    }
}

// TODO: More accurate icons
//@Composable
//private fun WebViewDriverIcon(driver: WebViewDriver) {
////    when (driver) {
////        else -> Icon(Icons.Rounded.TravelExplore, driver.toString())
////    }
//    Icon(Icons.Rounded.TravelExplore, driver.toString())
//}
