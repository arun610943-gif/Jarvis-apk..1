package com.jarvis.assistant.tools

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.google.gson.JsonObject
import com.jarvis.assistant.service.JarvisAccessibilityService

/**
 * Executes screen inspection, tap, type_text, scroll, press_key, and wait
 * with settling polls and stale_screen / label_mismatch protection.
 */
class ScreenController {

    @Volatile private var lastSnapshot: ScreenSnapshot? = null

    fun inspectScreen(): JsonObject {
        val service = JarvisAccessibilityService.instance
            ?: return errorJson("accessibility_off", "Turn on phone control in Jarvis settings.")

        val snap = service.captureScreen()
        lastSnapshot = snap
        if (BlockedApps.isBlockedPackageOrName(snap.packageName)) {
            return errorJson("blocked_app", "This app is protected for safety.")
        }
        return snapshotToJson(snap, screenChanged = false, ok = true)
    }

    fun tap(number: Int, label: String, mode: String, userConfirmed: Boolean): JsonObject {
        val service = JarvisAccessibilityService.instance
            ?: return errorJson("accessibility_off", "Turn on phone control in Jarvis settings.")

        val previous = lastSnapshot ?: return errorJson("stale_screen", "Call inspect_screen first.")
        if (BlockedApps.isBlockedPackageOrName(previous.packageName)) {
            return errorJson("blocked_app", "This app is protected for safety.")
        }

        val currentCheck = service.captureScreen()
        if (currentCheck.signature != previous.signature) {
            lastSnapshot = currentCheck
            return snapshotToJson(currentCheck, screenChanged = true, ok = false).apply {
                addProperty("error", "stale_screen")
                addProperty("hint", "Screen changed; use the new element list.")
            }
        }

        val element = currentCheck.elements.firstOrNull { it.number == number }
            ?: return errorJson("stale_screen", "Element number not found; look again.")

        if (!element.label.equals(label.trim(), ignoreCase = true)) {
            return errorJson("label_mismatch", "Expected \"${element.label}\" at [$number].")
        }

        if (BlockedApps.isRiskyTapLabel(element.label) && !userConfirmed) {
            return errorJson("needs_confirmation", "Ask the user to confirm before tapping \"${element.label}\".")
        }

        val action = if (mode.equals("long_click", ignoreCase = true)) {
            AccessibilityNodeInfo.ACTION_LONG_CLICK
        } else {
            AccessibilityNodeInfo.ACTION_CLICK
        }
        val target = findClickableNode(element.node, action) ?: element.node
        val performed = target.performAction(action)
        if (!performed) {
            return errorJson("tap_failed", "Element did not accept the tap.")
        }

        val after = waitUntilSettled(service, previous.signature)
        lastSnapshot = after
        return snapshotToJson(after, screenChanged = after.signature != previous.signature, ok = true)
    }

    fun typeText(
        number: Int,
        label: String,
        text: String,
        submit: Boolean,
        clearFirst: Boolean
    ): JsonObject {
        val service = JarvisAccessibilityService.instance
            ?: return errorJson("accessibility_off", "Turn on phone control in Jarvis settings.")

        val previous = lastSnapshot ?: return errorJson("stale_screen", "Call inspect_screen first.")
        if (BlockedApps.isBlockedPackageOrName(previous.packageName)) {
            return errorJson("blocked_app", "This app is protected for safety.")
        }

        val currentCheck = service.captureScreen()
        if (currentCheck.signature != previous.signature) {
            lastSnapshot = currentCheck
            return snapshotToJson(currentCheck, screenChanged = true, ok = false).apply {
                addProperty("error", "stale_screen")
                addProperty("hint", "Screen changed; use the new element list.")
            }
        }

        val element = currentCheck.elements.firstOrNull { it.number == number }
            ?: return errorJson("stale_screen", "Element number not found; look again.")

        if (!element.label.equals(label.trim(), ignoreCase = true)) {
            return errorJson("label_mismatch", "Expected \"${element.label}\" at [$number].")
        }

        if (element.isPassword || BlockedApps.isSensitiveInputLabel(element.label) || BlockedApps.containsCardNumber(text)) {
            return errorJson("blocked_text", "Refusing to type sensitive credentials or card numbers.")
        }

        val node = element.node
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        if (clearFirst) {
            val clearArgs = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, clearArgs)
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val setOk = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!setOk) {
            return errorJson("type_failed", "Input field rejected text entry.")
        }

        if (submit) {
            val imeEnter = AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id
            node.performAction(imeEnter)
        }

        val after = waitUntilSettled(service, previous.signature)
        lastSnapshot = after
        return snapshotToJson(after, screenChanged = after.signature != previous.signature, ok = true)
    }

    fun scroll(direction: String, amount: String): JsonObject {
        val service = JarvisAccessibilityService.instance
            ?: return errorJson("accessibility_off", "Turn on phone control in Jarvis settings.")

        val previous = service.captureScreen()
        if (BlockedApps.isBlockedPackageOrName(previous.packageName)) {
            return errorJson("blocked_app", "This app is protected for safety.")
        }

        val root = service.rootInActiveWindow
            ?: return errorJson("no_screen", "No active window to scroll.")
        val scrollable = findScrollableNode(root)
            ?: return errorJson("not_scrollable", "No scrollable area on this screen.")

        val forward = direction.lowercase() in listOf("down", "right")
        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        val steps = when (amount.lowercase()) {
            "large" -> 2
            else -> 1
        }
        var ok = false
        repeat(steps) {
            if (scrollable.performAction(action)) ok = true
        }
        if (!ok) {
            return errorJson("scroll_failed", "Reached the end of the scrollable list.")
        }

        val after = waitUntilSettled(service, previous.signature)
        lastSnapshot = after
        return snapshotToJson(after, screenChanged = after.signature != previous.signature, ok = true)
    }

    fun pressKey(key: String): JsonObject {
        val service = JarvisAccessibilityService.instance
            ?: return errorJson("accessibility_off", "Turn on phone control in Jarvis settings.")

        val previous = service.captureScreen()
        val globalAction = when (key.lowercase()) {
            "back" -> AccessibilityService.GLOBAL_ACTION_BACK
            "home" -> AccessibilityService.GLOBAL_ACTION_HOME
            "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
            "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            else -> return errorJson("invalid_key", "Use back, home, recents, or notifications.")
        }
        val performed = service.performGlobalAction(globalAction)
        if (!performed) {
            return errorJson("key_failed", "Could not perform $key.")
        }

        val after = waitUntilSettled(service, previous.signature)
        lastSnapshot = after
        return snapshotToJson(after, screenChanged = after.signature != previous.signature, ok = true)
    }

    fun waitMs(ms: Long): JsonObject {
        val clamped = ms.coerceIn(100L, 3_000L)
        Thread.sleep(clamped)
        return inspectScreen()
    }

    private fun waitUntilSettled(service: JarvisAccessibilityService, beforeSig: String): ScreenSnapshot {
        Thread.sleep(300L)
        val deadline = System.currentTimeMillis() + 1_500L
        var lastSig = ""
        var stableSince = 0L
        var latest = service.captureScreen()

        while (System.currentTimeMillis() < deadline) {
            val now = System.currentTimeMillis()
            if (latest.signature == lastSig && !latest.isLoading) {
                if (stableSince == 0L) stableSince = now
                if (now - stableSince >= 250L) {
                    return latest
                }
            } else {
                lastSig = latest.signature
                stableSince = 0L
            }
            Thread.sleep(100L)
            latest = service.captureScreen()
        }
        return latest.copy(isLoading = latest.isLoading || latest.signature == beforeSig && lastSig.isEmpty())
    }

    private fun findClickableNode(start: AccessibilityNodeInfo, actionId: Int): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo? = start
        var depth = 0
        while (cur != null && depth < 5) {
            if (actionId == AccessibilityNodeInfo.ACTION_CLICK && cur.isClickable) return cur
            if (actionId == AccessibilityNodeInfo.ACTION_LONG_CLICK && cur.isLongClickable) return cur
            cur = cur.parent
            depth++
        }
        return null
    }

    private fun findScrollableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (root.isScrollable && root.isVisibleToUser) return root
        for (i in 0 until root.childCount) {
            val found = root.getChild(i)?.let { findScrollableNode(it) }
            if (found != null) return found
        }
        return null
    }

    private fun snapshotToJson(snap: ScreenSnapshot, screenChanged: Boolean, ok: Boolean): JsonObject =
        JsonObject().apply {
            addProperty("ok", ok)
            addProperty("screen_changed", screenChanged)
            addProperty("app", snap.appName)
            addProperty("package", snap.packageName)
            addProperty("title", snap.title)
            addProperty("keyboard_open", snap.keyboardOpen)
            addProperty("loading", snap.isLoading)
            addProperty("elements", snap.formattedText)
        }

    private fun errorJson(code: String, hint: String): JsonObject = JsonObject().apply {
        addProperty("ok", false)
        addProperty("error", code)
        addProperty("hint", hint)
    }
}
