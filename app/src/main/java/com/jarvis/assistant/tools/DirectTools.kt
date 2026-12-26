package com.jarvis.assistant.tools

import android.Manifest
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.view.KeyEvent
import com.google.gson.JsonObject
import com.jarvis.assistant.data.JarvisPreferences

/**
 * Fast, exact Android tools that run without tapping through the screen.
 */
class DirectTools(
    context: Context,
    private val prefs: JarvisPreferences
) {
    private val appContext = context.applicationContext

    fun openApp(appName: String): JsonObject {
        if (BlockedApps.isBlockedPackageOrName(appName)) {
            return err("blocked_app", "Banking, payment, wallet, and password apps are blocked.")
        }
        val pm = appContext.packageManager
        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launchIntent, 0)
        val target = appName.trim().lowercase()

        val match = apps.firstOrNull { ri ->
            val label = ri.loadLabel(pm).toString().lowercase()
            val pkg = ri.activityInfo.packageName.lowercase()
            label == target || pkg == target
        } ?: apps.firstOrNull { ri ->
            val label = ri.loadLabel(pm).toString().lowercase()
            label.contains(target)
        } ?: return err("app_not_found", "Could not find an installed app matching \"$appName\".")

        val pkg = match.activityInfo.packageName
        if (BlockedApps.isBlockedPackageOrName(pkg)) {
            return err("blocked_app", "This app is blocked for safety.")
        }

        val intent = pm.getLaunchIntentForPackage(pkg)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return err("launch_failed", "Could not launch $appName.")
        appContext.startActivity(intent)
        return ok().apply {
            addProperty("app", match.loadLabel(pm).toString())
            addProperty("package", pkg)
        }
    }

    fun openUrl(url: String): JsonObject {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            return err("invalid_url", "Only http and https URLs are allowed.")
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            appContext.startActivity(intent)
            ok().apply { addProperty("url", trimmed) }
        } catch (_: Exception) {
            err("open_url_failed", "No app could open that link.")
        }
    }

    fun mediaControl(action: String): JsonObject {
        val keyCode = when (action.lowercase()) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "toggle" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> return err("invalid_action", "Use play, pause, toggle, next, or previous.")
        }
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return ok().apply { addProperty("action", action.lowercase()) }
    }

    fun setVolume(percent: Int?, direction: String?): JsonObject {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val stream = AudioManager.STREAM_MUSIC
        val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)

        when {
            percent != null -> {
                val target = ((percent.coerceIn(0, 100) / 100f) * max).toInt()
                am.setStreamVolume(stream, target, 0)
            }
            direction.equals("up", true) -> am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, 0)
            direction.equals("down", true) -> am.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, 0)
            direction.equals("mute", true) -> am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
            direction.equals("unmute", true) -> am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
            else -> return err("invalid_volume", "Provide percent (0-100) or direction.")
        }
        val nowPct = (am.getStreamVolume(stream) * 100) / max
        return ok().apply { addProperty("percent", nowPct) }
    }

    fun setFlashlight(on: Boolean): JsonObject {
        val cm = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val torchId = cm.cameraIdList.firstOrNull { id ->
            val chars = cm.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: return err("no_flashlight", "Flashlight is not available on this device.")

        return try {
            cm.setTorchMode(torchId, on)
            ok().apply { addProperty("on", on) }
        } catch (_: Exception) {
            err("flashlight_failed", "Could not change flashlight state.")
        }
    }

    fun setAlarm(hour: Int, minute: Int, label: String?): JsonObject {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            if (!label.isNullOrBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
        }
        return try {
            appContext.startActivity(intent)
            ok().apply {
                addProperty("hour", hour.coerceIn(0, 23))
                addProperty("minute", minute.coerceIn(0, 59))
            }
        } catch (_: Exception) {
            err("alarm_failed", "Could not set alarm.")
        }
    }

    fun setTimer(seconds: Int, label: String?): JsonObject {
        val clamped = seconds.coerceAtLeast(1)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_LENGTH, clamped)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            if (!label.isNullOrBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
        }
        return try {
            appContext.startActivity(intent)
            ok().apply { addProperty("seconds", clamped) }
        } catch (_: Exception) {
            err("timer_failed", "Could not set timer.")
        }
    }

    fun callContact(nameOrNumber: String, userConfirmed: Boolean): JsonObject {
        val query = nameOrNumber.trim()
        if (query.isEmpty()) return err("invalid_contact", "Provide a contact name or number.")

        val digitsOnly = query.filter { it.isDigit() || it == '+' }
        val number: String = if (digitsOnly.length >= 6 && query.none { it.isLetter() }) {
            digitsOnly
        } else {
            val granted = PermissionProxyActivity.ensurePermissions(
                appContext,
                arrayOf(Manifest.permission.READ_CONTACTS)
            )
            if (!granted) return err("permission_denied", "Contacts permission is required.")
            lookupContactNumber(query)
                ?: return err("contact_not_found", "Could not find a phone number for \"$query\".")
        }

        val normalized = number.filter { it.isDigit() || it == '+' }
        if (!prefs.hasCalledNumber(normalized) && !userConfirmed) {
            return err("needs_confirmation", "Confirm with the user before calling $query for the first time.")
        }

        val callGranted = PermissionProxyActivity.ensurePermissions(
            appContext,
            arrayOf(Manifest.permission.CALL_PHONE)
        )
        val action = if (callGranted) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:$normalized")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            appContext.startActivity(intent)
            if (callGranted) prefs.recordCalledNumber(normalized)
            ok().apply { addProperty("placed", callGranted) }
        } catch (_: Exception) {
            err("call_failed", "Could not start the call.")
        }
    }

    private fun lookupContactNumber(name: String): String? {
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%$name%")
        appContext.contentResolver.query(uri, projection, selection, args, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                return cursor.getString(1)
            }
        }
        return null
    }

    private fun ok() = JsonObject().apply { addProperty("ok", true) }
    private fun err(code: String, hint: String) = JsonObject().apply {
        addProperty("ok", false)
        addProperty("error", code)
        addProperty("hint", hint)
    }
}
