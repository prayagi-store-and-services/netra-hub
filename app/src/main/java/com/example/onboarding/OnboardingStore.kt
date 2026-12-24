package com.example.onboarding

import android.content.Context
import com.example.sos.SosStore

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
        val ageStr = SosStore.dob(context)
        val age = ageStr.trim().toIntOrNull()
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
}
