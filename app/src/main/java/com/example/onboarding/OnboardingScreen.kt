package com.example.onboarding

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sos.SosLogic
import com.example.sos.SosStore
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    onOnboardingCompleted: () -> Unit
) {
    val context = LocalContext.current
    var currentStage by remember { mutableStateOf(1) } // 1 to 5

    // Profile state: never place a raw yyyy-MM-dd DOB string into the integer age field.
    var nameInput by remember { mutableStateOf(SosStore.name(context)) }
    var ageInput by remember {
        mutableStateOf(OnboardingStore.resolveProfileAge(context)?.toString() ?: "")
    }
    var bloodInput by remember { mutableStateOf(SosStore.blood(context)) }
    var profileError by remember { mutableStateOf<String?>(null) }

    // Contacts state
    var contactsList by remember { mutableStateOf(SosStore.contacts(context)) }
    var newContactInput by remember { mutableStateOf("") }
    var contactError by remember { mutableStateOf<String?>(null) }

    // Per-contact test SMS status restored directly from durable storage.
    var testSmsStatuses by remember {
        mutableStateOf(OnboardingStore.loadTestSmsStatuses(context, contactsList))
    }
    var showTestSmsConfirm by remember { mutableStateOf(false) }
    var testSmsMessage by remember { mutableStateOf<String?>(null) }
    var isSendingTestSms by remember {
        mutableStateOf(TestSmsCoordinator.inFlightContacts().any { it in contactsList })
    }

    // Permissions state (individually requested; CAMERA is intentionally never requested here).
    var smsGranted by remember {
        mutableStateOf(context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED)
    }
    var locationGranted by remember {
        mutableStateOf(OnboardingStore.hasLocationPermission(context))
    }
    var notificationGranted by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            } else true
        )
    }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        smsGranted = granted
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        locationGranted = granted || OnboardingStore.hasLocationPermission(context)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationGranted = granted
        }
    }

    // Refresh permission and persisted SMS state on resume (e.g. returning from Settings).
    DisposableEffect(context) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                smsGranted = context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
                locationGranted = OnboardingStore.hasLocationPermission(context)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationGranted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                }
                testSmsStatuses = OnboardingStore.loadTestSmsStatuses(context, contactsList)
                isSendingTestSms = TestSmsCoordinator.inFlightContacts().any { it in contactsList }
            }
        }
        val lifecycleOwner = context as? androidx.lifecycle.LifecycleOwner
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Emergency Safety Onboarding (Stage $currentStage of 5)", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BentoCardBg, titleContentColor = BentoTextPrimary)
            )
        },
        containerColor = BentoBackground
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            LinearProgressIndicator(
                progress = { currentStage / 5f },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                color = BentoGreenPrimary,
                trackColor = BentoBorder,
            )

            when (currentStage) {
                1 -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BentoCardBg),
                        border = androidx.compose.foundation.BorderStroke(1.dp, BentoBorder),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Security, contentDescription = null, tint = BentoGreenPrimary, modifier = Modifier.size(32.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Text("Welcome to Netra Human Safety", color = BentoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = "This application provides emergency SOS tools, shake detection, and safety monitoring. Please note the following important limitations:",
                                color = BentoTextSecondary,
                                fontSize = 14.sp
                            )
                            BulletPoint("This app is NOT a replacement for emergency services (e.g. 112 / 911).")
                            BulletPoint("SMS delivery depends entirely on your cellular carrier and signal strength; delivery is not guaranteed.")
                            BulletPoint("All personal profiles and emergency contacts are stored securely and exclusively on this device.")
                        }
                    }
                }
                2 -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BentoCardBg),
                        border = androidx.compose.foundation.BorderStroke(1.dp, BentoBorder),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Required Permissions", color = BentoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("To function correctly in emergencies, Netra requires permission for SMS, Location, and Notifications. Please request each individually below.", color = BentoTextSecondary, fontSize = 13.sp)

                            PermissionActionRow(
                                title = "SMS Permission",
                                description = "Required to dispatch emergency SMS during an SOS event.",
                                isGranted = smsGranted,
                                onRequest = { smsPermissionLauncher.launch(Manifest.permission.SEND_SMS) }
                            )
                            PermissionActionRow(
                                title = "Location Permission",
                                description = "Required to include precise GPS coordinates in your emergency text messages.",
                                isGranted = locationGranted,
                                onRequest = { locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
                            )
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                PermissionActionRow(
                                    title = "Notification Permission",
                                    description = "Required to display ongoing monitoring and emergency warning alerts.",
                                    isGranted = notificationGranted,
                                    onRequest = { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                                )
                            }
                        }
                    }
                }
                3 -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BentoCardBg),
                        border = androidx.compose.foundation.BorderStroke(1.dp, BentoBorder),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Personal Profile", color = BentoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("Your profile info is included in emergency SMS messages so responders know who you are. Any existing Date of Birth is preserved separately.", color = BentoTextSecondary, fontSize = 13.sp)

                            OutlinedTextField(
                                value = nameInput,
                                onValueChange = { nameInput = it; profileError = null },
                                label = { Text("Full Name (Required)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )

                            OutlinedTextField(
                                value = ageInput,
                                onValueChange = { ageInput = it; profileError = null },
                                label = { Text("Age (Integer, e.g. 25)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )

                            OutlinedTextField(
                                value = bloodInput,
                                onValueChange = { bloodInput = it },
                                label = { Text("Blood Group (e.g. O+, A-) - Optional") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )

                            if (profileError != null) {
                                Text(profileError!!, color = BentoRed, fontSize = 12.sp)
                            }
                        }
                    }
                }
                4 -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BentoCardBg),
                        border = androidx.compose.foundation.BorderStroke(1.dp, BentoBorder),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Emergency Contacts (Minimum 3 Required)", color = BentoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("You must configure at least 3 and at most 5 trusted emergency contacts. Currently saved: ${contactsList.size}/5", color = if (contactsList.size >= 3) BentoGreenPrimary else BentoAmber, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = newContactInput,
                                    onValueChange = { newContactInput = it; contactError = null },
                                    label = { Text("Phone Number (+CountryCode...)") },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true
                                )
                                Button(
                                    onClick = {
                                        val cleaned = SosLogic.cleanNumber(newContactInput)
                                        if (cleaned == null) {
                                            contactError = "Invalid phone number (7-15 digits required)"
                                        } else if (contactsList.size >= SosLogic.MAX_CONTACTS) {
                                            contactError = "Maximum 5 contacts allowed"
                                        } else if (contactsList.contains(cleaned)) {
                                            contactError = "Contact already added"
                                        } else {
                                            try {
                                                if (SosStore.addContact(context, cleaned)) {
                                                    contactsList = SosStore.contacts(context)
                                                    testSmsStatuses = OnboardingStore.loadTestSmsStatuses(context, contactsList)
                                                    newContactInput = ""
                                                    contactError = null
                                                } else {
                                                    contactError = "Could not add contact"
                                                }
                                            } catch (e: Exception) {
                                                contactError = "Secure storage error: ${e.localizedMessage ?: "Keystore unavailable"}"
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = BentoGreenPrimary, contentColor = BentoBackground),
                                    modifier = Modifier.height(56.dp),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Add")
                                }
                            }

                            if (contactError != null) {
                                Text(contactError!!, color = BentoRed, fontSize = 12.sp)
                            }

                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Saved Contacts:", color = BentoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            if (contactsList.isEmpty()) {
                                Text("No emergency contacts added yet. Add at least 3 to proceed.", color = BentoTextMuted, fontSize = 12.sp)
                            } else {
                                contactsList.forEach { contactNum ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().background(BentoHeroCardBg, RoundedCornerShape(8.dp)).padding(8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(contactNum, color = BentoTextPrimary, fontSize = 14.sp)
                                        IconButton(onClick = {
                                            try {
                                                SosStore.removeContact(context, contactNum)
                                                contactsList = SosStore.contacts(context)
                                                OnboardingStore.clearContactTestSmsStatus(context, contactNum)
                                                testSmsStatuses = OnboardingStore.loadTestSmsStatuses(context, contactsList)
                                            } catch (e: Exception) {
                                                contactError = "Secure storage error: ${e.localizedMessage ?: "Keystore unavailable"}"
                                            }
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Remove contact", tint = BentoRed)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                5 -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BentoCardBg),
                        border = androidx.compose.foundation.BorderStroke(1.dp, BentoBorder),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Test SMS Verification Gate", color = BentoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("Each contact must return Android RESULT_OK (submitted to carrier). This does NOT confirm recipient delivery. Contacts already sent successfully are never resent on retry.", color = BentoTextSecondary, fontSize = 13.sp)

                            if (testSmsMessage != null) {
                                Surface(
                                    color = BentoHeroCardBg,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(testSmsMessage!!, color = BentoTextPrimary, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
                                }
                            }

                            contactsList.forEach { contact ->
                                val status = testSmsStatuses[contact] ?: OnboardingStore.getContactTestSmsStatus(context, contact)
                                Row(
                                    modifier = Modifier.fillMaxWidth().background(BentoHeroCardBg, RoundedCornerShape(8.dp)).padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(contact, color = BentoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(
                                        status.label,
                                        color = if (status.isSuccess) BentoGreenPrimary else BentoAmber,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            val pendingCount = TestSmsCoordinator.pendingContactsToSend(context, contactsList).size
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = { showTestSmsConfirm = true },
                                enabled = !isSendingTestSms && pendingCount > 0,
                                colors = ButtonDefaults.buttonColors(containerColor = BentoHeroCardBg, contentColor = BentoGreenPrimary),
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    when {
                                        isSendingTestSms -> "Sending Test SMS…"
                                        pendingCount == 0 && contactsList.isNotEmpty() -> "All Contacts Submitted (RESULT_OK)"
                                        else -> "Send Test SMS to $pendingCount Pending Contact(s)"
                                    },
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            if (showTestSmsConfirm) {
                AlertDialog(
                    onDismissRequest = { showTestSmsConfirm = false },
                    title = { Text("Confirm Test SMS Dispatch") },
                    text = { Text("Send a test SMS to each pending/failed emergency contact? Only contacts returning Android RESULT_OK are marked sent; recipient delivery is not confirmed. Already-sent contacts will be skipped.") },
                    confirmButton = {
                        TextButton(onClick = {
                            showTestSmsConfirm = false
                            if (!smsGranted) {
                                testSmsMessage = "Error: SMS permission not granted."
                                return@TextButton
                            }
                            isSendingTestSms = true
                            testSmsMessage = "Submitting test SMS to pending contact(s)…"

                            val started = TestSmsCoordinator.sendPending(
                                context = context,
                                contacts = contactsList,
                                onContactUpdate = { contact, status ->
                                    testSmsStatuses = testSmsStatuses + (contact to status)
                                },
                                onBatchComplete = { submittedCount, attemptedCount ->
                                    isSendingTestSms = false
                                    testSmsStatuses = OnboardingStore.loadTestSmsStatuses(context, contactsList)
                                    testSmsMessage = if (attemptedCount == 0) {
                                        "No pending contacts needed a test SMS."
                                    } else {
                                        "Submitted to carrier (delivery unconfirmed) for $submittedCount of $attemptedCount pending contact(s)."
                                    }
                                }
                            )
                            if (started == 0) {
                                isSendingTestSms = false
                            }
                        }) {
                            Text("Confirm")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showTestSmsConfirm = false }) {
                            Text("Cancel")
                        }
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (currentStage > 1) {
                    OutlinedButton(
                        onClick = { currentStage-- },
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Back")
                    }
                }

                Button(
                    onClick = {
                        if (currentStage == 3) {
                            val trimmedName = nameInput.trim()
                            val ageInt = ageInput.trim().toIntOrNull()
                            if (trimmedName.isBlank()) {
                                profileError = "Full name cannot be blank."
                                return@Button
                            }
                            if (ageInt == null || ageInt !in 1..120) {
                                profileError = "Please enter a valid age between 1 and 120."
                                return@Button
                            }
                            try {
                                SosStore.saveProfileWithAge(context, trimmedName, ageInput.trim(), bloodInput.trim())
                                profileError = null
                            } catch (e: Exception) {
                                profileError = "Secure storage error: ${e.localizedMessage ?: "Keystore unavailable"}"
                                return@Button
                            }
                        }
                        if (currentStage < 5) {
                            if (currentStage == 4 && contactsList.size < 3) {
                                Toast.makeText(context, "Minimum 3 emergency contacts required to proceed.", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            if (currentStage == 4) {
                                testSmsStatuses = OnboardingStore.loadTestSmsStatuses(context, contactsList)
                            }
                            currentStage++
                        } else {
                            val trimmedName = nameInput.trim()
                            val ageInt = ageInput.trim().toIntOrNull()
                            if (trimmedName.isBlank() || ageInt == null || ageInt !in 1..120) {
                                Toast.makeText(context, "Profile is incomplete or invalid.", Toast.LENGTH_LONG).show()
                                return@Button
                            }
                            if (contactsList.size < 3) {
                                Toast.makeText(context, "Minimum 3 emergency contacts required.", Toast.LENGTH_LONG).show()
                                return@Button
                            }
                            if (!smsGranted) {
                                Toast.makeText(context, "SMS permission is required for emergency protection.", Toast.LENGTH_LONG).show()
                                return@Button
                            }
                            if (!OnboardingStore.isTestSmsVerified(context)) {
                                Toast.makeText(context, "Each contact must return Android RESULT_OK on test SMS before finishing.", Toast.LENGTH_LONG).show()
                                return@Button
                            }
                            try {
                                SosStore.saveProfileWithAge(context, trimmedName, ageInput.trim(), bloodInput.trim())
                                OnboardingStore.setOnboardingComplete(context, true)
                                onOnboardingCompleted()
                            } catch (e: Exception) {
                                Toast.makeText(context, "Secure storage failure: cannot complete onboarding.", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BentoGreenPrimary, contentColor = BentoBackground),
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(if (currentStage == 5) "Finish & Enter App" else "Next", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun BulletPoint(text: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text("• ", color = BentoGreenPrimary, fontWeight = FontWeight.Bold)
        Text(text, color = BentoTextSecondary, fontSize = 13.sp)
    }
}

@Composable
fun PermissionActionRow(title: String, description: String, isGranted: Boolean, onRequest: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(BentoHeroCardBg, RoundedCornerShape(8.dp)).padding(10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = BentoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(description, color = BentoTextMuted, fontSize = 11.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (isGranted) {
            Text("Granted", color = BentoGreenPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        } else {
            Button(
                onClick = onRequest,
                colors = ButtonDefaults.buttonColors(containerColor = BentoGreenPrimary, contentColor = BentoBackground),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Grant", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
