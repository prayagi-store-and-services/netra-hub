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
        val prefs = context.getSharedPreferences("netra_sos_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    @Test
    fun testFreshInstallationOnboardingIncomplete() {
        assertFalse(OnboardingStore.isOnboardingComplete(context))
        assertEquals(ProtectionReadinessState.NOT_CONFIGURED, ReadinessEngine.evaluate(context))
    }

    @Test
    fun testOnboardingRequiresAtLeastThreeContacts() {
        OnboardingStore.setOnboardingComplete(context, true)
        assertFalse(OnboardingStore.isOnboardingComplete(context))

        SosStore.addContact(context, "+15550101")
        SosStore.addContact(context, "+15550102")
        assertFalse(OnboardingStore.isOnboardingComplete(context))

        SosStore.addContact(context, "+15550103")
        assertTrue(OnboardingStore.isOnboardingComplete(context))
    }

    @Test
    fun testMaxContactsLimit() {
        for (i in 1..6) {
            SosStore.addContact(context, "+1555010$i")
        }
        val contacts = SosStore.contacts(context)
        assertTrue(contacts.size <= 5)
    }

    @Test
    fun testReadinessEngineStates() {
        assertEquals(ProtectionReadinessState.NOT_CONFIGURED, ReadinessEngine.evaluate(context))

        SosStore.addContact(context, "+15550101")
        SosStore.addContact(context, "+15550102")
        assertEquals(ProtectionReadinessState.CONTACTS_INCOMPLETE, ReadinessEngine.evaluate(context))

        SosStore.addContact(context, "+15550103")
        val readiness = ReadinessEngine.evaluate(context)
        assertTrue(readiness == ProtectionReadinessState.SMS_PERMISSION_MISSING || readiness == ProtectionReadinessState.READY || readiness == ProtectionReadinessState.LOCATION_PERMISSION_LIMITED)
    }
}
