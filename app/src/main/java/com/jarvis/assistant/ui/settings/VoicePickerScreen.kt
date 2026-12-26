package com.jarvis.assistant.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.R
import com.jarvis.assistant.data.JarvisVoice
import com.jarvis.assistant.ui.theme.JarvisThemeAccess

/** Full-screen picker for the 8 Gemini Live voices with live preview buttons. */
@Composable
fun VoicePickerScreen(
    selectedVoice: JarvisVoice,
    previewingVoice: JarvisVoice?,
    hasApiKey: Boolean,
    onSelectVoice: (JarvisVoice) -> Unit,
    onPreviewVoice: (JarvisVoice) -> Unit,
    onStopPreview: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler {
        onStopPreview()
        onBack()
    }

    val palette = JarvisThemeAccess.palette
    val playLabel = stringResource(R.string.action_play)
    val stopLabel = stringResource(R.string.action_stop)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        SettingsHeader(
            title = stringResource(R.string.settings_voice),
            onBack = {
                onStopPreview()
                onBack()
            }
        )
        HairlineDivider()

        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            itemsIndexed(JarvisVoice.entries) { _, voice ->
                val isSelected = voice == selectedVoice
                val isPlaying = voice == previewingVoice

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectVoice(voice) }
                        )
                        .padding(horizontal = 24.dp, vertical = 14.dp)
                        .testTag("voice_row_${voice.displayName}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isSelected) "${voice.displayName}  *" else voice.displayName,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isSelected) palette.foreground else palette.secondary
                    )

                    MonoAction(
                        label = if (isPlaying) stopLabel else playLabel,
                        enabled = hasApiKey || isPlaying,
                        emphasized = isPlaying || isSelected,
                        onClick = {
                            if (isPlaying) {
                                onStopPreview()
                            } else {
                                onSelectVoice(voice)
                                onPreviewVoice(voice)
                            }
                        },
                        testTag = "voice_play_${voice.displayName}"
                    )
                }
                HairlineDivider()
            }
        }
    }
}
