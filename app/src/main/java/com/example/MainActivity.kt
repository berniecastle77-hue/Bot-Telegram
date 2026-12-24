package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.BotViewModel
import com.example.ui.TeleForgeApp
import com.example.ui.theme.TeleForgeTheme

class MainActivity : ComponentActivity() {
  private lateinit var viewModel: BotViewModel

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val repository = AppContainer.repository(applicationContext)
    val pollingManager = AppContainer.pollingManager(applicationContext)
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
