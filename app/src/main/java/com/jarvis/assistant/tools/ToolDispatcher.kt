package com.jarvis.assistant.tools

import android.content.Context
import com.google.gson.JsonObject
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.data.JarvisVoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** In-memory audit record (never stores typed text or API keys). */
data class ToolLogEntry(
    val timestampMs: Long,
    val tool: String,
    val ok: Boolean
)

/**
 * Dispatches all 16 tools with enforced 25-step budget, 3-repeat stuck detector,
 * 5-second timeout, cancel flag, and 50-entry in-memory audit log.
 */
class ToolDispatcher(
    context: Context,
    private val prefs: JarvisPreferences,
    private val onVoiceChanged: (JarvisVoice) -> Unit,
    private val onTaskStateChanged: (Boolean) -> Unit
) {
    private val directTools = DirectTools(context, prefs)
    private val screenController = ScreenController()

    private val cancelled = AtomicBoolean(false)
    private val stepCount = AtomicInteger(0)
    private val recentSignatures = ArrayDeque<String>()
    private val logBuffer = ArrayDeque<ToolLogEntry>()

    fun resetTaskBudget() {
        cancelled.set(false)
        stepCount.set(0)
        synchronized(recentSignatures) { recentSignatures.clear() }
        onTaskStateChanged(false)
    }

    fun cancelActiveTask() {
        cancelled.set(true)
        onTaskStateChanged(false)
    }

    fun getRecentLog(): List<ToolLogEntry> = synchronized(logBuffer) { logBuffer.toList() }

    suspend fun dispatch(name: String, args: JsonObject): JsonObject {
        if (cancelled.get()) {
            return err("cancelled", "Task stopped by user.")
        }

        if (name == "task_done") {
            resetTaskBudget()
            recordLog(name, true)
            return JsonObject().apply {
                addProperty("ok", true)
                addProperty("summary", args.get("summary")?.asString.orEmpty())
            }
        }

        if (name == "set_voice") {
            val requested = args.get("name")?.asString
            val voice = JarvisVoice.fromName(requested)
            return if (voice == null) {
                recordLog(name, false)
                err("invalid_voice", "Valid voices: ${JarvisVoice.entries.joinToString { it.voiceName }}")
            } else {
                prefs.setVoice(voice)
                onVoiceChanged(voice)
                recordLog(name, true)
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("voice", voice.voiceName)
                }
            }
        }

        // Enforce 25-step budget
        val step = stepCount.incrementAndGet()
        if (step > MAX_STEPS) {
            onTaskStateChanged(false)
            recordLog(name, false)
            return err("step_limit", "Reached the 25-step safety limit. Tell the user where you stopped.")
        }

        // Enforce 3-repeat stuck detector (ignore typed text content)
        val callSig = buildCallSignature(name, args)
        val isStuck = synchronized(recentSignatures) {
            recentSignatures.addLast(callSig)
            while (recentSignatures.size > 3) recentSignatures.removeFirst()
            recentSignatures.size == 3 && recentSignatures.all { it == callSig }
        }
        if (isStuck) {
            recordLog(name, false)
            return err("stuck", "Repeated the same action three times. Try a different approach or ask the user.")
        }

        if (name in SCREEN_TOOLS) {
            onTaskStateChanged(true)
        }

        val result = withTimeoutOrNull(TOOL_TIMEOUT_MS) {
            withContext(Dispatchers.IO) {
                executeInternal(name, args)
            }
        } ?: err("timeout", "Tool timed out after 5 seconds.")

        val ok = result.get("ok")?.asBoolean == true
        recordLog(name, ok)
        return result
    }

    private fun executeInternal(name: String, args: JsonObject): JsonObject = when (name) {
        "inspect_screen" -> screenController.inspectScreen()
        "tap" -> screenController.tap(
            number = args.get("number")?.asInt ?: -1,
            label = args.get("label")?.asString.orEmpty(),
            mode = args.get("mode")?.asString ?: "click",
            userConfirmed = args.get("user_confirmed")?.asBoolean ?: false
        )
        "type_text" -> screenController.typeText(
            number = args.get("number")?.asInt ?: -1,
            label = args.get("label")?.asString.orEmpty(),
            text = args.get("text")?.asString.orEmpty(),
            submit = args.get("submit")?.asBoolean ?: false,
            clearFirst = args.get("clear_first")?.asBoolean ?: false
        )
        "scroll" -> screenController.scroll(
            direction = args.get("direction")?.asString ?: "down",
            amount = args.get("amount")?.asString ?: "medium"
        )
        "press_key" -> screenController.pressKey(args.get("key")?.asString.orEmpty())
        "wait" -> screenController.waitMs(args.get("ms")?.asLong ?: 600L)
        "open_app" -> directTools.openApp(args.get("app_name")?.asString.orEmpty())
        "open_url" -> directTools.openUrl(args.get("url")?.asString.orEmpty())
        "media_control" -> directTools.mediaControl(args.get("action")?.asString.orEmpty())
        "set_volume" -> directTools.setVolume(
            percent = if (args.has("percent")) args.get("percent")?.asInt else null,
            direction = args.get("direction")?.asString
        )
        "set_flashlight" -> directTools.setFlashlight(args.get("on")?.asBoolean ?: false)
        "set_alarm" -> directTools.setAlarm(
            hour = args.get("hour")?.asInt ?: 7,
            minute = args.get("minute")?.asInt ?: 0,
            label = args.get("label")?.asString
        )
        "set_timer" -> directTools.setTimer(
            seconds = args.get("seconds")?.asInt ?: 60,
            label = args.get("label")?.asString
        )
        "call_contact" -> directTools.callContact(
            nameOrNumber = args.get("name")?.asString.orEmpty(),
            userConfirmed = args.get("user_confirmed")?.asBoolean ?: false
        )
        else -> err("unknown_tool", "Tool \"$name\" is not available.")
    }

    private fun buildCallSignature(name: String, args: JsonObject): String {
        val label = args.get("label")?.asString.orEmpty()
        val num = args.get("number")?.asString.orEmpty()
        val dir = args.get("direction")?.asString.orEmpty()
        val key = args.get("key")?.asString.orEmpty()
        return "$name|$num|$label|$dir|$key"
    }

    private fun recordLog(tool: String, ok: Boolean) {
        synchronized(logBuffer) {
            logBuffer.addLast(ToolLogEntry(System.currentTimeMillis(), tool, ok))
            while (logBuffer.size > MAX_LOG_ENTRIES) {
                logBuffer.removeFirst()
            }
        }
    }

    private fun err(code: String, hint: String) = JsonObject().apply {
        addProperty("ok", false)
        addProperty("error", code)
        addProperty("hint", hint)
    }

    companion object {
        private const val MAX_STEPS = 25
        private const val TOOL_TIMEOUT_MS = 5_000L
        private const val MAX_LOG_ENTRIES = 50
        private val SCREEN_TOOLS = setOf("inspect_screen", "tap", "type_text", "scroll", "press_key")
    }
}
