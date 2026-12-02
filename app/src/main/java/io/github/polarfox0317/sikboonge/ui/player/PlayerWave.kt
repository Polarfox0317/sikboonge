package io.github.polarfox0317.sikboonge.ui.player

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun playerWaveAmplitude(progress: Float, waveActive: Boolean, firstDrawReady: Boolean): Float =
    if (waveActive && firstDrawReady) WavyProgressIndicatorDefaults.indicatorAmplitude(progress) else 0f

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlayerWavyProgressIndicator(
    progress: () -> Float,
    waveActive: Boolean,
    modifier: Modifier = Modifier,
) {
    var firstDrawReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        firstDrawReady = true
    }
    val currentWaveActive = rememberUpdatedState(waveActive)
    val currentFirstDrawReady = rememberUpdatedState(firstDrawReady)
    val officialAmplitude: (Float) -> Float = remember(currentWaveActive, currentFirstDrawReady) {
        { value ->
            playerWaveAmplitude(value, currentWaveActive.value, currentFirstDrawReady.value)
        }
    }
    LinearWavyProgressIndicator(
        progress = progress,
        modifier = modifier,
        amplitude = officialAmplitude,
    )
}
