/*
 * Copyright (C) 2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.settings.tabs.about

import androidx.compose.ui.test.onNodeWithText
import me.him188.ani.app.platform.currentAniBuildConfig
import me.him188.ani.app.ui.foundation.ProvideCompositionLocalsForPreview
import me.him188.ani.app.ui.framework.runAniComposeUiTest
import kotlin.test.Test

class AboutVersionTest {
    @Test
    fun `about page shows the release version`() = runAniComposeUiTest {
        setContent {
            ProvideCompositionLocalsForPreview {
                AboutTab(AboutTabInfo(currentAniBuildConfig.releaseVersion), {}, {}, {}, {}, {}, {}, {}, {})
            }
        }
        onNodeWithText(currentAniBuildConfig.releaseVersion).assertExists()
    }

    @Test
    fun `build info shows the release version with the upstream version`() = runAniComposeUiTest {
        val config = currentAniBuildConfig
        setContent {
            ProvideCompositionLocalsForPreview {
                BuildInfoTab(BuildInfo.current())
            }
        }
        onNodeWithText("${config.releaseVersion} (${config.versionName})").assertExists()
    }
}
