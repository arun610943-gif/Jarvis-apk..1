package com.jarvis.assistant.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.R
import com.jarvis.assistant.ui.theme.JarvisThemeAccess
import kotlinx.coroutines.launch

/**
 * Monochrome API key editor with paste, clear, save, cancel, and live WebSocket test.
 */
@Composable
fun ApiKeyView(
    initialMaskedKey: String,
    hasExistingKey: Boolean,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
    onTestKey: suspend (String?) -> Boolean,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onCancel)

    val palette = JarvisThemeAccess.palette
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val onePx = with(LocalDensity.current) { 1f.toDp() }

    var input by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Boolean?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        SettingsHeader(
            title = stringResource(R.string.settings_api_key),
            onBack = onCancel
        )
        HairlineDivider()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 24.dp, vertical = 32.dp)
        ) {
            if (hasExistingKey && input.isEmpty()) {
                Text(
                    text = initialMaskedKey,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.secondary
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(width = onePx, color = palette.divider)
                    .padding(horizontal = 16.dp, vertical = 18.dp)
            ) {
                if (input.isEmpty()) {
                    Text(
                        text = stringResource(R.string.api_key_placeholder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.secondary
                    )
                }
                BasicTextField(
                    value = input,
                    onValueChange = {
                        input = it.trim()
                        testResult = null
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.foreground),
                    cursorBrush = SolidColor(palette.foreground),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("api_key_input")
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.api_key_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.secondary
            )

            Spacer(modifier = Modifier.height(28.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MonoAction(
                    label = stringResource(R.string.action_paste),
                    onClick = {
                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                        if (pasted.isNotEmpty()) {
                            input = pasted
                            testResult = null
                        }
                    },
                    testTag = "api_key_paste_button",
                    emphasized = false
                )
                MonoAction(
                    label = stringResource(R.string.action_clear),
                    onClick = {
                        input = ""
                        testResult = null
                        onClear()
                    },
                    testTag = "api_key_clear_button",
                    emphasized = false
                )
                Spacer(modifier = Modifier.weight(1f))
                MonoAction(
                    label = if (testing) stringResource(R.string.action_testing)
                    else stringResource(R.string.action_test),
                    enabled = !testing && (input.isNotEmpty() || hasExistingKey),
                    onClick = {
                        testing = true
                        testResult = null
                        val candidate = input.ifEmpty { null }
                        scope.launch {
                            val ok = onTestKey(candidate)
                            testResult = ok
                            testing = false
                        }
                    },
                    testTag = "api_key_test_button"
                )
            }

            if (testResult != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = if (testResult == true) stringResource(R.string.test_ok)
                    else stringResource(R.string.test_failed),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (testResult == true) palette.foreground else palette.secondary,
                    modifier = Modifier.testTag("api_key_test_result")
                )
            }

            Spacer(modifier = Modifier.height(32.dp))
            HairlineDivider()
            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MonoAction(
                    label = stringResource(R.string.action_cancel),
                    onClick = onCancel,
                    testTag = "api_key_cancel_button",
                    emphasized = false
                )
                Spacer(modifier = Modifier.weight(1f))
                MonoAction(
                    label = stringResource(R.string.action_save),
                    enabled = input.isNotEmpty(),
                    onClick = {
                        onSave(input)
                        onCancel()
                    },
                    testTag = "api_key_save_button"
                )
            }
        }
    }
}
