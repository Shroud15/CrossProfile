package com.shroud.crossprofile

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.shroud.crossprofile.core.preferences.UserPreferences
import com.shroud.crossprofile.ui.navigation.CrossProfileNavHost
import com.shroud.crossprofile.ui.navigation.Routes
import com.shroud.crossprofile.ui.theme.CrossProfileTheme

class MainActivity : ComponentActivity() {

    private val pendingNavRoute = mutableStateOf<String?>(null)

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Result handled gracefully by system settings if denied */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        maybeRequestNotificationPermission()
        handleIncomingIntent(intent)

        val app = application as CrossProfileApp
        setContent {
            val prefs by app.preferences.preferencesFlow.collectAsState(initial = UserPreferences())
            val pendingRoute by pendingNavRoute

            CrossProfileTheme(
                themeMode = prefs.themeMode,
                useDynamicColor = prefs.useDynamicColor
            ) {
                CrossProfileNavHost(
                    app = app,
                    prefs = prefs,
                    pendingNavigationRoute = pendingRoute,
                    onPendingNavigationConsumed = { pendingNavRoute.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val target = intent?.getStringExtra(EXTRA_NAVIGATE_TO)
        if (!target.isNullOrBlank()) {
            pendingNavRoute.value = target
            intent.removeExtra(EXTRA_NAVIGATE_TO)
        }
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    companion object {
        const val EXTRA_NAVIGATE_TO = "extra_navigate_to"
        const val ROUTE_PROCESSING = Routes.PROCESSING
    }
}
