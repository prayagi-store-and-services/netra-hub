package com.example.onboarding

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.sos.SosStore

enum class ProtectionReadinessState(val title: String, val description: String, val isReady: Boolean) {
    NOT_CONFIGURED("Not Configured", "Emergency profile and contacts have not been set up.", false),
    CONTACTS_INCOMPLETE("Contacts Incomplete", "Fewer than 3 emergency contacts configured (minimum 3 required).", false),
    SMS_PERMISSION_MISSING("SMS Permission Missing", "Required permission to send emergency SMS is not granted.", false),
    LOCATION_PERMISSION_LIMITED("Location Permission Limited", "Precise location access is required to include GPS coordinates in SOS.", false),
    NOTIFICATIONS_DISABLED("Notifications Disabled", "System alerts and warning notifications are disabled.", true), // warning but functional
    READY("Ready", "All emergency systems, permissions and contacts are fully configured.", true),
    LIMITED_PROTECTION("Limited Protection", "Some secondary features or notifications are restricted.", true)
}

object ReadinessEngine {
    fun evaluate(context: Context): ProtectionReadinessState {
        val contacts = SosStore.contacts(context)
        val hasCompletedOnboarding = OnboardingStore.isOnboardingComplete(context)

        if (!hasCompletedOnboarding && contacts.isEmpty()) {
            return ProtectionReadinessState.NOT_CONFIGURED
        }

        if (contacts.size < 3) {
            return ProtectionReadinessState.CONTACTS_INCOMPLETE
        }

        val hasSmsPermission = context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        if (!hasSmsPermission) {
            return ProtectionReadinessState.SMS_PERMISSION_MISSING
        }

        val hasLocationPermission = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasLocationPermission) {
            return ProtectionReadinessState.LOCATION_PERMISSION_LIMITED
        }

        val hasNotificationPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        if (!hasNotificationPermission) {
            return ProtectionReadinessState.NOTIFICATIONS_DISABLED
        }

        return ProtectionReadinessState.READY
    }
}
