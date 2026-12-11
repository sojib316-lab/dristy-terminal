package com.example.ssh.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

class SshSessionForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "dristy_ssh_sessions"
        private const val NOTIFICATION_ID = 4042
        private const val EXTRA_SESSION_COUNT = "session_count"
        private const val ACTION_STOP = "com.example.ssh.STOP_SERVICE"

        fun updateOrStart(context: Context, activeCount: Int) {
            val intent = Intent(context, SshSessionForegroundService::class.java).apply {
                putExtra(EXTRA_SESSION_COUNT, activeCount)
            }
            if (activeCount > 0) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } else {
                context.stopService(intent)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val count = intent?.getIntExtra(EXTRA_SESSION_COUNT, 1) ?: 1
        startForeground(NOTIFICATION_ID, buildNotification(count))
        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Active SSH Sessions",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps active Dristy Terminal SSH & SFTP sessions alive"
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(activeCount: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Dristy Terminal Active")
            .setContentText("$activeCount active SSH session${if (activeCount == 1) "" else "s"}")
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }
}
