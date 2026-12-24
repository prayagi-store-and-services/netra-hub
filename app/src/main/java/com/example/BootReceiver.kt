package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!com.example.monitoring.MonitoringPreference.isEnabled(context)) return
        if (!com.example.onboarding.OnboardingStore.isOnboardingComplete(context)) return
        if (!com.example.onboarding.OnboardingStore.hasLocationPermission(context)) return
        val action = intent.action
        Log.d("BootReceiver", "Received broadcast action: $action")
        
        if (action == Intent.ACTION_BOOT_COMPLETED || 
            action == "android.intent.action.QUICKBOOT_POWERON" || 
            action == "com.htc.intent.action.QUICKBOOT_POWERON") {
            
            try {
                val startIntent = Intent(context, NetraForegroundService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(startIntent)
                } else {
                    context.startService(startIntent)
                }
                Log.d("BootReceiver", "Successfully started NetraForegroundService after boot/poweron.")
            } catch (e: Exception) {
                Log.e("BootReceiver", "Failed to auto-launch MainActivity", e)
            }
        }
    }
}
