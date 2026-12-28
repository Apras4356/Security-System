package com.securitysystem.v2.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.securitysystem.v2.data.model.AppLanguage
import com.securitysystem.v2.data.model.AppSettings
import com.securitysystem.v2.data.model.SoundsResponseModel
import com.securitysystem.v2.ui.components.NordicCard
import com.securitysystem.v2.ui.components.StatusBadge
import com.securitysystem.v2.ui.i18n.UiStrings
import com.securitysystem.v2.ui.theme.LocalNordicColors

@Composable
fun SoundsScreen(
    soundsModel: SoundsResponseModel?,
    settings: AppSettings,
    busy: Boolean,
    s: UiStrings,
    onRefresh: () -> Unit,
    onSelect: (String) -> Unit,
    onTestSpeaker: () -> Unit,
    onDelete: (String) -> Unit,
    onOpenStudioWebView: () -> Unit
) {
    val c = LocalNordicColors.current
    LaunchedEffect(Unit) { onRefresh() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(s.soundsTitle, color = c.ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(s.soundsSubtitle, color = c.muted, fontSize = 12.sp)
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = c.ink)
            }
        }

        // Studio WebView Card for Custom Audio Upload / Trimming
        NordicCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = c.green, modifier = Modifier.size(28.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(s.openStudioTitle, color = c.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(s.openStudioDesc, color = c.muted, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onOpenStudioWebView,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.inkBtnBg, contentColor = c.inkBtnFg)
            ) {
                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(s.openStudioBtn, fontWeight = FontWeight.SemiBold)
            }
        }

        if (soundsModel != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(
                    text = "SYNC: ${soundsModel.mouthSyncStatus.uppercase()}",
                    fg = if (soundsModel.mouthSyncStatus == "synced") c.greenInk else c.amberInk,
                    bg = if (soundsModel.mouthSyncStatus == "synced") c.greenBg else c.amberBg,
                    border = if (soundsModel.mouthSyncStatus == "synced") c.greenBorder else c.amberBorder
                )
                if (soundsModel.fsUsedBytes != null && soundsModel.fsTotalBytes != null && soundsModel.fsTotalBytes > 0) {
                    Text(
                        text = "Flash ${soundsModel.fsUsedBytes / 1024}/${soundsModel.fsTotalBytes / 1024} KB",
                        color = c.dim,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            soundsModel.sounds.forEach { sound ->
                val isActive = sound.id == soundsModel.activeSoundId
                val displayName = if (settings.language == AppLanguage.EL && !sound.nameEl.isNullOrBlank()) sound.nameEl else sound.name

                NordicCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(displayName, color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${"%.1f".format(sound.durationSec)}s · ${sound.sizeBytes / 1024} KB · Peak ${"%.1f".format(sound.peakPercent)}%",
                                color = c.muted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        if (isActive) {
                            StatusBadge("ACTIVE", c.greenInk, c.greenBg, c.greenBorder, c.green)
                        } else if (sound.isBuiltin) {
                            StatusBadge("DEFAULT", c.muted, c.surfaceSubtle, c.border)
                        } else {
                            StatusBadge("CUSTOM", c.amberInk, c.amberBg, c.amberBorder)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!isActive) {
                            Button(
                                onClick = { onSelect(sound.id) },
                                enabled = !busy,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = c.inkBtnBg, contentColor = c.inkBtnFg)
                            ) {
                                Text(s.btnSetActive, fontSize = 12.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = onTestSpeaker,
                            enabled = !busy,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(s.btnTestSpeaker, fontSize = 12.sp)
                        }
                        if (!sound.isBuiltin) {
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { onDelete(sound.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = s.btnDelete, tint = c.red)
                            }
                        }
                    }
                }
            }
        } else {
            NordicCard {
                Text("Connect to Local Brain or Cloud Portal to manage sirens.", color = c.muted, fontSize = 13.sp)
            }
        }
    }
}
