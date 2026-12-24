package com.example

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.remote.TelegramClientFactory
import com.example.data.repository.BotRepository
import com.example.domain.BotPollingManager
import com.example.service.BotPollingService

/**
 * Shared process-level container so MainActivity, BotViewModel, and BotPollingService
 * operate on the exact same repository and live polling manager instances.
 */
object AppContainer {
  @Volatile private var repositoryInstance: BotRepository? = null
  @Volatile private var pollingManagerInstance: BotPollingManager? = null

  fun repository(context: Context): BotRepository {
    return repositoryInstance
      ?: synchronized(this) {
        repositoryInstance
          ?: run {
            val db = AppDatabase.getInstance(context.applicationContext)
            BotRepository(db.botDao(), TelegramClientFactory.create())
          }.also { repositoryInstance = it }
      }
  }

  fun pollingManager(context: Context): BotPollingManager {
    val appCtx = context.applicationContext
    return pollingManagerInstance
      ?: synchronized(this) {
        pollingManagerInstance
          ?: BotPollingManager(
            repository = repository(appCtx),
            onActiveCountChanged = { count ->
              BotPollingService.syncState(appCtx, count)
            },
          ).also { pollingManagerInstance = it }
      }
  }
}
