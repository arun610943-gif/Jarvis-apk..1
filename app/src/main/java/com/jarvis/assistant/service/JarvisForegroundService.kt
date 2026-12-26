package com.jarvis.assistant.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.JarvisApp
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R

/**
 * Microphone foreground service holding PARTIAL_WAKE_LOCK so offline wake word
 * stays reliable when the screen is off. Shows a Stop action while phone tasks run.
 */
class JarvisForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        acquireWakeLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val controller = (application as JarvisApp).controller

        when (intent?.action) {
            ACTION_STOP_TASK -> {
                controller.stopActiveTaskOrSession()
                updateNotification(taskRunning = false)
                return START_STICKY
            }
            ACTION_UPDATE_TASK -> {
                val running = intent.getBooleanExtra(EXTRA_TASK_RUNNING, false)
                updateNotification(taskRunning = running)
                return START_STICKY
            }
            ACTION_STOP_SERVICE -> {
                controller.stopWakeWord()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val notification = buildNotification(taskRunning = controller.uiState.value.isTaskRunning)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }

        controller.ensureWakeWordIfReady()
        return START_STICKY
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jarvis:wakeword").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun updateNotification(taskRunning: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(taskRunning))
    }

    private fun buildNotification(taskRunning: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(
                if (taskRunning) getString(R.string.notification_task_text)
                else getString(R.string.notification_standby_text)
            )
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (taskRunning) {
            val stopIntent = PendingIntent.getService(
                this,
                1,
                Intent(this, JarvisForegroundService::class.java).apply {
                    action = ACTION_STOP_TASK
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(0, getString(R.string.notification_action_stop), stopIntent)
        }

        return builder.build()
    }

    companion object {
        private const val CHANNEL_ID = "jarvis_listen"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_STOP_TASK = "com.jarvis.assistant.ACTION_STOP_TASK"
        private const val ACTION_UPDATE_TASK = "com.jarvis.assistant.ACTION_UPDATE_TASK"
        private const val ACTION_STOP_SERVICE = "com.jarvis.assistant.ACTION_STOP_SERVICE"
        private const val EXTRA_TASK_RUNNING = "task_running"

        fun start(context: Context) {
            val intent = Intent(context, JarvisForegroundService::class.java)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
            }
        }

        fun updateTaskState(context: Context, running: Boolean) {
            val intent = Intent(context, JarvisForegroundService::class.java).apply {
                action = ACTION_UPDATE_TASK
                putExtra(EXTRA_TASK_RUNNING, running)
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, JarvisForegroundService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }
}
