package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.R
import com.jarvis.assistant.ui.theme.JarvisThemeAccess

/** One-time monochrome battery optimization exemption prompt. */
@Composable
fun BatteryPromptOverlay(
    onAllow: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = JarvisThemeAccess.palette
    val onePx = with(LocalDensity.current) { 1f.toDp() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background.copy(alpha = 0.88f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .background(palette.background)
                .border(onePx, palette.divider)
                .padding(24.dp)
        ) {
            Text(
                text = stringResource(R.string.battery_prompt_title),
                style = MaterialTheme.typography.labelMedium,
                color = palette.foreground
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.battery_prompt_body),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.secondary
            )
            Spacer(modifier = Modifier.height(24.dp))
            HairlineDivider()
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MonoAction(
                    label = stringResource(R.string.action_not_now),
                    emphasized = false,
                    onClick = onDismiss,
                    testTag = "battery_prompt_dismiss"
                )
                MonoAction(
                    label = stringResource(R.string.action_allow),
                    onClick = onAllow,
                    testTag = "battery_prompt_allow"
                )
            }
        }
    }
}
