package com.example

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.ui.MainScreen
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import com.example.ui.MainViewModel
import com.example.ui.theme.NetraTheme

open class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        // Legacy update intents are inert; updates are handled only by Netra Ecosystem.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        try { Brand.applyLauncherName(this) } catch (_: Throwable) { }
        super.onCreate(savedInstanceState)
        if (com.example.geo.GeoGuard.isBlocked(this)) {
            val pad = (24 * resources.displayMetrics.density).toInt()
            val box = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER
                setPadding(pad, pad, pad, pad)
            }
            box.addView(android.widget.TextView(this).apply {
                text = "This app is not available in your region."
                textSize = 20f
                gravity = android.view.Gravity.CENTER
            })
            box.addView(android.widget.Button(this).apply {
                text = "Close"
                setOnClickListener { finishAffinity() }
            })
            setContentView(box)
            return
        }
        com.example.festival.JayMataDi.greetIfDue(this)
        // Best-effort retirement of legacy updater state must never prevent launch.
        val cleanupContext = applicationContext
        Thread {
            try {
                com.example.update.AutomaticUpdateNotice.start(cleanupContext)
                // Launch-time metadata check; self-throttled to one network attempt per 6 hours.
                com.example.update.AutomaticUpdateNotice.check(cleanupContext)
            }
            catch (_: Exception) { /* No updater can run even if old cache cleanup fails. */ }
        }.start()
        // Anonymous daily usage count (+1 on a public counter, nothing else). The user can turn it off in Settings.
        // Automatic crash reports: a crash saved last time is sent now, in the background. No personal data.
        com.example.stats.CrashReporter.install(this)
        val usageCtx = applicationContext
        Thread { com.example.stats.UsagePing.pingIfDue(usageCtx) }.start()
        com.example.data.engine.QuakeWatchWorker.schedule(applicationContext)
        com.example.data.engine.SachetWatchWorker.schedule(applicationContext)
        enableEdgeToEdge()
        com.example.util.LoggingManager.init(applicationContext)

        // The screen is kept on only when the user explicitly enabled it in Settings (default off).
        com.example.monitoring.KeepScreenOnPreference.apply(this)

        // Start Foreground Service to keep app running in the background if permission is already granted
        val hasLocationPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        if (hasLocationPermission && com.example.monitoring.MonitoringPreference.isEnabled(this)) {
            com.example.data.engine.SafetyCheckTrigger.onPermissionGranted(applicationContext)
            val serviceIntent = Intent(this, NetraForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        }

        setContent {
            NetraTheme {
                com.example.update.AppUpdatePrompt()
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val onboardingDone = remember { com.example.onboarding.OnboardingStore.isOnboardingComplete(this@MainActivity) }
                    var isCompleted by remember { mutableStateOf(onboardingDone) }
                    
                    if (!isCompleted) {
                        com.example.onboarding.OnboardingScreen(
                            onOnboardingCompleted = {
                                isCompleted = true
                                recreate()
                            }
                        )
                    } else {
                        androidx.compose.foundation.layout.Column {
                            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) {
                                MainScreen(viewModel = viewModel)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()

        viewModel.securityEngine.scanDevice()
    }
}
