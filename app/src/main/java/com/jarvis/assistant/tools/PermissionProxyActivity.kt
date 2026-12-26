package com.jarvis.assistant.tools

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Translucent helper activity allowing tool calls to request runtime permissions cleanly.
 */
class PermissionProxyActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val reqId = intent.getIntExtra(EXTRA_REQUEST_ID, -1)
        val permissions = intent.getStringArrayExtra(EXTRA_PERMISSIONS)
        if (reqId < 0 || permissions.isNullOrEmpty()) {
            finish()
            return
        }
        ActivityCompat.requestPermissions(this, permissions, reqId)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.isNotEmpty() &&
            grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        pending.remove(requestCode)?.complete(granted)
        finish()
    }

    override fun onDestroy() {
        val reqId = intent.getIntExtra(EXTRA_REQUEST_ID, -1)
        pending.remove(reqId)?.complete(false)
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_REQUEST_ID = "req_id"
        private const val EXTRA_PERMISSIONS = "permissions"
        private val nextId = AtomicInteger(100)
        private val pending = ConcurrentHashMap<Int, CompletableFuture<Boolean>>()

        fun ensurePermissions(context: Context, permissions: Array<String>, timeoutMs: Long = 4_500L): Boolean {
            val missing = permissions.filter {
                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
            }
            if (missing.isEmpty()) return true

            val reqId = nextId.incrementAndGet()
            val future = CompletableFuture<Boolean>()
            pending[reqId] = future

            val intent = Intent(context, PermissionProxyActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(EXTRA_REQUEST_ID, reqId)
                putExtra(EXTRA_PERMISSIONS, missing.toTypedArray())
            }
            context.startActivity(intent)

            return try {
                future.get(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
                pending.remove(reqId)
                false
            }
        }
    }
}
