package com.jarvis.assistant.ui.orb

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.jarvis.assistant.data.OrbState
import com.jarvis.assistant.ui.theme.JarvisThemeAccess
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure monochrome 3D Fibonacci dot-sphere rendered natively on Compose Canvas.
 * Uses crisp drawCircle dots only: no glow, no blur, no gradients, no colors.
 */
@Composable
fun JarvisOrb(
    state: OrbState,
    audioLevel: Float,
    contentDesc: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val palette = JarvisThemeAccess.palette
    val dotColor = palette.foreground

    val latestState by rememberUpdatedState(state)
    val latestAudio by rememberUpdatedState(audioLevel.coerceIn(0f, 1f))

    val sphere = remember { FibonacciSphere(FibonacciSphere.DEFAULT_POINT_COUNT) }
    val projected = remember {
        Array(FibonacciSphere.DEFAULT_POINT_COUNT) { ProjectedDot(0f, 0f, 0f, 1f) }
    }

    var rotY by remember { mutableFloatStateOf(0f) }
    var rotX by remember { mutableFloatStateOf(0.28f) }
    var smoothAudio by remember { mutableFloatStateOf(0f) }
    var smoothSpread by remember { mutableFloatStateOf(1f) }
    var smoothDotScale by remember { mutableFloatStateOf(1f) }
    var smoothAlpha by remember { mutableFloatStateOf(0.42f) }
    var elapsedSec by remember { mutableFloatStateOf(0f) }
    var frameTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (lastNanos == 0L) 0.016f
                else ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = now
                elapsedSec += dt

                val curState = latestState
                val curAudio = latestAudio

                // Exponential smoothing for responsive yet steady motion
                val audioRate = if (curAudio > smoothAudio) 18f else 9f
                smoothAudio += (curAudio - smoothAudio) * (audioRate * dt).coerceIn(0f, 1f)

                val targetRotSpeedY = when (curState) {
                    OrbState.STANDBY -> 0.14f
                    OrbState.LISTENING -> 0.38f
                    OrbState.THINKING -> 1.65f
                    OrbState.SPEAKING -> 0.52f
                }
                rotY += targetRotSpeedY * dt
                rotX = 0.28f + sin(elapsedSec * 0.35f) * 0.12f

                val breath = sin(elapsedSec * 1.4f) * 0.025f
                val targetSpread = when (curState) {
                    OrbState.STANDBY -> 1.0f + breath
                    OrbState.LISTENING -> 1.0f + smoothAudio * 0.28f
                    OrbState.THINKING -> 0.94f + sin(elapsedSec * 3.0f) * 0.03f
                    OrbState.SPEAKING -> 1.0f + smoothAudio * 0.32f
                }
                val targetDotScale = when (curState) {
                    OrbState.STANDBY -> 0.92f
                    OrbState.LISTENING -> 1.0f + smoothAudio * 0.20f
                    OrbState.THINKING -> 0.72f
                    OrbState.SPEAKING -> 1.0f + smoothAudio * 0.55f
                }
                val targetAlpha = when (curState) {
                    OrbState.STANDBY -> 0.42f
                    OrbState.LISTENING -> 0.92f
                    OrbState.THINKING -> 0.85f
                    OrbState.SPEAKING -> 1.0f
                }

                val damp = (10f * dt).coerceIn(0f, 1f)
                smoothSpread += (targetSpread - smoothSpread) * damp
                smoothDotScale += (targetDotScale - smoothDotScale) * damp
                smoothAlpha += (targetAlpha - smoothAlpha) * damp

                frameTick = now
            }
        }
    }

    val clickableModifier = if (onClick != null) {
        modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick
        )
    } else {
        modifier
    }

    Canvas(
        modifier = clickableModifier
            .testTag("jarvis_orb")
            .semantics { contentDescription = contentDesc }
    ) {
        // Subscribe to animation frame
        @Suppress("UNUSED_EXPRESSION")
        frameTick

        val cx = size.width / 2f
        val cy = size.height / 2f
        val baseRadius = min(size.width, size.height) * 0.32f

        sphere.project(
            rotY = rotY,
            rotX = rotX,
            radialScale = smoothSpread,
            centerX = cx,
            centerY = cy,
            baseRadius = baseRadius,
            out = projected
        )

        val baseDotRadius = (min(size.width, size.height) * 0.0046f).coerceAtLeast(1.2f)

        for (i in projected.indices) {
            val d = projected[i]
            val depth01 = ((d.depth + 1f) * 0.5f).coerceIn(0f, 1f)
            val radius = baseDotRadius * (0.48f + 0.92f * depth01) * smoothDotScale
            val alpha = (0.16f + 0.84f * depth01) * smoothAlpha

            drawCircle(
                color = dotColor.copy(alpha = alpha.coerceIn(0.05f, 1f)),
                radius = radius,
                center = Offset(d.screenX, d.screenY)
            )
        }
    }
}
