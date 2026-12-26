package com.jarvis.assistant.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.R
import com.jarvis.assistant.data.JarvisUiState
import com.jarvis.assistant.data.OrbDebugOverride
import com.jarvis.assistant.data.OrbState
import com.jarvis.assistant.ui.orb.JarvisOrb
import com.jarvis.assistant.ui.theme.JarvisThemeAccess
import kotlinx.coroutines.delay
import kotlin.math.sin

/**
 * Minimal home screen containing ONLY:
 * (1) centered 3D Fibonacci orb,
 * (2) one small monospace status line under it,
 * (3) plain text "settings" link top-right,
 * (4) hidden debug row toggled by long-pressing the status line.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    uiState: JarvisUiState,
    onOpenSettings: () -> Unit,
    onOrbTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = JarvisThemeAccess.palette
    var debug by remember { mutableStateOf(OrbDebugOverride()) }
    var pulseAudio by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(debug.enabled, debug.pulseEnabled) {
        if (debug.enabled && debug.pulseEnabled) {
            var t = 0f
            while (true) {
                t += 0.08f
                pulseAudio = ((sin(t) + 1f) * 0.5f).coerceIn(0f, 1f)
                delay(16L)
            }
        } else {
            pulseAudio = 0f
        }
    }

    val effectiveState = if (debug.enabled) debug.forcedState else uiState.orbState
    val effectiveAudio = if (debug.enabled) {
        if (debug.pulseEnabled) pulseAudio else debug.manualAudioLevel
    } else {
        uiState.audioLevel
    }

    val statusText = when {
        !uiState.transientError.isNullOrBlank() -> uiState.transientError.lowercase()
        !uiState.hasApiKey -> stringResource(R.string.status_missing_key)
        else -> when (effectiveState) {
            OrbState.STANDBY -> stringResource(R.string.status_standby)
            OrbState.LISTENING -> stringResource(R.string.status_listening)
            OrbState.THINKING -> stringResource(R.string.status_thinking)
            OrbState.SPEAKING -> stringResource(R.string.status_speaking)
        }
    }

    val settingsLabel = stringResource(R.string.status_settings)
    val settingsCd = stringResource(R.string.cd_settings)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Plain text "settings" link top-right (word only, no gear icon)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 16.dp)
                .minimumInteractiveComponentSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpenSettings
                )
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .testTag("settings_link")
                .semantics { contentDescription = settingsCd },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = settingsLabel,
                style = MaterialTheme.typography.labelMedium,
                color = palette.secondary
            )
        }

        // Centered orb + single monospace status line
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            JarvisOrb(
                state = effectiveState,
                audioLevel = effectiveAudio,
                contentDesc = stringResource(R.string.cd_orb),
                onClick = onOrbTap,
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .fillMaxWidth(0.86f)
                    .aspectRatio(1f)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                        onLongClick = {
                            debug = debug.copy(enabled = !debug.enabled)
                        }
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("status_line"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.secondary,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Hidden debug row toggled by long-pressing the status line
        if (debug.enabled) {
            DebugOrbBar(
                debug = debug,
                onChange = { debug = it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .padding(horizontal = 16.dp, vertical = 16.dp)
            )
        }
    }
}

@Composable
private fun DebugOrbBar(
    debug: OrbDebugOverride,
    onChange: (OrbDebugOverride) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = JarvisThemeAccess.palette
    Column(
        modifier = modifier
            .background(palette.background)
            .padding(vertical = 8.dp)
            .testTag("debug_bar"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OrbState.entries.forEach { stateOption ->
                val selected = debug.forcedState == stateOption
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onChange(debug.copy(forcedState = stateOption)) }
                        )
                        .padding(horizontal = 8.dp, vertical = 10.dp)
                        .testTag("debug_state_${stateOption.statusLabel}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stateOption.statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) palette.foreground else palette.secondary
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Slider(
                value = debug.manualAudioLevel,
                onValueChange = { onChange(debug.copy(manualAudioLevel = it)) },
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = palette.foreground,
                    activeTrackColor = palette.foreground,
                    inactiveTrackColor = palette.divider
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("debug_audio_slider")
            )

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onChange(debug.copy(pulseEnabled = !debug.pulseEnabled)) }
                    )
                    .padding(horizontal = 8.dp, vertical = 12.dp)
                    .testTag("debug_pulse_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (debug.pulseEnabled) "pulse:on" else "pulse:off",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (debug.pulseEnabled) palette.foreground else palette.secondary
                )
            }
        }
    }
}
