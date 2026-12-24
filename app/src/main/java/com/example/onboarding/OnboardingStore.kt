package com.example.onboarding

import android.content.Context
import com.example.data.engine.AlertArea
import com.example.monitoring.MonitoringPreference
import com.example.sos.SosLogic
import com.example.sos.SosStore
import java.util.Calendar

/** Authoritative startup decision evaluated before launching background work or UI. */
data class StartupDecision(
    val showOnboarding: Boolean,
    val showReminder: Boolean,
    val allowMonitoringService: Boolean,
    val allowLocationWorkers: Boolean,
    val allowUsagePing: Boolean,
    val allowCrashReporter: Boolean,
    val allowUpdateNotice: Boolean
)

object OnboardingStore {
    private const val PREFS_NAME = "netra_onboarding_prefs"
    private const val KEY_COMPLETED = "onboarding_completed"
    private const val KEY_VERSION = "onboarding_version"
    private const val KEY_VERIFIED_SMS = "verified_test_sms_contacts"
    private const val KEY_SMS_STATUS_PREFIX = "sms_status_"
    private const val CURRENT_VERSION = 1

    /**
     * Resolves the user's age in whole years:
     * 1. Explicit independent [SosStore.age] integer if present.
     * 2. Calculated age from valid `yyyy-MM-dd` [SosStore.dob].
     * 3. Legacy numeric integer stored in [SosStore.dob] (for older installs/callers).
     */
    fun resolveProfileAge(context: Context): Int? {
        SosStore.age(context).trim().toIntOrNull()?.let { return it }
        val dob = SosStore.dob(context).trim()
        if (dob.isBlank()) return null
        val cal = Calendar.getInstance()
        SosLogic.ageYears(
            dob,
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )?.let { return it }
        return dob.toIntOrNull()
    }

    fun isOnboardingComplete(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val completed = prefs.getBoolean(KEY_COMPLETED, false)
        val version = prefs.getInt(KEY_VERSION, 0)

        val name = SosStore.name(context)
        val age = resolveProfileAge(context)
        val contacts = SosStore.contacts(context)

        val hasValidName = name.isNotBlank()
        val hasValidAge = age != null && age in 1..120
        val hasEnoughContacts = contacts.size >= 3
        val hasVerifiedTestSms = isTestSmsVerified(context)

        return completed && version >= CURRENT_VERSION && hasValidName && hasValidAge && hasEnoughContacts && hasVerifiedTestSms
    }

    fun verifiedTestSmsContacts(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return (prefs.getStringSet(KEY_VERIFIED_SMS, emptySet()) ?: emptySet()).toSet()
    }

    fun isContactTestSmsVerified(context: Context, contact: String): Boolean {
        if (contact.isBlank()) return false
        return contact in verifiedTestSmsContacts(context)
    }

    fun isTestSmsVerified(context: Context): Boolean {
        val verifiedContacts = verifiedTestSmsContacts(context)
        val currentContacts = SosStore.contacts(context)
        if (currentContacts.size < 3) return false
        return currentContacts.all { it in verifiedContacts }
    }

    fun setContactTestSmsVerified(context: Context, contact: String, verified: Boolean) {
        val status = if (verified) TestSmsStatus.SENT_OK else TestSmsStatus.PENDING
        setContactTestSmsStatus(context, contact, status)
    }

    fun setContactTestSmsStatus(context: Context, contact: String, status: TestSmsStatus) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val set = (prefs.getStringSet(KEY_VERIFIED_SMS, emptySet()) ?: emptySet()).toMutableSet()
        if (status.isSuccess) set.add(contact) else set.remove(contact)
        prefs.edit()
            .putStringSet(KEY_VERIFIED_SMS, set)
            .putString(KEY_SMS_STATUS_PREFIX + contact, status.name)
            .commit()
    }

    fun getContactTestSmsStatus(
        context: Context,
        contact: String,
        activeInFlight: Set<String> = TestSmsCoordinator.inFlightContacts()
    ): TestSmsStatus {
        if (isContactTestSmsVerified(context, contact)) return TestSmsStatus.SENT_OK
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stored = TestSmsStatus.fromNameOrPending(prefs.getString(KEY_SMS_STATUS_PREFIX + contact, null))
        return if (stored == TestSmsStatus.SENDING && contact !in activeInFlight) {
            TestSmsStatus.FAILED_INTERRUPTED
        } else {
            stored
        }
    }

    fun loadTestSmsStatuses(
        context: Context,
        contacts: List<String>,
        activeInFlight: Set<String> = TestSmsCoordinator.inFlightContacts()
    ): Map<String, TestSmsStatus> = contacts.associateWith { getContactTestSmsStatus(context, it, activeInFlight) }

    fun clearContactTestSmsStatus(context: Context, contact: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val set = (prefs.getStringSet(KEY_VERIFIED_SMS, emptySet()) ?: emptySet()).toMutableSet()
        set.remove(contact)
        prefs.edit()
            .putStringSet(KEY_VERIFIED_SMS, set)
            .remove(KEY_SMS_STATUS_PREFIX + contact)
            .commit()
    }

    fun setOnboardingComplete(context: Context, completed: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_COMPLETED, completed)
            .putInt(KEY_VERSION, CURRENT_VERSION)
            .commit()
    }

    fun resetOnboarding(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    /**
     * Whether this phone already ran the app before this version. A fresh install has
     * lastUpdateTime == firstInstallTime; an install that was updated does not. Used only to
     * decide whether the first-run gate applies, never to hide a real safety problem.
     */
    fun hasRunBefore(context: Context): Boolean {
        return try {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.lastUpdateTime > info.firstInstallTime
        } catch (_: Throwable) {
            false // unknown: treat as a fresh install, so the gate shows
        }
    }

    /** SMS, location and (Android 13+) notification permission are the ones SOS depends on. */
    fun permissionsComplete(context: Context): Boolean {
        val sms = context.checkSelfPermission(android.Manifest.permission.SEND_SMS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        val location = hasLocationPermission(context)
        val notifications = if (android.os.Build.VERSION.SDK_INT >= 33) {
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        } else true
        return sms && location && notifications
    }

    fun hasLocationPermission(context: Context): Boolean =
        context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    /**
     * Owner rule (24 Dec 2026, Q136 = 1): the gate follows permission state, not "first launch".
     * Fresh install -> full setup. Existing install with every required permission -> straight in.
     * Existing install with any permission still missing -> setup.
     */
    internal fun shouldShowOnboarding(completed: Boolean, ranBefore: Boolean, permissionsComplete: Boolean): Boolean =
        when {
            completed -> false
            !ranBefore -> true
            else -> !permissionsComplete
        }

    fun shouldShowOnboarding(context: Context): Boolean =
        shouldShowOnboarding(isOnboardingComplete(context), hasRunBefore(context), permissionsComplete(context))

    /** Existing install that skipped the gate but is still missing profile, contacts or the test SMS. */
    fun shouldRemindInApp(context: Context): Boolean =
        !isOnboardingComplete(context) && !shouldShowOnboarding(context)

    /** Pure startup-gate decision matrix for easy unit testing and MainActivity enforcement. */
    internal fun evaluateStartupDecision(
        onboardingComplete: Boolean,
        showOnboarding: Boolean,
        hasLocationPermission: Boolean,
        hasSavedAlertArea: Boolean,
        monitoringEnabled: Boolean
    ): StartupDecision = StartupDecision(
        showOnboarding = showOnboarding,
        showReminder = !onboardingComplete && !showOnboarding,
        allowMonitoringService = onboardingComplete && hasLocationPermission && monitoringEnabled,
        allowLocationWorkers = !showOnboarding && (hasLocationPermission || hasSavedAlertArea),
        allowUsagePing = !showOnboarding,
        // Local-only crash file capture (no network, no PII): intentionally active before onboarding.
        allowCrashReporter = true,
        // Metadata-only update check (throttled 6h, no location/PII): intentionally active before onboarding.
        allowUpdateNotice = true
    )

    fun evaluateStartupDecision(context: Context): StartupDecision {
        val complete = isOnboardingComplete(context)
        val gate = shouldShowOnboarding(complete, hasRunBefore(context), permissionsComplete(context))
        return evaluateStartupDecision(
            onboardingComplete = complete,
            showOnboarding = gate,
            hasLocationPermission = hasLocationPermission(context),
            hasSavedAlertArea = AlertArea.useSaved(context),
            monitoringEnabled = MonitoringPreference.isEnabled(context)
        )
    }
}
