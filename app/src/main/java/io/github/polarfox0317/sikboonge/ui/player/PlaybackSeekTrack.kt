package io.github.polarfox0317.sikboonge.ui.player

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.SliderState
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Keeps the existing seek thumb gap while the track itself is drawn by Material's official wavy
 * progress component. Slider continues to own seeking, keyboard input, thumb, and accessibility.
 */
private val SeekThumbTrackGap = 6.dp
private val SeekThumbWidth = 4.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WavySeekTrack(
    state: SliderState,
    waveActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val halfGapAroundThumb = with(LocalDensity.current) { (SeekThumbWidth / 2 + SeekThumbTrackGap).toPx() }
    PlayerWavyProgressIndicator(
        progress = { state.coercedValueAsFraction },
        waveActive = waveActive,
        modifier = modifier.fillMaxWidth()
            .height(WavyProgressIndicatorDefaults.LinearContainerHeight)
            .drawWithContent {
                val fraction = state.coercedValueAsFraction.coerceIn(0f, 1f)
                val thumbCenter = size.width * (if (rtl) 1f - fraction else fraction)
                val thumbGap = Path().apply {
                    addRect(
                        Rect(
                            left = thumbCenter - halfGapAroundThumb,
                            top = 0f,
                            right = thumbCenter + halfGapAroundThumb,
                            bottom = size.height,
                        ),
                    )
                }
                clipPath(thumbGap, clipOp = ClipOp.Difference) {
                    this@drawWithContent.drawContent()
                }
            }
            .clearAndSetSemantics { },
    )
}
