package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppDatabase
import com.example.data.remote.TelegramClientFactory
import com.example.data.repository.BotRepository
import com.example.domain.BotPollingManager
import com.example.ui.BotViewModel
import com.example.ui.TeleForgeApp
import com.example.ui.theme.TeleForgeTheme

class MainActivity : ComponentActivity() {
  private lateinit var viewModel: BotViewModel

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val database = AppDatabase.getInstance(applicationContext)
    val apiService = TelegramClientFactory.create()
    val repository = BotRepository(database.botDao(), apiService)
    val pollingManager = BotPollingManager(repository)
    viewModel =
      ViewModelProvider(this, BotViewModel.Factory(repository, pollingManager))[
        BotViewModel::class.java
      ]

    setContent {
      val darkTheme by viewModel.darkTheme.collectAsStateWithLifecycle()
      TeleForgeTheme(darkTheme = darkTheme) {
        TeleForgeApp(viewModel = viewModel, darkTheme = darkTheme)
      }
    }
  }
}
