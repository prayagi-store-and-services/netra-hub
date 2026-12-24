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
        // Also require at least 3 contacts for true completion
        val hasEnoughContacts = SosStore.contacts(context).size >= 3
        return completed && version >= CURRENT_VERSION && hasEnoughContacts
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
