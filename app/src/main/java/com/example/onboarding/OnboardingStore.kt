package com.example.onboarding

import android.content.Context
import com.example.sos.SosLogic
import com.example.sos.SosStore
import java.util.Calendar

object OnboardingStore {
    private const val PREFS_NAME = "netra_onboarding_prefs"
    private const val KEY_COMPLETED = "onboarding_completed"
    private const val KEY_VERSION = "onboarding_version"
    private const val CURRENT_VERSION = 1

    fun isOnboardingComplete(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val completed = prefs.getBoolean(KEY_COMPLETED, false)
        val version = prefs.getInt(KEY_VERSION, 0)
        
        val name = SosStore.name(context)
        val ageStr = SosStore.age(context).ifBlank { SosStore.dob(context) }
        val age = ageStr.trim().toIntOrNull() ?: run {
            val cal = Calendar.getInstance()
            SosLogic.ageYears(SosStore.dob(context), cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
        }
        val contacts = SosStore.contacts(context)
        
        val hasValidName = name.isNotBlank()
        val hasValidAge = age != null && age in 1..120
        val hasEnoughContacts = contacts.size >= 3
        val hasVerifiedTestSms = isTestSmsVerified(context)
        
        return completed && version >= CURRENT_VERSION && hasValidName && hasValidAge && hasEnoughContacts && hasVerifiedTestSms
    }

    fun isTestSmsVerified(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val verifiedContacts = prefs.getStringSet("verified_test_sms_contacts", emptySet()) ?: emptySet()
        val currentContacts = SosStore.contacts(context)
        if (currentContacts.size < 3) return false
        return currentContacts.all { it in verifiedContacts }
    }

    fun setContactTestSmsVerified(context: Context, contact: String, verified: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val set = (prefs.getStringSet("verified_test_sms_contacts", emptySet()) ?: emptySet()).toMutableSet()
        if (verified) set.add(contact) else set.remove(contact)
        prefs.edit().putStringSet("verified_test_sms_contacts", set).apply()
    }

    fun setOnboardingComplete(context: Context, completed: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_COMPLETED, completed)
            .putInt(KEY_VERSION, CURRENT_VERSION)
            .apply()
    }

    fun resetOnboarding(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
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
        val location = context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        val notifications = if (android.os.Build.VERSION.SDK_INT >= 33) {
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        } else true
        return sms && location && notifications
    }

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
}
