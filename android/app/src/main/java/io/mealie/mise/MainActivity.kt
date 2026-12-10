package io.mealie.mise

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import io.mealie.mise.ui.MiseApp
import io.mealie.mise.ui.MiseViewModel
import io.mealie.mise.ui.theme.MiseTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MiseViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val sharedUrl = if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)
        } else {
            null
        }

        setContent {
            val accent by viewModel.accent.collectAsState()
            val darkPref by viewModel.darkModePref.collectAsState()
            val isDark = when (darkPref) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            MiseTheme(darkTheme = isDark, accent = accent) {
                MiseApp(viewModel = viewModel, sharedImportUrl = sharedUrl)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppForeground()
    }
}
