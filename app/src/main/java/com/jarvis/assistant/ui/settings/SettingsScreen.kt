package com.jarvis.assistant.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jarvis.assistant.R
import com.jarvis.assistant.data.JarvisUiState
import com.jarvis.assistant.data.JarvisVoice
import com.jarvis.assistant.ui.theme.JarvisThemeAccess

private enum class SettingsDestination {
    ROOT,
    API_KEY,
    VOICE,
    ACCESSIBILITY
}

/**
 * Full-screen monochrome settings with EXACTLY five rows separated by 1 px hairlines:
 * api key, voice, wake word, theme, phone control.
 */
@Composable
fun SettingsScreen(
    uiState: JarvisUiState,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onTestApiKey: suspend (String?) -> Boolean,
    onSelectVoice: (JarvisVoice) -> Unit,
    onPreviewVoice: (JarvisVoice) -> Unit,
    onStopPreview: () -> Unit,
    onToggleWakeWord: () -> Unit,
    onToggleTheme: () -> Unit,
    onRefreshPhoneControl: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var destination by remember { mutableStateOf(SettingsDestination.ROOT) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshPhoneControl()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    AnimatedContent(
        targetState = destination,
        transitionSpec = {
            fadeIn(tween(220)) togetherWith fadeOut(tween(180))
        },
        label = "settings_nav",
        modifier = modifier.fillMaxSize()
    ) { target ->
        when (target) {
            SettingsDestination.ROOT -> SettingsRootList(
                uiState = uiState,
                onOpenApiKey = { destination = SettingsDestination.API_KEY },
                onOpenVoice = { destination = SettingsDestination.VOICE },
                onToggleWakeWord = onToggleWakeWord,
                onToggleTheme = onToggleTheme,
                onOpenPhoneControl = {
                    if (!uiState.phoneControlEnabled) {
                        destination = SettingsDestination.ACCESSIBILITY
                    }
                },
                onBack = onBack
            )

            SettingsDestination.API_KEY -> ApiKeyView(
                initialMaskedKey = uiState.maskedApiKey,
                hasExistingKey = uiState.hasApiKey,
                onSave = onSaveApiKey,
                onClear = onClearApiKey,
                onTestKey = onTestApiKey,
                onCancel = { destination = SettingsDestination.ROOT }
            )

            SettingsDestination.VOICE -> VoicePickerScreen(
                selectedVoice = uiState.selectedVoice,
                previewingVoice = uiState.previewingVoice,
                hasApiKey = uiState.hasApiKey,
                onSelectVoice = onSelectVoice,
                onPreviewVoice = onPreviewVoice,
                onStopPreview = onStopPreview,
                onBack = { destination = SettingsDestination.ROOT }
            )

            SettingsDestination.ACCESSIBILITY -> AccessibilityExplainerView(
                onBack = { destination = SettingsDestination.ROOT }
            )
        }
    }
}

@Composable
private fun SettingsRootList(
    uiState: JarvisUiState,
    onOpenApiKey: () -> Unit,
    onOpenVoice: () -> Unit,
    onToggleWakeWord: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenPhoneControl: () -> Unit,
    onBack: () -> Unit
) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    val palette = JarvisThemeAccess.palette
    val apiKeyValue = if (uiState.hasApiKey) uiState.maskedApiKey
    else stringResource(R.string.value_not_set)
    val wakeValue = if (uiState.wakeWordEnabled) stringResource(R.string.value_on)
    else stringResource(R.string.value_off)
    val themeValue = if (uiState.darkTheme) stringResource(R.string.value_black)
    else stringResource(R.string.value_white)
    val phoneControlValue = if (uiState.phoneControlEnabled) stringResource(R.string.value_on)
    else stringResource(R.string.value_off)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        SettingsHeader(
            title = stringResource(R.string.settings_title),
            onBack = onBack
        )
        HairlineDivider()

        // Row 1 - api key
        SettingsRow(
            label = stringResource(R.string.settings_api_key),
            value = apiKeyValue,
            onClick = onOpenApiKey,
            testTag = "settings_row_api_key"
        )
        HairlineDivider()

        // Row 2 - voice
        SettingsRow(
            label = stringResource(R.string.settings_voice),
            value = uiState.selectedVoice.displayName,
            onClick = onOpenVoice,
            testTag = "settings_row_voice"
        )
        HairlineDivider()

        // Row 3 - wake word
        SettingsRow(
            label = stringResource(R.string.settings_wake_word),
            value = wakeValue,
            onClick = onToggleWakeWord,
            testTag = "settings_row_wake_word",
            contentDesc = stringResource(R.string.cd_toggle_wake_word)
        )
        HairlineDivider()

        // Row 4 - theme
        SettingsRow(
            label = stringResource(R.string.settings_theme),
            value = themeValue,
            onClick = onToggleTheme,
            testTag = "settings_row_theme",
            contentDesc = stringResource(R.string.cd_toggle_theme)
        )
        HairlineDivider()

        // Row 5 - phone control
        SettingsRow(
            label = stringResource(R.string.settings_phone_control),
            value = phoneControlValue,
            onClick = onOpenPhoneControl,
            testTag = "settings_row_phone_control"
        )
        HairlineDivider()
    }
}

@Composable
private fun SettingsRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    testTag: String,
    contentDesc: String? = null
) {
    val palette = JarvisThemeAccess.palette
    val semMod = if (contentDesc != null) {
        Modifier.semantics { contentDescription = contentDesc }
    } else {
        Modifier
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 24.dp, vertical = 26.dp)
            .testTag(testTag)
            .then(semMod),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = palette.foreground
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = palette.secondary
        )
    }
}
