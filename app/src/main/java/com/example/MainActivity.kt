package com.example

import android.content.ComponentCallbacks2
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.PersonalAiApp
import com.example.ui.theme.PersonalAiTheme
import com.example.ui.viewmodel.PersonalAiViewModel

class MainActivity : ComponentActivity() {
  private val viewModel: PersonalAiViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val settings by viewModel.settings.collectAsStateWithLifecycle()
      PersonalAiTheme(themeMode = settings.themeMode) {
        PersonalAiApp(viewModel = viewModel)
      }
    }
  }

  override fun onStart() {
    super.onStart()
    viewModel.setAppInForeground(true)
  }

  override fun onStop() {
    viewModel.setAppInForeground(false)
    super.onStop()
  }

  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    @Suppress("DEPRECATION")
    val isSevereMemoryPressure =
      level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
        level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
        level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE
    if (isSevereMemoryPressure) {
      viewModel.onLowMemoryTrim()
    }
  }
}
