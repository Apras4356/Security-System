package com.securitysystem.v2

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.securitysystem.v2.data.model.TransportMode
import com.securitysystem.v2.security.BiometricHelper
import com.securitysystem.v2.ui.MainViewModel
import com.securitysystem.v2.ui.i18n.stringsFor
import com.securitysystem.v2.ui.screens.ActivityScreen
import com.securitysystem.v2.ui.screens.DashboardScreen
import com.securitysystem.v2.ui.screens.SettingsScreen
import com.securitysystem.v2.ui.screens.SoundsScreen
import com.securitysystem.v2.ui.theme.LocalNordicColors
import com.securitysystem.v2.ui.theme.SecuritySystemTheme
import com.securitysystem.v2.ui.webview.PortalWebViewActivity

class MainActivity : FragmentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val settings by vm.settings.collectAsState()
            val state by vm.state.collectAsState()
            val recentLogs by vm.recentLogs.collectAsState()
            val diagnostics by vm.diagnostics.collectAsState()
            val busy by vm.busy.collectAsState()
            val toast by vm.toast.collectAsState()
            val sounds by vm.sounds.collectAsState()
            val logs by vm.logs.collectAsState()
            val rfAnalytics by vm.rfAnalytics.collectAsState()
            val rfScan by vm.rfScan.collectAsState()
            val rfScanning by vm.rfScanning.collectAsState()

            val snackHost = remember { SnackbarHostState() }
            var currentTab by rememberSaveable { mutableIntStateOf(0) }
            val s = stringsFor(settings.language)

            LaunchedEffect(toast) {
                val msg = toast ?: return@LaunchedEffect
                snackHost.showSnackbar(msg)
                vm.clearToast()
            }

            SecuritySystemTheme(themeMode = settings.themeMode) {
                val c = LocalNordicColors.current
                Scaffold(
                    containerColor = c.bg,
                    snackbarHost = { SnackbarHost(snackHost) },
                    bottomBar = {
                        NavigationBar(containerColor = c.surface) {
                            NavigationBarItem(
                                selected = currentTab == 0,
                                onClick = { currentTab = 0 },
                                icon = { Icon(Icons.Rounded.Shield, contentDescription = null) },
                                label = { Text(s.tabDashboard, fontSize = 11.sp) }
                            )
                            NavigationBarItem(
                                selected = currentTab == 1,
                                onClick = { currentTab = 1 },
                                icon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null) },
                                label = { Text(s.tabSounds, fontSize = 11.sp) }
                            )
                            NavigationBarItem(
                                selected = currentTab == 2,
                                onClick = { currentTab = 2 },
                                icon = { Icon(Icons.Rounded.Analytics, contentDescription = null) },
                                label = { Text(s.tabActivity, fontSize = 11.sp) }
                            )
                            NavigationBarItem(
                                selected = currentTab == 3,
                                onClick = { currentTab = 3 },
                                icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                                label = { Text(s.tabSettings, fontSize = 11.sp) }
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(c.bg)
                            .padding(innerPadding)
                    ) {
                        when (currentTab) {
                            0 -> DashboardScreen(
                                state = state,
                                settings = settings,
                                diagnostics = diagnostics,
                                recentLogs = recentLogs,
                                busy = busy,
                                s = s,
                                onRefresh = { vm.refreshNow() },
                                onArm = { delay -> vm.arm(delay) },
                                onDisarm = {
                                    runProtected(
                                        required = settings.biometricForDisarm,
                                        title = s.btnDisarm,
                                        subtitle = "Authenticate to disarm your home",
                                        action = { vm.disarm() }
                                    )
                                },
                                onStopAlarm = {
                                    runProtected(
                                        required = settings.biometricForDisarm,
                                        title = s.btnStopAlarm,
                                        subtitle = "Authenticate to silence Mouth speaker",
                                        action = { vm.stopAlarm() }
                                    )
                                },
                                onPanic = {
                                    runProtected(
                                        required = settings.biometricForPanic,
                                        title = s.btnPanic,
                                        subtitle = "Authenticate to trigger emergency siren",
                                        action = { vm.triggerPanic() }
                                    )
                                },
                                onToggleSensor = { k, v -> vm.toggleSensor(k, v) },
                                onIrCommand = { cmd -> vm.sendIr(cmd) },
                                onOpenSettings = { currentTab = 3 }
                            )

                            1 -> SoundsScreen(
                                soundsModel = sounds,
                                settings = settings,
                                busy = busy,
                                s = s,
                                onRefresh = { vm.loadSounds() },
                                onSelect = { vm.selectSound(it) },
                                onTestSpeaker = { vm.testSpeaker() },
                                onDelete = { vm.deleteSound(it) },
                                onOpenStudioWebView = {
                                    val useLocal = state?.transport == TransportMode.LAN ||
                                        (!settings.hasCloudSession && settings.effectiveLocalHost.isNotBlank())
                                    PortalWebViewActivity.open(
                                        context = this@MainActivity,
                                        mode = if (useLocal) PortalWebViewActivity.MODE_LOCAL else PortalWebViewActivity.MODE_CLOUD,
                                        path = if (useLocal) "/sounds" else "/",
                                        title = s.openStudioTitle
                                    )
                                }
                            )

                            2 -> ActivityScreen(
                                logs = logs,
                                rfAnalytics = rfAnalytics,
                                rfScan = rfScan,
                                rfScanning = rfScanning,
                                s = s,
                                onLoadLogs = { sev -> vm.loadLogs(sev) },
                                onLoadRf = { vm.loadRfAnalytics() },
                                onRunScan = { vm.runRfScan() },
                                onOpenLocalTool = { path, title ->
                                    PortalWebViewActivity.open(
                                        context = this@MainActivity,
                                        mode = PortalWebViewActivity.MODE_LOCAL,
                                        path = path,
                                        title = title
                                    )
                                }
                            )

                            3 -> SettingsScreen(
                                settings = settings,
                                busy = busy,
                                s = s,
                                onUpdateSettings = { vm.updateSettings(it) },
                                onTestLan = { h, u, p -> vm.testLan(h, u, p) },
                                onCloudLogin = { url, u, p -> vm.cloudLogin(url, u, p) },
                                onCloudLogout = { vm.cloudLogout() }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.startForegroundPolling()
    }

    override fun onStop() {
        vm.stopForegroundPolling()
        super.onStop()
    }

    private fun runProtected(
        required: Boolean,
        title: String,
        subtitle: String,
        action: () -> Unit
    ) {
        if (required && BiometricHelper.canAuthenticate(this)) {
            BiometricHelper.authenticate(
                activity = this,
                title = title,
                subtitle = subtitle,
                onSuccess = action,
                onError = { /* Ignored / cancelled */ }
            )
        } else {
            action()
        }
    }
}
