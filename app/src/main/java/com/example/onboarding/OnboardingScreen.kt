package com.example.onboarding

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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

    // Profile state
    var nameInput by remember { mutableStateOf(SosStore.name(context)) }
    var dobInput by remember { mutableStateOf(SosStore.dob(context)) }
    var bloodInput by remember { mutableStateOf(SosStore.blood(context)) }

    // Contacts state
    var contactsList by remember { mutableStateOf(SosStore.contacts(context)) }
    var newContactInput by remember { mutableStateOf("") }
    var contactError by remember { mutableStateOf<String?>(null) }

    // Test SMS state
    var testSmsStatus by remember { mutableStateOf<String?>(null) }
    var testSmsSent by remember { mutableStateOf(false) }

    // Permissions state
    var smsGranted by remember {
        mutableStateOf(context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED)
    }
    var locationGranted by remember {
        mutableStateOf(
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    var notificationGranted by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            } else true
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        smsGranted = results[Manifest.permission.SEND_SMS] ?: smsGranted
        locationGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] ?: locationGranted || results[Manifest.permission.ACCESS_COARSE_LOCATION] ?: locationGranted
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationGranted = results[Manifest.permission.POST_NOTIFICATIONS] ?: notificationGranted
        }
    }

    val readinessState = remember(contactsList, smsGranted, locationGranted) {
        ReadinessEngine.evaluate(context)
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
            // Stage Indicator Progress
            LinearProgressIndicator(
                progress = { currentStage / 5f },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                color = BentoGreenPrimary,
                trackColor = BentoBorder,
            )

            when (currentStage) {
                1 -> {
                    // Stage 1: Introduction and limitations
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
                    // Stage 2: Permission explanation and requests
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BentoCardBg),
                        border = androidx.compose.foundation.BorderStroke(1.dp, BentoBorder),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Required Permissions", color = BentoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("To function correctly in emergencies, Netra requires permission for SMS, Location, and Notifications. Camera access is optional.", color = BentoTextSecondary, fontSize = 13.sp)

                            PermissionRow("SMS Permission", "Required to dispatch emergency SMS to your saved contacts during an SOS event.", smsGranted)
                            PermissionRow("Location Permission", "Required to include precise GPS coordinates in your emergency text messages.", locationGranted)
                            PermissionRow("Notification Permission", "Required to display ongoing monitoring and emergency warning alerts.", notificationGranted)

                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    val perms = mutableListOf(
                                        Manifest.permission.SEND_SMS,
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        perms.add(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    permissionLauncher.launch(perms.toTypedArray())
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = BentoGreenPrimary, contentColor = BentoBackground),
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Grant Required Permissions", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                3 -> {
                    // Stage 3: Personal profile
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BentoCardBg),
                        border = androidx.compose.foundation.BorderStroke(1.dp, BentoBorder),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Personal Profile", color = BentoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("Your profile info is included in emergency SMS messages so responders know who you are.", color = BentoTextSecondary, fontSize = 13.sp)

                            OutlinedTextField(
                                value = nameInput,
                                onValueChange = { nameInput = it },
                                label = { Text("Full Name") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )

                            OutlinedTextField(
                                value = dobInput,
                                onValueChange = { dobInput = it },
                                label = { Text("Date of Birth (YYYY-MM-DD)") },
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
                        }
                    }
                }
                4 -> {
                    // Stage 4: Emergency contact configuration (Min 3, Max 5)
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
                                            if (SosStore.addContact(context, cleaned)) {
                                                contactsList = SosStore.contacts(context)
                                                newContactInput = ""
                                                contactError = null
                                            } else {
                                                contactError = "Could not add contact"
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
                                            SosStore.removeContact(context, contactNum)
                                            contactsList = SosStore.contacts(context)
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
                    // Stage 5: Protection readiness summary & Test SMS workflow
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BentoCardBg),
                        border = androidx.compose.foundation.BorderStroke(1.dp, BentoBorder),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Protection Readiness Summary", color = BentoTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            
                            val statusColor = if (readinessState.isReady) BentoGreenPrimary else BentoAmber
                            Text("Status: ${readinessState.title}", color = statusColor, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text(readinessState.description, color = BentoTextSecondary, fontSize = 13.sp)

                            Divider(color = BentoBorder)

                            Text("Test SMS Workflow", color = BentoTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text("Verify your SMS configuration before activating live protection. Test messages are clearly marked as tests and will not trigger an emergency response.", color = BentoTextSecondary, fontSize = 12.sp)

                            if (testSmsStatus != null) {
                                Surface(
                                    color = BentoHeroCardBg,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(testSmsStatus!!, color = BentoTextPrimary, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
                                }
                            }

                            Button(
                                onClick = {
                                    if (contactsList.isEmpty()) {
                                        testSmsStatus = "Error: No contacts configured to test."
                                        return@Button
                                    }
                                    if (!smsGranted) {
                                        testSmsStatus = "Error: SMS permission not granted."
                                        return@Button
                                    }
                                    try {
                                        val smsManager = context.getSystemService(SmsManager::class.java)
                                        val testBody = "TEST ONLY - Netra Human Safety: This is a test message. No emergency. Delivery unconfirmed."
                                        var sentCount = 0
                                        contactsList.forEach { num ->
                                            try {
                                                smsManager.sendTextMessage(num, null, testBody, null, null)
                                                sentCount++
                                            } catch (e: Exception) {
                                                // ignore individual failures
                                            }
                                        }
                                        testSmsSent = true
                                        testSmsStatus = "Test SMS dispatched to $sentCount contact(s). Note: Cellular network delivery and recipient reading are NOT confirmed by Android."
                                    } catch (e: Exception) {
                                        testSmsStatus = "Failed to dispatch test SMS: ${e.localizedMessage}"
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = BentoHeroCardBg, contentColor = BentoGreenPrimary),
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Send Test SMS", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Navigation Buttons between stages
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
                        // Save profile on stage 3 transition
                        if (currentStage == 3) {
                            SosStore.saveProfile(context, nameInput, dobInput, bloodInput)
                        }
                        if (currentStage < 5) {
                            // Validate before moving from stage 4 (contacts)
                            if (currentStage == 4 && contactsList.size < 3) {
                                Toast.makeText(context, "Minimum 3 contacts required to proceed.", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            currentStage++
                        } else {
                            // Final validation and completion
                            if (contactsList.size < 3) {
                                Toast.makeText(context, "Minimum 3 emergency contacts required.", Toast.LENGTH_LONG).show()
                                return@Button
                            }
                            if (!smsGranted) {
                                Toast.makeText(context, "SMS permission is required for emergency protection.", Toast.LENGTH_LONG).show()
                                return@Button
                            }
                            SosStore.saveProfile(context, nameInput, dobInput, bloodInput)
                            OnboardingStore.setOnboardingComplete(context, true)
                            onOnboardingCompleted()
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
fun PermissionRow(title: String, description: String, isGranted: Boolean) {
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
        Text(
            if (isGranted) "Granted" else "Needed",
            color = if (isGranted) BentoGreenPrimary else BentoAmber,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
