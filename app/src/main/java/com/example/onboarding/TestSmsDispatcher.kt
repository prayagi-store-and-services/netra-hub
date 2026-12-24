package com.example.onboarding

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Per-contact result of an onboarding test SMS attempt.
 *
 * NOTE: [SENT_OK] means Android accepted and submitted the SMS to the cellular carrier
 * (sent PendingIntent returned [Activity.RESULT_OK]). It does NOT confirm delivery to
 * the recipient's handset or that the recipient read it.
 */
enum class TestSmsStatus(val label: String, val isSuccess: Boolean) {
    PENDING("Pending", false),
    SENDING("Sending…", false),
    SENT_OK("Sent to carrier (delivery unconfirmed)", true),
    FAILED_GENERIC("Failed to send", false),
    FAILED_RADIO_OFF("Failed: radio / airplane mode off", false),
    FAILED_NO_SERVICE("Failed: no cellular service", false),
    FAILED_NULL_PDU("Failed: carrier PDU error", false),
    FAILED_PERMISSION("Failed: SMS permission denied", false),
    FAILED_UNAVAILABLE("Failed: telephony unavailable", false),
    FAILED_TIMEOUT("Timed out waiting for send result", false),
    FAILED_INTERRUPTED("Interrupted before result", false);

    companion object {
        fun fromNameOrPending(raw: String?): TestSmsStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

/** Pure mapper from Android's SMS sent-result broadcast code to [TestSmsStatus]. */
internal fun statusFromSmsResultCode(resultCode: Int): TestSmsStatus = when (resultCode) {
    Activity.RESULT_OK -> TestSmsStatus.SENT_OK
    SmsManager.RESULT_ERROR_RADIO_OFF -> TestSmsStatus.FAILED_RADIO_OFF
    SmsManager.RESULT_ERROR_NO_SERVICE -> TestSmsStatus.FAILED_NO_SERVICE
    SmsManager.RESULT_ERROR_NULL_PDU -> TestSmsStatus.FAILED_NULL_PDU
    else -> TestSmsStatus.FAILED_GENERIC
}

interface SmsSender {
    fun sendTestSms(context: Context, contact: String, onResult: (TestSmsStatus) -> Unit)
}

/** Test-only override so automated tests never transmit real SMS messages. */
var testSmsSenderOverride: SmsSender? = null

/**
 * Real Android SMS sent-callback implementation using:
 * - applicationContext (survives Activity recreation / rotation)
 * - unique requestCode + unique action per attempt (no PendingIntent collision)
 * - FLAG_ONE_SHOT | FLAG_IMMUTABLE
 * - RECEIVER_NOT_EXPORTED on Android 13+
 * - AtomicBoolean single-shot completion guard
 * - bounded timeout runnable that cleans up the receiver if Android never fires the broadcast
 */
class RealSmsSender(
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
    private val smsManagerProvider: (Context) -> SmsManager? = ::defaultSmsManager,
    private val sendAction: (SmsManager, String, String, PendingIntent) -> Unit = { mgr, to, body, sentPi ->
        mgr.sendTextMessage(to, null, body, sentPi, null)
    }
) : SmsSender {

    override fun sendTestSms(context: Context, contact: String, onResult: (TestSmsStatus) -> Unit) {
        val appContext = context.applicationContext
        val finished = AtomicBoolean(false)

        fun deliverOnce(status: TestSmsStatus) {
            if (!finished.compareAndSet(false, true)) return
            if (Looper.myLooper() == mainHandler.looper) {
                onResult(status)
            } else {
                mainHandler.post { onResult(status) }
            }
        }

        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            deliverOnce(TestSmsStatus.FAILED_PERMISSION)
            return
        }

        val smsManager = try {
            smsManagerProvider(appContext)
        } catch (_: Exception) {
            null
        }
        if (smsManager == null) {
            deliverOnce(TestSmsStatus.FAILED_UNAVAILABLE)
            return
        }

        val requestCode = requestSeq.incrementAndGet()
        val action = "$ACTION_PREFIX.${requestCode}.${UUID.randomUUID()}"
        val intent = Intent(action).setPackage(appContext.packageName)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_ONE_SHOT
        }
        val pendingIntent = PendingIntent.getBroadcast(appContext, requestCode, intent, flags)

        val registered = AtomicBoolean(false)
        lateinit var timeoutRunnable: Runnable

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                if (i?.action != action) return
                mainHandler.removeCallbacks(timeoutRunnable)
                if (registered.compareAndSet(true, false)) {
                    try { appContext.unregisterReceiver(this) } catch (_: IllegalArgumentException) {}
                }
                deliverOnce(statusFromSmsResultCode(resultCode))
            }
        }

        timeoutRunnable = Runnable {
            if (registered.compareAndSet(true, false)) {
                try { appContext.unregisterReceiver(receiver) } catch (_: IllegalArgumentException) {}
            }
            deliverOnce(TestSmsStatus.FAILED_TIMEOUT)
        }

        val filter = IntentFilter(action)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                appContext.registerReceiver(receiver, filter)
            }
            registered.set(true)
        } catch (_: Exception) {
            deliverOnce(TestSmsStatus.FAILED_UNAVAILABLE)
            return
        }

        mainHandler.postDelayed(timeoutRunnable, timeoutMs)

        try {
            sendAction(smsManager, contact, TEST_SMS_BODY, pendingIntent)
        } catch (_: SecurityException) {
            mainHandler.removeCallbacks(timeoutRunnable)
            if (registered.compareAndSet(true, false)) {
                try { appContext.unregisterReceiver(receiver) } catch (_: IllegalArgumentException) {}
            }
            deliverOnce(TestSmsStatus.FAILED_PERMISSION)
        } catch (_: Exception) {
            mainHandler.removeCallbacks(timeoutRunnable)
            if (registered.compareAndSet(true, false)) {
                try { appContext.unregisterReceiver(receiver) } catch (_: IllegalArgumentException) {}
            }
            deliverOnce(TestSmsStatus.FAILED_UNAVAILABLE)
        }
    }

    companion object {
        const val ACTION_PREFIX = "com.example.NETRA_SMS_SENT"
        const val DEFAULT_TIMEOUT_MS = 30_000L
        const val TEST_SMS_BODY = "TEST ONLY - Netra Human Safety: Test message. Delivery is not confirmed."
        private val requestSeq = AtomicInteger(1000)

        private fun defaultSmsManager(context: Context): SmsManager? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
    }
}

/**
 * Coordinates per-contact test SMS dispatches across recompositions and Activity recreation.
 * - Already-verified (SENT_OK) contacts are never resent.
 * - Contacts currently in-flight cannot be triggered twice simultaneously.
 * - Every status transition is persisted immediately via [OnboardingStore].
 */
object TestSmsCoordinator {
    private val inFlight: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun inFlightContacts(): Set<String> = inFlight.toSet()

    fun clearInFlightForTesting() {
        inFlight.clear()
    }

    fun pendingContactsToSend(context: Context, contacts: List<String>): List<String> =
        contacts.filter { num ->
            !OnboardingStore.isContactTestSmsVerified(context, num) && num !in inFlight
        }

    fun sendPending(
        context: Context,
        contacts: List<String>,
        sender: SmsSender = testSmsSenderOverride ?: RealSmsSender(),
        onContactUpdate: (contact: String, status: TestSmsStatus) -> Unit = { _, _ -> },
        onBatchComplete: (submittedCount: Int, attemptedCount: Int) -> Unit = { _, _ -> }
    ): Int {
        val appContext = context.applicationContext
        val targets = pendingContactsToSend(appContext, contacts)
        if (targets.isEmpty()) {
            onBatchComplete(0, 0)
            return 0
        }

        val completed = AtomicInteger(0)
        val submitted = AtomicInteger(0)
        val actuallyStarted = mutableListOf<String>()

        for (contact in targets) {
            if (inFlight.add(contact)) {
                actuallyStarted.add(contact)
                OnboardingStore.setContactTestSmsStatus(appContext, contact, TestSmsStatus.SENDING)
                onContactUpdate(contact, TestSmsStatus.SENDING)
            }
        }

        if (actuallyStarted.isEmpty()) {
            onBatchComplete(0, 0)
            return 0
        }

        for (contact in actuallyStarted) {
            sender.sendTestSms(appContext, contact) { status ->
                inFlight.remove(contact)
                OnboardingStore.setContactTestSmsStatus(appContext, contact, status)
                if (status.isSuccess) {
                    submitted.incrementAndGet()
                }
                onContactUpdate(contact, status)
                if (completed.incrementAndGet() == actuallyStarted.size) {
                    onBatchComplete(submitted.get(), actuallyStarted.size)
                }
            }
        }
        return actuallyStarted.size
    }
}
