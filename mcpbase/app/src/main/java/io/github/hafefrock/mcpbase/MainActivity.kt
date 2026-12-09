package io.github.hafefrock.mcpbase

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.hafefrock.mcpbase.ui.McpBaseApp
import io.github.hafefrock.mcpbase.ui.theme.McpBaseTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      McpBaseTheme {
        McpBaseApp()
      }
    }
  }
}
