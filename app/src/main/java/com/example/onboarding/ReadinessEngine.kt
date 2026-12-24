package com.example.onboarding

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.sos.SosStore

enum class ProtectionReadinessState(val title: String, val description: String, val isReady: Boolean) {
    NOT_CONFIGURED("Not Configured", "Emergency profile and contacts have not been set up.", false),
    PROFILE_INCOMPLETE("Profile Incomplete", "Full name or valid age (1-120) is missing.", false),
    CONTACTS_INCOMPLETE("Contacts Incomplete", "Fewer than 3 emergency contacts configured (minimum 3 required).", false),
    TEST_SMS_PENDING("Test SMS Pending", "Emergency contacts require test SMS verification (Android RESULT_OK; delivery unconfirmed).", false),
    SMS_PERMISSION_MISSING("SMS Permission Missing", "Required permission to send emergency SMS is not granted.", false),
    LOCATION_PERMISSION_LIMITED("Location Permission Limited", "Location access is required to include GPS coordinates in SOS.", false),
    NOTIFICATIONS_DISABLED("Notifications Disabled", "System alerts and warning notifications are disabled; protection is limited.", false),
    READY("Ready", "All emergency systems, permissions and contacts are configured (SMS delivery remains carrier-dependent).", true),
    LIMITED_PROTECTION("Limited Protection", "Some secondary features or notifications are restricted.", false)
}

object ReadinessEngine {
    fun evaluate(context: Context): ProtectionReadinessState {
        val name = SosStore.name(context)
        val age = OnboardingStore.resolveProfileAge(context)
        val contacts = SosStore.contacts(context)

        if (name.isBlank() || age == null || age !in 1..120) {
            return ProtectionReadinessState.PROFILE_INCOMPLETE
        }

        if (contacts.size < 3) {
            return ProtectionReadinessState.CONTACTS_INCOMPLETE
        }

        if (!OnboardingStore.isTestSmsVerified(context)) {
            return ProtectionReadinessState.TEST_SMS_PENDING
        }

        val hasSmsPermission = context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        if (!hasSmsPermission) {
            return ProtectionReadinessState.SMS_PERMISSION_MISSING
        }

        val hasLocationPermission = OnboardingStore.hasLocationPermission(context)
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
