package com.example.service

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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.AppContainer
import com.example.MainActivity
import com.example.R

/**
 * Foreground service (dataSync) keeping live Telegram bot long-polling active
 * when the user minimizes the app or switches tasks.
 */
class BotPollingService : Service() {

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP_ALL -> {
        AppContainer.pollingManager(applicationContext).stopAll()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        return START_NOT_STICKY
      }
      else -> {
        ensureNotificationChannel()
        val count =
          intent?.getIntExtra(EXTRA_ACTIVE_COUNT, -1)?.takeIf { it >= 0 }
            ?: AppContainer.pollingManager(applicationContext).activeBotIds.value.size
        if (count <= 0) {
          ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
          stopSelf()
          return START_NOT_STICKY
        }
        val notification = buildNotification(count)
        val serviceType =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
          } else {
            0
          }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
        return START_STICKY
      }
    }
  }

  private fun buildNotification(activeCount: Int): Notification {
    val openIntent =
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val openPending =
      PendingIntent.getActivity(
        this,
        REQUEST_OPEN_APP,
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val stopIntent =
      Intent(this, BotPollingService::class.java).apply {
        action = ACTION_STOP_ALL
      }
    val stopPending =
      PendingIntent.getService(
        this,
        REQUEST_STOP_ALL,
        stopIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val title =
      if (activeCount == 1) "TeleForge · 1 bot en vivo"
      else "TeleForge · $activeCount bots en vivo"

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_teleforge)
      .setContentTitle(title)
      .setContentText("Escuchando mensajes y moderando grupos en segundo plano.")
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .setContentIntent(openPending)
      .addAction(0, "Detener todos", stopPending)
      .build()
  }

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java) ?: return
      if (manager.getNotificationChannel(CHANNEL_ID) == null) {
        val channel =
          NotificationChannel(
            CHANNEL_ID,
            "Bots activos",
            NotificationManager.IMPORTANCE_LOW,
          ).apply {
            description = "Mantiene activos los bots de Telegram en segundo plano."
            setShowBadge(false)
          }
        manager.createNotificationChannel(channel)
      }
    }
  }

  companion object {
    const val ACTION_START = "com.example.action.START_POLLING_SERVICE"
    const val ACTION_STOP_ALL = "com.example.action.STOP_ALL_BOTS"
    private const val EXTRA_ACTIVE_COUNT = "extra_active_count"
    private const val CHANNEL_ID = "teleforge_polling"
    private const val NOTIFICATION_ID = 4201
    private const val REQUEST_OPEN_APP = 100
    private const val REQUEST_STOP_ALL = 101

    fun syncState(context: Context, activeCount: Int) {
      val appCtx = context.applicationContext
      if (activeCount > 0) {
        val intent =
          Intent(appCtx, BotPollingService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_ACTIVE_COUNT, activeCount)
          }
        try {
          ContextCompat.startForegroundService(appCtx, intent)
        } catch (_: Exception) {
          // On Android 12+ if started from background restricted state, polling still runs in-process.
        }
      } else {
        appCtx.stopService(Intent(appCtx, BotPollingService::class.java))
      }
    }
  }
}
