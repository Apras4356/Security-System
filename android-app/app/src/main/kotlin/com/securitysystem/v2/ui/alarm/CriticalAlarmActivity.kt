package com.securitysystem.v2.ui.alarm

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.securitysystem.v2.SecuritySystemApp
import com.securitysystem.v2.alarm.AlarmAudioController
import com.securitysystem.v2.alarm.NotificationChannels
import com.securitysystem.v2.security.BiometricHelper
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CriticalAlarmActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Ensure screen wakes and displays above lock screen
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val app = application as SecuritySystemApp
        val settings = app.repository.settings.value
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "ALARM TRIGGERED"
        val reason = intent.getStringExtra(EXTRA_REASON) ?: "Critical security event detected!"
        val transportLabel = intent.getStringExtra(EXTRA_TRANSPORT) ?: "ALERT"
        val isTest = intent.getBooleanExtra(EXTRA_IS_TEST, false)
        val tsText = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

        AlarmAudioController.start(this, maxVolumeOverride = settings.maxAlarmVolumeOverride)

        setContent {
            var statusNote by remember { mutableStateOf<String?>(null) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF7F1D1D), Color(0xFF450A0A), Color(0xFF180707))
                        )
                    )
                    .safeDrawingPadding()
                    .padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .border(1.dp, Color(0x88FCA5A5), RoundedCornerShape(999.dp))
                                .background(Color(0x33EF4444), RoundedCornerShape(999.dp))
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (isTest) "DND-BYPASS TEST · $tsText" else "$transportLabel · $tsText",
                                color = Color(0xFFFECACA),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Spacer(Modifier.height(36.dp))

                        Box(
                            modifier = Modifier
                                .size(96.dp)
                                .background(Color(0x44EF4444), CircleShape)
                                .border(2.dp, Color(0xFFFCA5A5), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(52.dp)
                            )
                        }

                        Spacer(Modifier.height(24.dp))

                        Text(
                            text = title,
                            color = Color.White,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            lineHeight = 34.sp
                        )

                        Spacer(Modifier.height(12.dp))

                        Text(
                            text = reason,
                            color = Color(0xFFFEE2E2),
                            fontSize = 16.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 22.sp
                        )

                        statusNote?.let { note ->
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = note,
                                color = Color(0xFFFDE68A),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = { silenceAndFinish() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF7F1D1D)
                            )
                        ) {
                            Icon(Icons.Rounded.NotificationsOff, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(
                                text = if (isTest) "Stop Test & Close" else "Silence Phone Siren",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }

                        if (!isTest) {
                            Button(
                                onClick = {
                                    runProtectedAction(
                                        requireBio = settings.biometricForDisarm,
                                        title = "Stop House Alarm",
                                        subtitle = "Authenticate to silence Mouth speaker",
                                        onError = { statusNote = it }
                                    ) {
                                        lifecycleScope.launch {
                                            val r = app.repository.stopAlarm()
                                            if (r.isSuccess) silenceAndFinish()
                                            else statusNote = r.exceptionOrNull()?.message ?: "Failed to stop alarm"
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFEF4444),
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text("Stop House Alarm", fontWeight = FontWeight.SemiBold)
                            }

                            OutlinedButton(
                                onClick = {
                                    runProtectedAction(
                                        requireBio = settings.biometricForDisarm,
                                        title = "Disarm System",
                                        subtitle = "Authenticate to disarm your home",
                                        onError = { statusNote = it }
                                    ) {
                                        lifecycleScope.launch {
                                            val r = app.repository.disarm()
                                            if (r.isSuccess) silenceAndFinish()
                                            else statusNote = r.exceptionOrNull()?.message ?: "Failed to disarm"
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                                    brush = SolidColor(Color(0x99FECACA))
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                            ) {
                                Icon(Icons.Rounded.LockOpen, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text("Disarm System", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun runProtectedAction(
        requireBio: Boolean,
        title: String,
        subtitle: String,
        onError: (String) -> Unit,
        action: () -> Unit
    ) {
        if (requireBio && BiometricHelper.canAuthenticate(this)) {
            BiometricHelper.authenticate(
                activity = this,
                title = title,
                subtitle = subtitle,
                onSuccess = action,
                onError = onError
            )
        } else {
            action()
        }
    }

    private fun silenceAndFinish() {
        AlarmAudioController.stop()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NotificationChannels.NOTIF_ID_CRITICAL)
        finish()
    }

    override fun onDestroy() {
        AlarmAudioController.stop()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_REASON = "extra_reason"
        const val EXTRA_TRANSPORT = "extra_transport"
        const val EXTRA_IS_TEST = "extra_is_test"

        fun createIntent(
            context: Context,
            title: String,
            reason: String,
            transportLabel: String,
            isTest: Boolean
        ): Intent = Intent(context, CriticalAlarmActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_REASON, reason)
            putExtra(EXTRA_TRANSPORT, transportLabel)
            putExtra(EXTRA_IS_TEST, isTest)
        }
    }
}
