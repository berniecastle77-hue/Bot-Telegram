package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Restarts bots that were active before device reboot when the user enabled auto-start on boot.
 */
class BootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
    val pendingResult = goAsync()
    val appCtx = context.applicationContext
    CoroutineScope(Dispatchers.IO).launch {
      try {
        val repository = AppContainer.repository(appCtx)
        val pollingManager = AppContainer.pollingManager(appCtx)
        val bots = repository.getAutoStartBots()
        bots.forEach { bot ->
          if (bot.encryptedToken.isNotBlank()) {
            pollingManager.startBot(bot.id)
          }
        }
      } catch (_: Exception) {
        // Avoid crashing on strict Android 15+ background boot restrictions.
      } finally {
        pendingResult.finish()
      }
    }
  }
}
