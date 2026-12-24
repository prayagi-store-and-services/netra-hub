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
import com.example.ui.MainViewModel
import com.example.ui.theme.NetraTheme

open class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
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
        
        val startupDecision = com.example.onboarding.OnboardingStore.evaluateStartupDecision(this)

        // Intentionally runs before onboarding: local-only uncaught crash file capture (no network, no PII).
        if (startupDecision.allowCrashReporter) {
            com.example.stats.CrashReporter.install(this)
        }

        // Intentionally runs before onboarding: metadata-only update check (throttled 6h, no location/PII).
        if (startupDecision.allowUpdateNotice) {
            val cleanupContext = applicationContext
            Thread {
                try {
                    com.example.update.AutomaticUpdateNotice.start(cleanupContext)
                    com.example.update.AutomaticUpdateNotice.check(cleanupContext)
                } catch (_: Exception) { }
            }.start()
        }

        // Deferred until onboarding gate is passed so no telemetry ping fires during initial setup.
        if (startupDecision.allowUsagePing) {
            val usageCtx = applicationContext
            Thread { com.example.stats.UsagePing.pingIfDue(usageCtx) }.start()
        }

        // Location-dependent alert workers are scheduled only after the gate passes and location/area is ready.
        if (startupDecision.allowLocationWorkers) {
            com.example.data.engine.QuakeWatchWorker.schedule(applicationContext)
            com.example.data.engine.SachetWatchWorker.schedule(applicationContext)
        }

        enableEdgeToEdge()
        com.example.util.LoggingManager.init(applicationContext)

        com.example.monitoring.KeepScreenOnPreference.apply(this)

        // Safety monitoring foreground service and immediate safety-check trigger require completed onboarding.
        if (startupDecision.allowMonitoringService) {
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
                    // Owner rule (Q136 = 1): the gate follows permission state, not "first launch".
                    // Fresh install -> setup. Existing install with all permissions -> straight in.
                    var showOnboarding by remember { mutableStateOf(startupDecision.showOnboarding) }
                    var showReminder by remember { mutableStateOf(startupDecision.showReminder) }

                    if (showOnboarding) {
                        com.example.onboarding.OnboardingScreen(
                            onOnboardingCompleted = {
                                showOnboarding = false
                                recreate()
                            }
                        )
                    } else {
                        androidx.compose.foundation.layout.Column {
                            if (showReminder) {
                                com.example.onboarding.SetupReminderCard(
                                    onOpenSetup = { showOnboarding = true },
                                    onDismiss = { showReminder = false }
                                )
                            }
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
        if (com.example.onboarding.OnboardingStore.isOnboardingComplete(this)) {
            viewModel.securityEngine.scanDevice()
        }
    }
}
