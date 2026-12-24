package com.example.onboarding

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.sos.SosStore
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OnboardingRobolectricTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        OnboardingStore.resetOnboarding(context)
        val prefs = context.getSharedPreferences("sos_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val onboardingPrefs = context.getSharedPreferences("netra_onboarding_prefs", Context.MODE_PRIVATE)
        onboardingPrefs.edit().clear().commit()
    }

    @Test
    fun testFreshInstallationOnboardingIncomplete() {
        assertFalse(OnboardingStore.isOnboardingComplete(context))
        assertEquals(ProtectionReadinessState.PROFILE_INCOMPLETE, ReadinessEngine.evaluate(context))
    }

    @Test
    fun testProfileValidation() {
        SosStore.saveProfile(context, "", "25", "O+")
        assertEquals(ProtectionReadinessState.PROFILE_INCOMPLETE, ReadinessEngine.evaluate(context))

        SosStore.saveProfile(context, "John Doe", "", "O+")
        assertEquals(ProtectionReadinessState.PROFILE_INCOMPLETE, ReadinessEngine.evaluate(context))

        SosStore.saveProfile(context, "John Doe", "30", "O+")
        assertEquals(ProtectionReadinessState.CONTACTS_INCOMPLETE, ReadinessEngine.evaluate(context))
    }

    @Test
    fun testContactMinimumAndMaximum() {
        SosStore.saveProfile(context, "John Doe", "30", "")
        for (i in 1..6) {
            SosStore.addContact(context, "+1555010$i")
        }
        val contacts = SosStore.contacts(context)
        assertEquals(5, contacts.size)
    }

    @Test
    fun testDuplicateAndInvalidContacts() {
        val added1 = SosStore.addContact(context, "123")
        assertFalse(added1)

        val added2 = SosStore.addContact(context, "+15550101")
        assertTrue(added2)

        val added3 = SosStore.addContact(context, "+15550101")
        assertFalse(added3)
    }

    @Test
    fun testTestSmsVerificationGate() {
        SosStore.saveProfile(context, "John Doe", "30", "A+")
        SosStore.addContact(context, "+15550101")
        SosStore.addContact(context, "+15550102")
        SosStore.addContact(context, "+15550103")

        assertEquals(ProtectionReadinessState.TEST_SMS_PENDING, ReadinessEngine.evaluate(context))

        OnboardingStore.setContactTestSmsVerified(context, "+15550101", true)
        OnboardingStore.setContactTestSmsVerified(context, "+15550102", true)
        OnboardingStore.setContactTestSmsVerified(context, "+15550103", true)

        val readiness = ReadinessEngine.evaluate(context)
        assertTrue(readiness == ProtectionReadinessState.SMS_PERMISSION_MISSING || readiness == ProtectionReadinessState.READY || readiness == ProtectionReadinessState.LOCATION_PERMISSION_LIMITED || readiness == ProtectionReadinessState.NOTIFICATIONS_DISABLED)
    }

    @Test
    fun testOnboardingCompletionRequiresAllConditions() {
        assertFalse(OnboardingStore.isOnboardingComplete(context))

        SosStore.saveProfile(context, "Jane Doe", "28", "")
        SosStore.addContact(context, "+15550101")
        SosStore.addContact(context, "+15550102")
        SosStore.addContact(context, "+15550103")
        
        OnboardingStore.setContactTestSmsVerified(context, "+15550101", true)
        OnboardingStore.setContactTestSmsVerified(context, "+15550102", true)
        OnboardingStore.setContactTestSmsVerified(context, "+15550103", true)

        OnboardingStore.setOnboardingComplete(context, true)
        assertTrue(OnboardingStore.isOnboardingComplete(context))

        SosStore.removeContact(context, "+15550103")
        assertFalse(OnboardingStore.isOnboardingComplete(context))
    }

    /** Owner rule Q136 = 1: gate follows permission state, not "first launch". */
    @Test
    fun testGateMatrix() {
        // Fresh install, nothing completed -> full setup.
        assertTrue(OnboardingStore.shouldShowOnboarding(completed = false, ranBefore = false, permissionsComplete = true))
        assertTrue(OnboardingStore.shouldShowOnboarding(completed = false, ranBefore = false, permissionsComplete = false))
        // Existing install, every required permission granted -> straight in.
        assertFalse(OnboardingStore.shouldShowOnboarding(completed = false, ranBefore = true, permissionsComplete = true))
        // Existing install with a permission still pending -> setup.
        assertTrue(OnboardingStore.shouldShowOnboarding(completed = false, ranBefore = true, permissionsComplete = false))
        // Already complete -> never gate, whatever the permissions are now.
        assertFalse(OnboardingStore.shouldShowOnboarding(completed = true, ranBefore = true, permissionsComplete = false))
        assertFalse(OnboardingStore.shouldShowOnboarding(completed = true, ranBefore = false, permissionsComplete = false))
    }

    @Test
    fun testFreshEnvironmentGatesAndDoesNotRemind() {
        // In a clean Robolectric environment there is no prior run marker, so the gate shows
        // and the in-app reminder (which is only for skipped existing installs) stays off.
        assertTrue(OnboardingStore.shouldShowOnboarding(context))
        assertFalse(OnboardingStore.shouldRemindInApp(context))
    }

    @Test
    fun testCompletedInstallNeverGates() {
        SosStore.saveProfile(context, "Jane Doe", "28", "")
        SosStore.addContact(context, "+15550101")
        SosStore.addContact(context, "+15550102")
        SosStore.addContact(context, "+15550103")
        OnboardingStore.setContactTestSmsVerified(context, "+15550101", true)
        OnboardingStore.setContactTestSmsVerified(context, "+15550102", true)
        OnboardingStore.setContactTestSmsVerified(context, "+15550103", true)
        OnboardingStore.setOnboardingComplete(context, true)
        assertFalse(OnboardingStore.shouldShowOnboarding(context))
        assertFalse(OnboardingStore.shouldRemindInApp(context))
    }
}
