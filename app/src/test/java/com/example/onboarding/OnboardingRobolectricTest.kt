package com.example.onboarding

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.telephony.SmsManager
import androidx.test.core.app.ApplicationProvider
import com.example.BootReceiver
import com.example.monitoring.MonitoringPreference
import com.example.sos.SosStore
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OnboardingRobolectricTest {

    private lateinit var context: Context
    private lateinit var app: Application
    private lateinit var testKey: SecretKey

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        app = context as Application
        OnboardingStore.resetOnboarding(context)
        context.getSharedPreferences("sos_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("netra_onboarding_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        TestSmsCoordinator.clearInFlightForTesting()
        testSmsSenderOverride = null

        val kg = KeyGenerator.getInstance("AES")
        kg.init(256)
        testKey = kg.generateKey()
        SosStore.setTestSecretKeyForTesting(testKey)
    }

    @After
    fun tearDown() {
        testSmsSenderOverride = null
        TestSmsCoordinator.clearInFlightForTesting()
        SosStore.setTestSecretKeyForTesting(null)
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
        shadowOf(app).denyPermissions(Manifest.permission.SEND_SMS)
        SosStore.saveProfile(context, "John Doe", "30", "A+")
        SosStore.addContact(context, "+15550101")
        SosStore.addContact(context, "+15550102")
        SosStore.addContact(context, "+15550103")

        assertEquals(ProtectionReadinessState.TEST_SMS_PENDING, ReadinessEngine.evaluate(context))

        OnboardingStore.setContactTestSmsVerified(context, "+15550101", true)
        OnboardingStore.setContactTestSmsVerified(context, "+15550102", true)
        OnboardingStore.setContactTestSmsVerified(context, "+15550103", true)

        assertEquals(ProtectionReadinessState.SMS_PERMISSION_MISSING, ReadinessEngine.evaluate(context))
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

    @Test
    fun testKeystoreUnavailableThrowsWithoutPlaintextFallback() {
        SosStore.setTestSecretKeyForTesting(null)
        val prefs = context.getSharedPreferences("sos_prefs", Context.MODE_PRIVATE)
        try {
            SosStore.saveProfileWithAge(context, "Alice", "32", "O+")
            fail("Expected IllegalStateException when Android Keystore is unavailable")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message!!.contains("Android Keystore unavailable"))
        }
        assertFalse(prefs.contains("name"))
        assertFalse(prefs.contains("age"))
        assertFalse(prefs.contains("blood"))
        assertFalse(prefs.contains("name_enc"))
        assertFalse(OnboardingStore.isOnboardingComplete(context))
    }

    @Test
    fun testLegacyPlaintextMigrationPreservesDataOnFailureAndMigratesOnSuccess() {
        val prefs = context.getSharedPreferences("sos_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("name", "Legacy User")
            .putString("dob", "1990-05-10")
            .putString("contacts", "+15550001,+15550002,+15550003")
            .commit()

        // When Keystore is unavailable during read, legacy plaintext must stay untouched and readable.
        SosStore.setTestSecretKeyForTesting(null)
        assertEquals("Legacy User", SosStore.name(context))
        assertEquals("Legacy User", prefs.getString("name", null))
        assertFalse(prefs.contains("name_enc"))

        // When Keystore becomes available, read migrates to _enc and removes plaintext only after commit.
        SosStore.setTestSecretKeyForTesting(testKey)
        assertEquals("Legacy User", SosStore.name(context))
        assertEquals("1990-05-10", SosStore.dob(context))
        assertEquals(listOf("+15550001", "+15550002", "+15550003"), SosStore.contacts(context))
        assertTrue(prefs.contains("name_enc"))
        assertFalse(prefs.contains("name"))
        assertTrue(prefs.contains("dob_enc"))
        assertFalse(prefs.contains("dob"))
        assertTrue(prefs.contains("contacts_enc"))
        assertFalse(prefs.contains("contacts"))
    }

    @Test
    fun testEncryptedStorageSurvivesRestartAndKeyLossDoesNotEraseSealedValue() {
        SosStore.saveProfile(context, "Ravi", "1992-07-20", "34", "B+")
        SosStore.addContact(context, "+15551111")
        val prefs = context.getSharedPreferences("sos_prefs", Context.MODE_PRIVATE)
        val sealedName = prefs.getString("name_enc", null)
        assertNotNull(sealedName)

        // Same key reads back cleanly (simulates restart with intact Keystore entry).
        assertEquals("Ravi", SosStore.name(context))
        assertEquals("1992-07-20", SosStore.dob(context))
        assertEquals("34", SosStore.age(context))
        assertEquals(listOf("+15551111"), SosStore.contacts(context))

        // Different key simulates key loss: reads empty, never deletes sealed value.
        val otherKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        SosStore.setTestSecretKeyForTesting(otherKey)
        assertEquals("", SosStore.name(context))
        assertEquals(sealedName, prefs.getString("name_enc", null))
    }

    @Test
    fun testAgeStoredIndependentlyAndExistingDobPreserved() {
        SosStore.saveProfile(context, "Meera", "1995-03-14", "A+")
        // Existing DOB is preserved untouched when onboarding saves independent age.
        SosStore.saveProfileWithAge(context, "Meera Devi", "31", "A+")
        assertEquals("Meera Devi", SosStore.name(context))
        assertEquals("1995-03-14", SosStore.dob(context))
        assertEquals("31", SosStore.age(context))
        assertEquals(31, OnboardingStore.resolveProfileAge(context))

        // With empty independent age, resolveProfileAge derives age from DOB without overwriting DOB.
        val prefs = context.getSharedPreferences("sos_prefs", Context.MODE_PRIVATE)
        prefs.edit().remove("age_enc").commit()
        val derived = OnboardingStore.resolveProfileAge(context)
        assertNotNull(derived)
        assertTrue(derived!! in 25..40)
        assertEquals("1995-03-14", SosStore.dob(context))
    }

    @Test
    fun testNotificationsDisabledReportedAsNotFullyReady() {
        shadowOf(app).grantPermissions(
            Manifest.permission.SEND_SMS,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        SosStore.saveProfileWithAge(context, "Asha", "29", "")
        SosStore.addContact(context, "+15550101")
        SosStore.addContact(context, "+15550102")
        SosStore.addContact(context, "+15550103")
        OnboardingStore.setContactTestSmsVerified(context, "+15550101", true)
        OnboardingStore.setContactTestSmsVerified(context, "+15550102", true)
        OnboardingStore.setContactTestSmsVerified(context, "+15550103", true)

        val state = ReadinessEngine.evaluate(context)
        assertEquals(ProtectionReadinessState.NOTIFICATIONS_DISABLED, state)
        assertFalse(state.isReady)
    }

    @Test
    fun testRealSmsSenderUniquePendingIntentsAndResultOkCallback() {
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)
        val capturedActions = mutableListOf<String>()
        val capturedPendingIntents = mutableListOf<PendingIntent>()
        val sender = RealSmsSender(
            timeoutMs = 10_000L,
            sendAction = { _, _, _, sentPi ->
                capturedPendingIntents.add(sentPi)
                capturedActions.add(shadowOf(sentPi).savedIntent.action!!)
            }
        )

        val results = mutableMapOf<String, TestSmsStatus>()
        val baselineReceivers = shadowOf(app).registeredReceivers.size

        sender.sendTestSms(context, "+15550101") { results["+15550101"] = it }
        sender.sendTestSms(context, "+15550102") { results["+15550102"] = it }

        assertEquals(2, capturedActions.size)
        assertNotEquals(capturedActions[0], capturedActions[1])
        assertNotEquals(shadowOf(capturedPendingIntents[0]).requestCode, shadowOf(capturedPendingIntents[1]).requestCode)
        assertEquals(baselineReceivers + 2, shadowOf(app).registeredReceivers.size)

        // Deliver RESULT_OK for #1 and RESULT_ERROR_NO_SERVICE for #2 via their PendingIntents.
        capturedPendingIntents[0].send(context, Activity.RESULT_OK, Intent(capturedActions[0]))
        capturedPendingIntents[1].send(context, SmsManager.RESULT_ERROR_NO_SERVICE, Intent(capturedActions[1]))
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(TestSmsStatus.SENT_OK, results["+15550101"])
        assertTrue(results["+15550101"]!!.label.contains("delivery unconfirmed", ignoreCase = true))
        assertEquals(TestSmsStatus.FAILED_NO_SERVICE, results["+15550102"])
        assertEquals(baselineReceivers, shadowOf(app).registeredReceivers.size)
    }

    @Test
    fun testRealSmsSenderTimeoutCleansUpReceiverAndIgnoresLateBroadcast() {
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)
        var capturedAction = ""
        var capturedPendingIntent: PendingIntent? = null
        val sender = RealSmsSender(
            timeoutMs = 5_000L,
            mainHandler = Handler(Looper.getMainLooper()),
            sendAction = { _, _, _, sentPi ->
                capturedPendingIntent = sentPi
                capturedAction = shadowOf(sentPi).savedIntent.action!!
            }
        )

        val baselineReceivers = shadowOf(app).registeredReceivers.size
        val callbacks = mutableListOf<TestSmsStatus>()
        sender.sendTestSms(context, "+15550999") { callbacks.add(it) }

        assertTrue(shadowOf(app).registeredReceivers.any { it.intentFilter.hasAction(capturedAction) })
        shadowOf(Looper.getMainLooper()).idleFor(5_001L, TimeUnit.MILLISECONDS)

        assertEquals(listOf(TestSmsStatus.FAILED_TIMEOUT), callbacks)
        assertEquals(baselineReceivers, shadowOf(app).registeredReceivers.size)

        // Late broadcast after timeout must not trigger a duplicate callback.
        capturedPendingIntent!!.send(context, Activity.RESULT_OK, Intent(capturedAction))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(TestSmsStatus.FAILED_TIMEOUT), callbacks)
    }

    @Test
    fun testRealSmsSenderPermissionDeniedAndUnavailableTelephony() {
        val baselineReceivers = shadowOf(app).registeredReceivers.size

        // Permission denied
        shadowOf(app).denyPermissions(Manifest.permission.SEND_SMS)
        var deniedStatus: TestSmsStatus? = null
        RealSmsSender(sendAction = { _, _, _, _ -> fail("Must not call sendAction without SEND_SMS") })
            .sendTestSms(context, "+15550101") { deniedStatus = it }
        assertEquals(TestSmsStatus.FAILED_PERMISSION, deniedStatus)
        assertEquals(baselineReceivers, shadowOf(app).registeredReceivers.size)

        // Unavailable telephony (SmsManager == null)
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)
        var unavailableStatus: TestSmsStatus? = null
        RealSmsSender(smsManagerProvider = { null })
            .sendTestSms(context, "+15550101") { unavailableStatus = it }
        assertEquals(TestSmsStatus.FAILED_UNAVAILABLE, unavailableStatus)
        assertEquals(baselineReceivers, shadowOf(app).registeredReceivers.size)
    }

    @Test
    fun testSmsCoordinatorPartialSuccessRetryAndProcessRecreation() {
        SosStore.saveProfileWithAge(context, "Kiran", "30", "")
        SosStore.addContact(context, "+15550101")
        SosStore.addContact(context, "+15550102")
        SosStore.addContact(context, "+15550103")
        val contacts = SosStore.contacts(context)

        val sentCounts = mutableMapOf<String, Int>()
        val firstPassSender = object : SmsSender {
            override fun sendTestSms(context: Context, contact: String, onResult: (TestSmsStatus) -> Unit) {
                sentCounts[contact] = (sentCounts[contact] ?: 0) + 1
                if (contact == "+15550103") onResult(TestSmsStatus.FAILED_RADIO_OFF)
                else onResult(TestSmsStatus.SENT_OK)
            }
        }

        var firstBatchResult: Pair<Int, Int>? = null
        TestSmsCoordinator.sendPending(context, contacts, firstPassSender) { ok, attempted ->
            firstBatchResult = ok to attempted
        }
        assertEquals(2 to 3, firstBatchResult)
        assertEquals(ProtectionReadinessState.TEST_SMS_PENDING, ReadinessEngine.evaluate(context))

        // Simulate process restart (clear in-memory coordinator state) and retry failed contact only.
        TestSmsCoordinator.clearInFlightForTesting()
        val restored = OnboardingStore.loadTestSmsStatuses(context, contacts)
        assertEquals(TestSmsStatus.SENT_OK, restored["+15550101"])
        assertEquals(TestSmsStatus.SENT_OK, restored["+15550102"])
        assertEquals(TestSmsStatus.FAILED_RADIO_OFF, restored["+15550103"])

        val retrySender = object : SmsSender {
            override fun sendTestSms(context: Context, contact: String, onResult: (TestSmsStatus) -> Unit) {
                sentCounts[contact] = (sentCounts[contact] ?: 0) + 1
                onResult(TestSmsStatus.SENT_OK)
            }
        }
        var retryBatchResult: Pair<Int, Int>? = null
        TestSmsCoordinator.sendPending(context, contacts, retrySender) { ok, attempted ->
            retryBatchResult = ok to attempted
        }
        assertEquals(1 to 1, retryBatchResult)
        assertEquals(1, sentCounts["+15550101"])
        assertEquals(1, sentCounts["+15550102"])
        assertEquals(2, sentCounts["+15550103"])
        assertTrue(OnboardingStore.isTestSmsVerified(context))
    }

    @Test
    fun testInterruptedSendingRecoveredAsRetryableFailure() {
        SosStore.saveProfileWithAge(context, "Dev", "27", "")
        SosStore.addContact(context, "+15550101")
        SosStore.addContact(context, "+15550102")
        SosStore.addContact(context, "+15550103")

        OnboardingStore.setContactTestSmsStatus(context, "+15550101", TestSmsStatus.SENT_OK)
        OnboardingStore.setContactTestSmsStatus(context, "+15550102", TestSmsStatus.SENDING)
        OnboardingStore.setContactTestSmsStatus(context, "+15550103", TestSmsStatus.PENDING)

        // With empty inFlight set (simulating restart), SENDING becomes FAILED_INTERRUPTED.
        val statuses = OnboardingStore.loadTestSmsStatuses(context, SosStore.contacts(context), emptySet())
        assertEquals(TestSmsStatus.SENT_OK, statuses["+15550101"])
        assertEquals(TestSmsStatus.FAILED_INTERRUPTED, statuses["+15550102"])
        assertEquals(TestSmsStatus.PENDING, statuses["+15550103"])
        assertEquals(listOf("+15550102", "+15550103"), TestSmsCoordinator.pendingContactsToSend(context, SosStore.contacts(context)))
    }

    @Test
    fun testStartupGateBlocksMonitoringLocationWorkersAndUsagePingBeforeOnboarding() {
        // Fresh install gated in onboarding: no monitoring, no location workers, no usage ping.
        val fresh = OnboardingStore.evaluateStartupDecision(
            onboardingComplete = false,
            showOnboarding = true,
            hasLocationPermission = false,
            hasSavedAlertArea = false,
            monitoringEnabled = true
        )
        assertTrue(fresh.showOnboarding)
        assertFalse(fresh.showReminder)
        assertFalse(fresh.allowMonitoringService)
        assertFalse(fresh.allowLocationWorkers)
        assertFalse(fresh.allowUsagePing)
        assertTrue(fresh.allowCrashReporter)
        assertTrue(fresh.allowUpdateNotice)

        // Existing install with permissions granted (reminder shown, not gated): monitoring still blocked until onboarding completes.
        val skippedExisting = OnboardingStore.evaluateStartupDecision(
            onboardingComplete = false,
            showOnboarding = false,
            hasLocationPermission = true,
            hasSavedAlertArea = false,
            monitoringEnabled = true
        )
        assertFalse(skippedExisting.showOnboarding)
        assertTrue(skippedExisting.showReminder)
        assertFalse(skippedExisting.allowMonitoringService)
        assertTrue(skippedExisting.allowLocationWorkers)
        assertTrue(skippedExisting.allowUsagePing)

        // Fully completed install with location permission and monitoring enabled -> all allowed.
        val completed = OnboardingStore.evaluateStartupDecision(
            onboardingComplete = true,
            showOnboarding = false,
            hasLocationPermission = true,
            hasSavedAlertArea = false,
            monitoringEnabled = true
        )
        assertFalse(completed.showOnboarding)
        assertFalse(completed.showReminder)
        assertTrue(completed.allowMonitoringService)
        assertTrue(completed.allowLocationWorkers)
        assertTrue(completed.allowUsagePing)
    }

    @Test
    fun testBootReceiverBlockedBeforeOnboardingCompletion() {
        MonitoringPreference.setByUser(context, true)
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        assertFalse(OnboardingStore.isOnboardingComplete(context))

        BootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNull(shadowOf(app).nextStartedService)
    }
}
