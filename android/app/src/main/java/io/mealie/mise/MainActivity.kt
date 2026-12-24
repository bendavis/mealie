package io.mealie.mise

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import io.mealie.mise.sync.MiseSyncWorker
import io.mealie.mise.ui.MiseApp
import io.mealie.mise.ui.MiseViewModel
import io.mealie.mise.ui.theme.MiseTheme

private val SHARED_URL_RE = Regex("""https?://\S+""")

class MainActivity : ComponentActivity() {
    private val viewModel: MiseViewModel by viewModels()

    private val requestNotifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        MiseSyncWorker.schedulePeriodic(applicationContext)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        // Only on first launch: after a rotation or unfold the activity is recreated with the same intent, which
        // would offer the same import again. Apps like TikTok share "caption + link", so keep only the link.
        val sharedUrl = if (savedInstanceState == null && intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.let { text -> SHARED_URL_RE.find(text)?.value ?: text.trim() }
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
