package com.securitysystem.v2.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.securitysystem.v2.data.model.AppSettings
import com.securitysystem.v2.data.model.ConnectionDiagnostics
import com.securitysystem.v2.data.model.EventLogItem
import com.securitysystem.v2.data.model.TransportMode
import com.securitysystem.v2.data.model.UnifiedSystemState
import com.securitysystem.v2.ui.components.KpiTile
import com.securitysystem.v2.ui.components.NordicCard
import com.securitysystem.v2.ui.components.SectionLabel
import com.securitysystem.v2.ui.components.TransportBadge
import com.securitysystem.v2.ui.i18n.UiStrings
import com.securitysystem.v2.ui.theme.LocalNordicColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    state: UnifiedSystemState?,
    settings: AppSettings,
    diagnostics: ConnectionDiagnostics,
    recentLogs: List<EventLogItem>,
    busy: Boolean,
    s: UiStrings,
    onRefresh: () -> Unit,
    onArm: (Int) -> Unit,
    onDisarm: () -> Unit,
    onStopAlarm: () -> Unit,
    onPanic: () -> Unit,
    onToggleSensor: (String, Boolean) -> Unit,
    onIrCommand: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val c = LocalNordicColors.current
    var showPanicConfirm by remember { mutableStateOf(false) }
    var showIrDialog by remember { mutableStateOf(false) }
    var selectedDelay by remember(settings.armDelaySec) { mutableIntStateOf(settings.armDelaySec) }

    val scroll = rememberScrollState()
    val hero = when {
        !settings.isConfigured -> Triple(s.statusNotConfigured, c.surfaceSubtle, c.borderStrong) to c.muted
        state == null || !state.isOnline -> Triple(s.statusOffline, c.surfaceSubtle, c.borderStrong) to c.muted
        state.alarmActive -> Triple(s.statusAlarm, c.redBg, c.redBorder) to c.redInk
        state.jammingDetected -> Triple(s.statusJamming, c.redBg, c.redBorder) to c.redInk
        state.armed -> Triple(s.statusArmed, c.greenBg, c.greenBorder) to c.greenInk
        else -> Triple(s.statusDisarmed, c.amberBg, c.amberBorder) to c.amberInk
    }

    val (heroStyle, heroFg) = hero
    val (heroTitle, heroBg, heroBorder) = heroStyle

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(s.appName, color = c.ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = if (state?.localIp?.isNotBlank() == true) state.localIp else "V2 Companion",
                    color = c.muted,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.clickable(onClick = onOpenSettings)) {
                    TransportBadge(state?.transport ?: diagnostics.activeTransport)
                }
                IconButton(onClick = onRefresh, enabled = !busy) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = c.ink)
                }
            }
        }

        // Status Hero Banner
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(heroBg, RoundedCornerShape(14.dp))
                .border(1.dp, heroBorder, RoundedCornerShape(14.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(heroTitle, color = heroFg, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                text = when {
                    !settings.isConfigured -> "Open Settings to enter your Local Brain IP or sign in to the Cloud Portal."
                    diagnostics.lastError != null && state?.isOnline != true -> diagnostics.lastError
                    state?.alarmActive == true -> state.alarmReason.ifBlank { "Alarm active on Mouth speaker." }
                    state?.jammingDetected == true -> state.jammingReason.ifBlank { "Deauth flood / RF blackout detected." }
                    state?.armed == true -> "CSI radar, perimeter sensors & RF shield watching."
                    else -> "Ready to arm. Choose delay or tap Arm."
                },
                color = c.ink.copy(alpha = 0.85f),
                fontSize = 13.sp
            )

            if (!settings.isConfigured) {
                Button(
                    onClick = onOpenSettings,
                    colors = ButtonDefaults.buttonColors(containerColor = c.inkBtnBg, contentColor = c.inkBtnFg),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Configure Connection")
                }
            } else {
                // Delay Chips
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("${s.armDelay}:", color = c.muted, fontSize = 12.sp)
                    listOf(5, 10, 30).forEach { sec ->
                        FilterChip(
                            selected = selectedDelay == sec,
                            onClick = { selectedDelay = sec },
                            label = { Text("${sec}s", fontSize = 11.sp, fontFamily = FontFamily.Monospace) }
                        )
                    }
                }

                // Main Action Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onArm(selectedDelay) },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.green, contentColor = androidx.compose.ui.graphics.Color.White)
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(s.btnArm, fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = onDisarm,
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.inkBtnBg, contentColor = c.inkBtnFg)
                    ) {
                        Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(s.btnDisarm, fontWeight = FontWeight.Bold)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state?.alarmActive == true) {
                        OutlinedButton(
                            onClick = onStopAlarm,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(s.btnStopAlarm)
                        }
                    }

                    OutlinedButton(
                        onClick = { showPanicConfirm = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(brush = SolidColor(c.redBorder)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = c.red)
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(s.btnPanic, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Sensor Toggles
        NordicCard {
            SectionLabel(s.sensorsTitle)
            Spacer(Modifier.height(6.dp))
            val canToggle = state?.transport == TransportMode.LAN || state?.userRole == "admin"
            val sens = state?.sensors
            SensorRow(s.sensorLaser, sens?.laserEnabled ?: true, canToggle) { onToggleSensor("laser", it) }
            HorizontalDivider(color = c.border)
            SensorRow(s.sensorSmoke, sens?.smokeEnabled ?: true, canToggle) { onToggleSensor("smoke", it) }
            HorizontalDivider(color = c.border)
            SensorRow(s.sensorWifi, sens?.wifiDetectionEnabled ?: true, canToggle) { onToggleSensor("wifi", it) }
            HorizontalDivider(color = c.border)
            SensorRow(s.sensorJamming, sens?.jammingDetectionEnabled ?: true, canToggle) { onToggleSensor("jamming", it) }
        }

        // Telemetry Grid
        SectionLabel(s.telemetryTitle)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KpiTile(
                label = s.gateBattery,
                value = if ((state?.outsideBatteryV ?: 0f) > 0f) "${state?.outsideBatteryPct}%" else "—",
                sub = if ((state?.outsideBatteryV ?: 0f) > 0f) "${"%.2f".format(state?.outsideBatteryV)}V" else "Waiting",
                modifier = Modifier.weight(1f)
            )
            KpiTile(
                label = s.mouthSpeaker,
                value = if (state?.mouthBtConnected == true) "BT ON" else "Standby",
                valueColor = if (state?.mouthBtConnected == true) c.green else c.muted,
                sub = state?.mouthSyncStatus ?: "—",
                modifier = Modifier.weight(1f)
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KpiTile(
                label = s.deauthFrames,
                value = "${state?.deauthCount ?: 0}",
                valueColor = if ((state?.deauthCount ?: 0) >= 6) c.red else c.ink,
                modifier = Modifier.weight(1f)
            )
            KpiTile(
                label = s.radarNode,
                value = if (state?.radarOnline == true) {
                    if ((state.radarHz) > 0) "${state.radarHz} Hz" else "Online"
                } else "Offline",
                valueColor = if (state?.radarOnline == true) c.green else c.amber,
                modifier = Modifier.weight(1f)
            )
        }

        // LAN-only Deep Hardware Telemetry
        if (state?.transport == TransportMode.LAN) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KpiTile(label = s.gasAdc, value = "${state.gasValue ?: 0}", modifier = Modifier.weight(1f))
                KpiTile(
                    label = s.laserBeam,
                    value = if (state.laserTripped == true) "TRIPPED" else "Clear",
                    valueColor = if (state.laserTripped == true) c.red else c.green,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KpiTile(
                    label = s.wifiSignal,
                    value = "${state.wifiRssi ?: 0} dBm",
                    sub = "Ch ${state.wifiChannel ?: 0}",
                    modifier = Modifier.weight(1f)
                )
                KpiTile(
                    label = s.freeHeap,
                    value = "${((state.freeHeapBytes ?: 0L) / 1024L)} KB",
                    sub = formatUptime(state.uptimeSec ?: 0L),
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedButton(
                onClick = { showIrDialog = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Rounded.SettingsRemote, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(s.irRemoteBtn, fontWeight = FontWeight.SemiBold)
            }
        }

        // CSI Meter Card
        NordicCard {
            val score = state?.csiScore ?: 0f
            val thr = (state?.csiThreshold ?: 0.85f).coerceAtLeast(0.1f)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SectionLabel(s.csiDisturbance)
                Text(
                    text = "${"%.2f".format(score)} / ${"%.2f".format(thr)}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = c.ink,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { (score / thr).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (score >= thr) c.red else if (score >= thr * 0.65f) c.amber else c.green,
                trackColor = c.surfaceSubtle
            )
        }

        // Recent Events
        if (recentLogs.isNotEmpty()) {
            NordicCard {
                SectionLabel(s.recentEvents)
                Spacer(Modifier.height(6.dp))
                recentLogs.take(5).forEachIndexed { idx, log ->
                    if (idx > 0) HorizontalDivider(color = c.border)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(log.event, color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            if (log.details.isNotBlank()) {
                                Text(log.details, color = c.muted, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                        Text(
                            text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(log.ts)),
                            color = c.dim,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }

    if (showPanicConfirm) {
        AlertDialog(
            onDismissRequest = { showPanicConfirm = false },
            title = { Text(s.confirmPanicTitle) },
            text = { Text(s.confirmPanicBody) },
            confirmButton = {
                Button(
                    onClick = {
                        showPanicConfirm = false
                        onPanic()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = c.red, contentColor = androidx.compose.ui.graphics.Color.White)
                ) {
                    Text(s.triggerNow)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPanicConfirm = false }) { Text(s.cancel) }
            }
        )
    }

    if (showIrDialog) {
        AlertDialog(
            onDismissRequest = { showIrDialog = false },
            title = { Text(s.irRemoteBtn) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    IrRow("Power" to "power", "Mute" to "mute", onIrCommand)
                    IrRow("Vol -" to "voldown", "Vol +" to "volup", onIrCommand)
                    IrRow("PC In" to "pcin", "BT In" to "btin", onIrCommand)
                    Button(
                        onClick = { onIrCommand("playpause") },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = c.green, contentColor = androidx.compose.ui.graphics.Color.White)
                    ) { Text("Play / Pause") }
                }
            },
            confirmButton = {
                TextButton(onClick = { showIrDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SensorRow(label: String, checked: Boolean, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    val c = LocalNordicColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = c.ink, fontSize = 14.sp)
        Switch(checked = checked, onCheckedChange = onToggle, enabled = enabled)
    }
}

@Composable
private fun IrRow(left: Pair<String, String>, right: Pair<String, String>, onCmd: (String) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { onCmd(left.second) }, modifier = Modifier.weight(1f)) {
            Text(left.first)
        }
        OutlinedButton(onClick = { onCmd(right.second) }, modifier = Modifier.weight(1f)) {
            Text(right.first)
        }
    }
}

private fun formatUptime(sec: Long): String {
    val h = sec / 3600
    val m = (sec % 3600) / 60
    return "${h}h ${m}m"
}
