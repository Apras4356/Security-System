package com.securitysystem.v2.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.securitysystem.v2.automation.WifiAutomationMonitor
import com.securitysystem.v2.data.model.AppLanguage
import com.securitysystem.v2.data.model.AppSettings
import com.securitysystem.v2.data.model.AutomationActionMode
import com.securitysystem.v2.data.model.ThemeMode
import com.securitysystem.v2.data.model.TransportPreference
import com.securitysystem.v2.ui.alarm.CriticalAlarmActivity
import com.securitysystem.v2.ui.components.NordicCard
import com.securitysystem.v2.ui.components.SectionLabel
import com.securitysystem.v2.ui.components.StatusBadge
import com.securitysystem.v2.ui.i18n.UiStrings
import com.securitysystem.v2.ui.theme.LocalNordicColors

@SuppressLint("MissingPermission")
@Composable
fun SettingsScreen(
    settings: AppSettings,
    busy: Boolean,
    s: UiStrings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onTestLan: (String, String, String) -> Unit,
    onCloudLogin: (String, String, String) -> Unit,
    onCloudLogout: () -> Unit
) {
    val ctx = LocalContext.current
    val c = LocalNordicColors.current

    var localHost by remember(settings.localHost) { mutableStateOf(settings.localHost) }
    var localUser by remember(settings.localUser) { mutableStateOf(settings.localUser) }
    var localPass by remember(settings.localPass) { mutableStateOf(settings.localPass) }

    var cloudUrl by remember(settings.cloudUrl) { mutableStateOf(settings.cloudUrl) }
    var cloudUser by remember(settings.cloudUsername) { mutableStateOf(settings.cloudUsername) }
    var cloudPass by remember { mutableStateOf("") }

    var ssidInput by remember(settings.homeWifiSsid) { mutableStateOf(settings.homeWifiSsid) }
    var latInput by remember(settings.homeLat) { mutableStateOf(if (settings.homeLat == 0.0) "" else settings.homeLat.toString()) }
    var lngInput by remember(settings.homeLng) { mutableStateOf(if (settings.homeLng == 0.0) "" else settings.homeLng.toString()) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Permissions are re-checked dynamically below */ }

    val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
    val dndGranted = nm.isNotificationPolicyAccessGranted
    val ignoringBattery = pm.isIgnoringBatteryOptimizations(ctx.packageName)
    val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else true
    val locGranted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val bgLocGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
    } else true
    val fullScreenGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        nm.canUseFullScreenIntent()
    } else true

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(s.settingsTitle, color = c.ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)

        // 1. Connections & Auto LAN <-> Cloud Switching
        NordicCard {
            SectionLabel(s.connSection)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    TransportPreference.AUTO to "Auto",
                    TransportPreference.LAN_ONLY to "LAN Only",
                    TransportPreference.CLOUD_ONLY to "Cloud Only"
                ).forEach { (pref, label) ->
                    FilterChip(
                        selected = settings.transportPreference == pref,
                        onClick = { onUpdateSettings { it.copy(transportPreference = pref) } },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text("Local Brain ESP32-S3 (LAN)", color = c.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            if (settings.discoveredLocalIp.isNotBlank()) {
                Text(
                    "Auto-discovered IP: ${settings.discoveredLocalIp}",
                    color = c.green,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            OutlinedTextField(
                value = localHost,
                onValueChange = { localHost = it },
                label = { Text("IP or Hostname (e.g. 192.168.1.50)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = localUser,
                    onValueChange = { localUser = it },
                    label = { Text("User") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = localPass,
                    onValueChange = { localPass = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = { onTestLan(localHost, localUser, localPass) },
                enabled = !busy && localHost.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save & Test Local Brain") }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = c.border)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Remote V2 Cloud Portal", color = c.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                if (settings.hasCloudSession) {
                    StatusBadge("SIGNED IN", c.greenInk, c.greenBg, c.greenBorder, c.green)
                }
            }
            if (settings.hasCloudSession) {
                Text(
                    "${settings.cloudUrl} · ${settings.cloudDisplayName} (${settings.cloudUserRole})",
                    color = c.muted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                OutlinedButton(onClick = onCloudLogout, modifier = Modifier.fillMaxWidth()) {
                    Text("Sign Out of Cloud Portal")
                }
            } else {
                OutlinedTextField(
                    value = cloudUrl,
                    onValueChange = { cloudUrl = it },
                    label = { Text("Portal URL (https://...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cloudUser,
                    onValueChange = { cloudUser = it },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cloudPass,
                    onValueChange = { cloudPass = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = { onCloudLogin(cloudUrl, cloudUser, cloudPass) },
                    enabled = !busy && cloudUrl.isNotBlank() && cloudUser.isNotBlank() && cloudPass.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = c.inkBtnBg, contentColor = c.inkBtnFg)
                ) { Text("Sign In to Cloud Portal") }
            }
        }

        // 2. Background Guard & DND-Bypass Alert
        NordicCard {
            SectionLabel(s.guardSection)
            Spacer(Modifier.height(6.dp))
            ToggleLine("Background Monitoring Service", settings.guardServiceEnabled) { v ->
                onUpdateSettings { it.copy(guardServiceEnabled = v) }
            }
            ToggleLine("DND-Bypass Critical Alarm Screen", settings.dndBypassEnabled) { v ->
                onUpdateSettings { it.copy(dndBypassEnabled = v) }
            }
            ToggleLine("Force Max Alarm Volume", settings.maxAlarmVolumeOverride) { v ->
                onUpdateSettings { it.copy(maxAlarmVolumeOverride = v) }
            }
            ToggleLine("Alert if Armed Brain Goes Offline", settings.alertOnArmedOffline) { v ->
                onUpdateSettings { it.copy(alertOnArmedOffline = v) }
            }

            Spacer(Modifier.height(6.dp))
            Text("Armed poll interval: ${settings.pollIntervalArmedSec}s", color = c.muted, fontSize = 12.sp)
            Slider(
                value = settings.pollIntervalArmedSec.toFloat(),
                onValueChange = { v -> onUpdateSettings { it.copy(pollIntervalArmedSec = v.toInt()) } },
                valueRange = 3f..30f
            )

            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        val perms = mutableListOf<String>()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) perms.add(Manifest.permission.POST_NOTIFICATIONS)
                        perms.add(Manifest.permission.ACCESS_FINE_LOCATION)
                        permissionLauncher.launch(perms.toTypedArray())
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(if (notifGranted && locGranted) "Perms OK" else "Grant Perms", fontSize = 11.sp) }

                OutlinedButton(
                    onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(if (dndGranted) "DND OK" else "Allow DND", fontSize = 11.sp) }

                OutlinedButton(
                    onClick = {
                        val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:${ctx.packageName}")
                        }
                        runCatching { ctx.startActivity(i) }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(if (ignoringBattery) "Battery OK" else "Battery", fontSize = 11.sp) }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        val i = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                            data = Uri.parse("package:${ctx.packageName}")
                        }
                        runCatching { ctx.startActivity(i) }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (fullScreenGranted) "Full-Screen Alarm Intent: Allowed" else "Allow Full-Screen Alarm Intent",
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    val intent = CriticalAlarmActivity.createIntent(
                        context = ctx,
                        title = "TEST CRITICAL ALERT",
                        reason = "This verifies lock-screen wake, USAGE_ALARM siren, and vibration.",
                        transportLabel = "TEST",
                        isTest = true
                    )
                    ctx.startActivity(intent)
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.red, contentColor = androidx.compose.ui.graphics.Color.White)
            ) { Text(s.testAlarmBtn, fontWeight = FontWeight.SemiBold) }
        }

        // 3. Biometrics
        NordicCard {
            SectionLabel(s.bioSection)
            Spacer(Modifier.height(6.dp))
            ToggleLine("Require Biometric for Disarm & Stop", settings.biometricForDisarm) { v ->
                onUpdateSettings { it.copy(biometricForDisarm = v) }
            }
            ToggleLine("Require Biometric for Panic Alarm", settings.biometricForPanic) { v ->
                onUpdateSettings { it.copy(biometricForPanic = v) }
            }
        }

        // 4. Home Wi-Fi & GPS Geofencing
        NordicCard {
            SectionLabel(s.autoSection)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = settings.automationActionMode == AutomationActionMode.ASK_NOTIFICATION,
                    onClick = { onUpdateSettings { it.copy(automationActionMode = AutomationActionMode.ASK_NOTIFICATION) } },
                    label = { Text("Ask Notification (Safe)", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = settings.automationActionMode == AutomationActionMode.AUTO_EXECUTE,
                    onClick = { onUpdateSettings { it.copy(automationActionMode = AutomationActionMode.AUTO_EXECUTE) } },
                    label = { Text("Auto Execute", fontSize = 11.sp) }
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = c.border)
            ToggleLine("Home Wi-Fi Trigger", settings.wifiAutoEnabled) { v ->
                onUpdateSettings { it.copy(wifiAutoEnabled = v) }
            }
            OutlinedTextField(
                value = ssidInput,
                onValueChange = { ssidInput = it },
                label = { Text("Home Wi-Fi SSID") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                OutlinedButton(
                    onClick = {
                        val cur = WifiAutomationMonitor.currentWifiSsid(ctx)
                        if (!cur.isNullOrBlank()) {
                            ssidInput = cur
                            onUpdateSettings { it.copy(homeWifiSsid = cur) }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Use Current Wi-Fi", fontSize = 11.sp) }
                Button(
                    onClick = { onUpdateSettings { it.copy(homeWifiSsid = ssidInput.trim()) } },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = c.inkBtnBg, contentColor = c.inkBtnFg)
                ) { Text("Save SSID", fontSize = 11.sp) }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = c.border)
            ToggleLine("GPS Geofence Trigger", settings.geofenceEnabled) { v ->
                onUpdateSettings { it.copy(geofenceEnabled = v) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = latInput,
                    onValueChange = { latInput = it },
                    label = { Text("Latitude") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = lngInput,
                    onValueChange = { lngInput = it },
                    label = { Text("Longitude") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Text("Radius: ${settings.geofenceRadiusMeters.toInt()} m", color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            Slider(
                value = settings.geofenceRadiusMeters,
                onValueChange = { r -> onUpdateSettings { it.copy(geofenceRadiusMeters = r) } },
                valueRange = 75f..500f
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        if (locGranted) {
                            runCatching {
                                LocationServices.getFusedLocationProviderClient(ctx).lastLocation
                                    .addOnSuccessListener { loc ->
                                        if (loc != null) {
                                            latInput = "%.6f".format(loc.latitude)
                                            lngInput = "%.6f".format(loc.longitude)
                                            onUpdateSettings { it.copy(homeLat = loc.latitude, homeLng = loc.longitude) }
                                        }
                                    }
                            }
                        } else {
                            permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Use Current GPS", fontSize = 11.sp) }
                Button(
                    onClick = {
                        val la = latInput.toDoubleOrNull() ?: 0.0
                        val ln = lngInput.toDoubleOrNull() ?: 0.0
                        onUpdateSettings { it.copy(homeLat = la, homeLng = ln) }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = c.inkBtnBg, contentColor = c.inkBtnFg)
                ) { Text("Save Fence", fontSize = 11.sp) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        if (!locGranted) {
                            permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
                        } else {
                            permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (bgLocGranted) "Background Location: Allowed" else "Allow Background Location (Geofence)",
                        fontSize = 11.sp
                    )
                }
            }
        }

        // 5. Appearance & Language
        NordicCard {
            SectionLabel(s.appearanceSection)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark").forEach { (m, lbl) ->
                    FilterChip(
                        selected = settings.themeMode == m,
                        onClick = { onUpdateSettings { it.copy(themeMode = m) } },
                        label = { Text(lbl, fontSize = 12.sp) }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = settings.language == AppLanguage.EN,
                    onClick = { onUpdateSettings { it.copy(language = AppLanguage.EN) } },
                    label = { Text("English", fontSize = 12.sp) }
                )
                FilterChip(
                    selected = settings.language == AppLanguage.EL,
                    onClick = { onUpdateSettings { it.copy(language = AppLanguage.EL) } },
                    label = { Text("Ελληνικά", fontSize = 12.sp) }
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ToggleLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalNordicColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = c.ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
