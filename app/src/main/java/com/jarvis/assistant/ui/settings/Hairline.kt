package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.R
import com.jarvis.assistant.ui.theme.JarvisThemeAccess

/** Exact 1 px hairline divider matching the active monochrome palette. */
@Composable
fun HairlineDivider(modifier: Modifier = Modifier) {
    val palette = JarvisThemeAccess.palette
    val onePx = with(LocalDensity.current) { 1f.toDp() }
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(onePx)
            .background(palette.divider)
    )
}

/** Plain text top bar for Settings and its sub-views. */
@Composable
fun SettingsHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = JarvisThemeAccess.palette
    val backText = stringResource(R.string.status_back)
    val backCd = stringResource(R.string.cd_back)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = palette.foreground
        )
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onBack
                )
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .testTag("settings_back_button")
                .semantics { contentDescription = backCd },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = backText,
                style = MaterialTheme.typography.labelMedium,
                color = palette.secondary
            )
        }
    }
}

/** Minimal monospace action text button with a guaranteed 48dp touch target. */
@Composable
fun MonoAction(
    label: String,
    onClick: () -> Unit,
    testTag: String,
    enabled: Boolean = true,
    emphasized: Boolean = true,
    modifier: Modifier = Modifier
) {
    val palette = JarvisThemeAccess.palette
    val color = when {
        !enabled -> palette.divider
        emphasized -> palette.foreground
        else -> palette.secondary
    }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 12.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color
        )
    }
}
