package com.jarvis.assistant.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.jarvis.assistant.tools.ScreenInspector
import com.jarvis.assistant.tools.ScreenSnapshot
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * AccessibilityService providing screen snapshots on a dedicated HandlerThread.
 */
class JarvisAccessibilityService : AccessibilityService() {

    private lateinit var workerThread: HandlerThread
    private lateinit var workerHandler: Handler

    override fun onServiceConnected() {
        super.onServiceConnected()
        workerThread = HandlerThread("jarvis-a11y").apply { start() }
        workerHandler = Handler(workerThread.looper)
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Snapshots are pulled on demand by ToolDispatcher / ScreenController.
    }

    override fun onInterrupt() {
        // No continuous speech feedback to interrupt.
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        if (::workerThread.isInitialized) {
            workerThread.quitSafely()
        }
        super.onDestroy()
    }

    /** Captures the active screen snapshot on the service's dedicated HandlerThread. */
    fun captureScreen(): ScreenSnapshot {
        val runCapture = {
            val metrics = resources.displayMetrics
            val kbOpen = isInputMethodVisible()
            ScreenInspector.capture(
                root = rootInActiveWindow,
                appNameResolver = { pkg -> resolveAppLabel(pkg) },
                screenWidth = metrics.widthPixels,
                screenHeight = metrics.heightPixels,
                keyboardOpen = kbOpen
            )
        }

        if (!::workerHandler.isInitialized || Thread.currentThread() === workerThread) {
            return runCapture()
        }

        val future = CompletableFuture<ScreenSnapshot>()
        workerHandler.post {
            try {
                future.complete(runCapture())
            } catch (e: Exception) {
                future.completeExceptionally(e)
            }
        }
        return try {
            future.get(1_200L, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
            runCapture()
        }
    }

    private fun isInputMethodVisible(): Boolean {
        return try {
            windows.any { win ->
                if (win.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                    val r = Rect()
                    win.getBoundsInScreen(r)
                    r.height() > 0
                } else {
                    false
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun resolveAppLabel(packageName: String): String {
        if (packageName.isBlank()) return ""
        return try {
            val ai = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(ai).toString()
        } catch (_: Exception) {
            packageName
        }
    }

    companion object {
        @Volatile var instance: JarvisAccessibilityService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            val expected = ComponentName(context, JarvisAccessibilityService::class.java)
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            return enabledServices.split(':').any { entry ->
                ComponentName.unflattenFromString(entry) == expected
            }
        }
    }
}
