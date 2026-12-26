package com.jarvis.assistant

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.service.JarvisForegroundService
import com.jarvis.assistant.ui.home.HomeScreen
import com.jarvis.assistant.ui.settings.BatteryPromptOverlay
import com.jarvis.assistant.ui.settings.SettingsScreen
import com.jarvis.assistant.ui.theme.JarvisTheme

private enum class RootScreen {
    HOME,
    SETTINGS
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val controller = (application as JarvisApp).controller

        setContent {
            val uiState by controller.uiState.collectAsStateWithLifecycle()
            var screen by remember { mutableStateOf(RootScreen.HOME) }

            // Flip system status and navigation bar icon contrast immediately with theme
            LaunchedEffect(uiState.darkTheme) {
                val style = if (uiState.darkTheme) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    )
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { results ->
                val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
                    controller.hasMicPermission()
                if (micGranted && uiState.wakeWordEnabled) {
                    JarvisForegroundService.start(this@MainActivity)
                }
            }

            LaunchedEffect(Unit) {
                val needed = mutableListOf<String>()
                if (!controller.hasMicPermission()) {
                    needed.add(Manifest.permission.RECORD_AUDIO)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    needed.add(Manifest.permission.POST_NOTIFICATIONS)
                }
                if (needed.isNotEmpty()) {
                    permissionLauncher.launch(needed.toTypedArray())
                } else if (uiState.wakeWordEnabled) {
                    JarvisForegroundService.start(this@MainActivity)
                }
            }

            JarvisTheme(darkTheme = uiState.darkTheme) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AnimatedContent(
                        targetState = screen,
                        transitionSpec = {
                            fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                        },
                        label = "root_nav"
                    ) { target ->
                        when (target) {
                            RootScreen.HOME -> HomeScreen(
                                uiState = uiState,
                                onOpenSettings = { screen = RootScreen.SETTINGS },
                                onOrbTap = { controller.onOrbTapped() }
                            )

                            RootScreen.SETTINGS -> SettingsScreen(
                                uiState = uiState,
                                onSaveApiKey = { controller.saveApiKey(it) },
                                onClearApiKey = { controller.clearApiKey() },
                                onTestApiKey = { controller.testApiKey(it) },
                                onSelectVoice = { controller.selectVoice(it) },
                                onPreviewVoice = { controller.previewVoice(it) },
                                onStopPreview = { controller.stopVoicePreview() },
                                onToggleWakeWord = { controller.toggleWakeWord() },
                                onToggleTheme = { controller.toggleTheme() },
                                onRefreshPhoneControl = { controller.refreshPhoneControl() },
                                onBack = { screen = RootScreen.HOME }
                            )
                        }
                    }

                    if (uiState.batteryPromptPending && uiState.hasApiKey && screen == RootScreen.HOME) {
                        BatteryPromptOverlay(
                            onAllow = {
                                controller.markBatteryPromptHandled()
                                requestBatteryExemption()
                            },
                            onDismiss = {
                                controller.markBatteryPromptHandled()
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as JarvisApp).controller.refreshPhoneControl()
    }

    private fun requestBatteryExemption() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
            }
        }
    }
}
