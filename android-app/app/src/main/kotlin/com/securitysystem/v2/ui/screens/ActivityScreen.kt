package com.securitysystem.v2.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.securitysystem.v2.data.model.EventLogItem
import com.securitysystem.v2.data.model.RfAnalyticsData
import com.securitysystem.v2.data.model.RfScanResult
import com.securitysystem.v2.ui.components.NordicCard
import com.securitysystem.v2.ui.components.SectionLabel
import com.securitysystem.v2.ui.components.StatusBadge
import com.securitysystem.v2.ui.i18n.UiStrings
import com.securitysystem.v2.ui.theme.LocalNordicColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ActivityScreen(
    logs: List<EventLogItem>,
    rfAnalytics: RfAnalyticsData?,
    rfScan: RfScanResult?,
    rfScanning: Boolean,
    s: UiStrings,
    onLoadLogs: (String) -> Unit,
    onLoadRf: () -> Unit,
    onRunScan: () -> Unit,
    onOpenLocalTool: (String, String) -> Unit
) {
    val c = LocalNordicColors.current
    var subTab by remember { mutableIntStateOf(0) }
    var severityFilter by remember { mutableStateOf("all") }

    LaunchedEffect(subTab, severityFilter) {
        if (subTab == 0) onLoadLogs(severityFilter)
        else onLoadRf()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(s.activityTitle, color = c.ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = subTab == 0,
                onClick = { subTab = 0 },
                label = { Text(s.tabLogs) }
            )
            FilterChip(
                selected = subTab == 1,
                onClick = { subTab = 1 },
                label = { Text(s.tabRfTools) }
            )
        }

        if (subTab == 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "All", "critical" to "Critical", "warn" to "Warn", "info" to "Info").forEach { (key, label) ->
                    FilterChip(
                        selected = severityFilter == key,
                        onClick = { severityFilter = key },
                        label = { Text(label, fontSize = 11.sp) }
                    )
                }
            }

            NordicCard {
                if (logs.isEmpty()) {
                    Text(s.noEvents, color = c.muted, fontSize = 13.sp)
                } else {
                    logs.forEachIndexed { idx, log ->
                        if (idx > 0) HorizontalDivider(color = c.border)
                        val (fg, bg, bd) = when (log.severity) {
                            "critical" -> Triple(c.redInk, c.redBg, c.redBorder)
                            "warn" -> Triple(c.amberInk, c.amberBg, c.amberBorder)
                            else -> Triple(c.muted, c.surfaceSubtle, c.border)
                        }
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusBadge(log.severity.uppercase(), fg, bg, bd)
                                Text(
                                    text = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date(log.ts)),
                                    color = c.dim,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(log.event, color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            if (log.details.isNotBlank()) {
                                Text(log.details, color = c.muted, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        } else {
            // RF Deauth Timeline Chart (Native Compose Canvas)
            NordicCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SectionLabel(s.rfTimelineTitle)
                    Text("THR ${rfAnalytics?.threshold ?: 12}/3s", color = c.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
                Spacer(Modifier.height(10.dp))
                val dh = rfAnalytics?.deauthHist ?: emptyList()
                val ah = rfAnalytics?.disassocHist ?: emptyList()
                val thr = (rfAnalytics?.threshold ?: 12).coerceAtLeast(1)
                val barAmber = c.amber
                val barRed = c.red
                val barBlue = Color(0xFF3B82F6)
                val bgCol = c.surfaceSubtle

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .background(bgCol, RoundedCornerShape(8.dp))
                        .padding(6.dp)
                ) {
                    val count = maxOf(dh.size, ah.size, 1)
                    var maxV = thr * 1.4f
                    for (i in 0 until count) {
                        val v = (dh.getOrNull(i) ?: 0) + (ah.getOrNull(i) ?: 0) + 2
                        if (v > maxV) maxV = v.toFloat()
                    }
                    val bw = size.width / count
                    for (i in 0 until count) {
                        val d = dh.getOrNull(i) ?: 0
                        val a = ah.getOrNull(i) ?: 0
                        val tot = d + a
                        if (tot == 0) continue
                        val x = i * bw
                        val dH = (d / maxV) * size.height
                        val aH = (a / maxV) * size.height
                        if (d > 0) {
                            drawRect(
                                color = if (tot >= thr) barRed else barAmber,
                                topLeft = Offset(x, size.height - dH),
                                size = Size(maxOf(2f, bw - 1.5f), dH)
                            )
                        }
                        if (a > 0) {
                            drawRect(
                                color = barBlue,
                                topLeft = Offset(x, size.height - dH - aH),
                                size = Size(maxOf(2f, bw - 1.5f), aH)
                            )
                        }
                    }
                    val thrY = size.height - (thr / maxV) * size.height
                    drawLine(
                        color = barRed,
                        start = Offset(0f, thrY),
                        end = Offset(size.width, thrY),
                        strokeWidth = 2f
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (rfAnalytics != null) {
                        "Deauth/3s: ${rfAnalytics.deauthWindow} · Disassoc/3s: ${rfAnalytics.disassocWindow} · Disconnects: ${rfAnalytics.disconnects}"
                    } else {
                        "Connect on Home Wi-Fi to stream live 802.11 RF telemetry."
                    },
                    color = c.muted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            // 2.4 GHz Channel Occupancy Scan
            NordicCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionLabel(s.rfScanTitle)
                    Button(
                        onClick = onRunScan,
                        enabled = !rfScanning,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.inkBtnBg, contentColor = c.inkBtnFg)
                    ) {
                        Text(if (rfScanning) "Scanning…" else s.scanBtn, fontSize = 12.sp)
                    }
                }
                if (rfScan != null) {
                    Spacer(Modifier.height(10.dp))
                    val barGreen = c.green
                    val barRed = c.red
                    val barIdle = c.border
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(90.dp)
                    ) {
                        val chs = rfScan.channels
                        val maxC = (chs.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1)
                        val bw = size.width / 13f
                        chs.forEachIndexed { idx, ch ->
                            val bh = if (ch.count == 0) 6f else (ch.count.toFloat() / maxC) * (size.height - 8f)
                            drawRect(
                                color = when {
                                    ch.count >= 3 -> barRed
                                    ch.count >= 1 -> barGreen
                                    else -> barIdle
                                },
                                topLeft = Offset(idx * bw + 4f, size.height - bh),
                                size = Size(maxOf(8f, bw - 8f), bh)
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${rfScan.aps.size} neighboring APs detected on 2.4 GHz.",
                        color = c.muted,
                        fontSize = 11.sp
                    )
                }
            }

            // Quick Local Brain WebView Tools
            NordicCard {
                SectionLabel(s.localToolsTitle)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onOpenLocalTool("/radar", "3D CSI Radar") }, modifier = Modifier.weight(1f)) {
                            Text("3D CSI Radar", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { onOpenLocalTool("/jamming", "RF Workbench") }, modifier = Modifier.weight(1f)) {
                            Text("RF Workbench", fontSize = 12.sp)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onOpenLocalTool("/cards", "RFID Cards") }, modifier = Modifier.weight(1f)) {
                            Text("RFID Cards", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { onOpenLocalTool("/zones", "Access Zones") }, modifier = Modifier.weight(1f)) {
                            Text("Zones", fontSize = 12.sp)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onOpenLocalTool("/settings", "Brain Setup") }, modifier = Modifier.weight(1f)) {
                            Text("Brain Setup", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { onOpenLocalTool("/ota", "OTA Firmware") }, modifier = Modifier.weight(1f)) {
                            Text("OTA Update", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
