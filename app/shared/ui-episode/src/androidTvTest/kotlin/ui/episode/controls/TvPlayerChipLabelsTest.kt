package me.him188.ani.tv.ui.episode.controls

import androidx.compose.ui.unit.dp
import me.him188.ani.tv.ui.episode.presentation.TvPlayerPanel
import kotlin.test.Test
import kotlin.test.assertEquals

class TvPlayerChipLabelsTest {
    private val widths = mapOf(
        TvPlayerPanel.Dubbing to 50.dp,
        TvPlayerPanel.DanmakuSettings to 120.dp,
        TvPlayerPanel.VideoSettings to 130.dp,
    )

    @Test
    fun `keeps every label that fits`() {
        assertEquals(widths.keys, panelsWithLabels(widths, 300.dp))
    }

    @Test
    fun `drops the widest labels first`() {
        assertEquals(setOf(TvPlayerPanel.Dubbing, TvPlayerPanel.DanmakuSettings), panelsWithLabels(widths, 299.dp))
        assertEquals(setOf(TvPlayerPanel.Dubbing), panelsWithLabels(widths, 169.dp))
        assertEquals(emptySet(), panelsWithLabels(widths, 0.dp))
    }
}
