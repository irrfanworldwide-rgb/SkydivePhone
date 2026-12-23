package com.skydivephone.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.skydivephone.app.data.SkyDiveConfig
import com.skydivephone.app.service.SkyDiveAccessibilityService
import com.skydivephone.app.service.SkyDiveOverlayService
import com.skydivephone.app.ui.HomeScreen
import com.skydivephone.app.ui.PermissionState
import com.skydivephone.app.ui.SettingsScreen
import com.skydivephone.app.ui.theme.SkyDiveTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            SkyDiveTheme {
                var showSettings by remember { mutableStateOf(false) }
                val settings by SkyDiveConfig.state.collectAsState()
                val session by SkyDiveOverlayService.sessionState.collectAsState()
                var permState by remember { mutableStateOf(readPermissions()) }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            permState = readPermissions()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val micLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { permState = readPermissions() }

                val notifLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { permState = readPermissions() }

                if (showSettings) {
                    SettingsScreen(
                        settings = settings,
                        onBack = { showSettings = false }
                    )
                } else {
                    HomeScreen(
                        settings = settings,
                        session = session,
                        permissions = permState,
                        onLaunchOverlay = {
                            if (!Settings.canDrawOverlays(this)) {
                                openOverlaySettings()
                            } else {
                                startOverlayService(SkyDiveOverlayService.ACTION_SHOW)
                            }
                        },
                        onRunDemo = {
                            if (!Settings.canDrawOverlays(this)) {
                                openOverlaySettings()
                            } else {
                                startOverlayService(SkyDiveOverlayService.ACTION_DEMO)
                            }
                        },
                        onStopOverlay = {
                            startService(
                                Intent(this, SkyDiveOverlayService::class.java).apply {
                                    action = SkyDiveOverlayService.ACTION_STOP
                                }
                            )
                        },
                        onOpenOverlaySettings = { openOverlaySettings() },
                        onOpenAccessibilitySettings = {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        onRequestMic = {
                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onRequestNotifications = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                permState = readPermissions()
                            }
                        },
                        onOpenSettings = { showSettings = true }
                    )
                }
            }
        }
    }

    private fun readPermissions(): PermissionState {
        val mic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
        return PermissionState(
            overlayGranted = Settings.canDrawOverlays(this),
            accessibilityEnabled = SkyDiveAccessibilityService.isConnected,
            micGranted = mic,
            notificationsGranted = notif
        )
    }

    private fun openOverlaySettings() {
        startActivity(
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
        )
    }

    private fun startOverlayService(action: String) {
        val intent = Intent(this, SkyDiveOverlayService::class.java).apply {
            this.action = action
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        // Minimize to let user immediately see SkyDive floating over their phone!
        moveTaskToBack(true)
    }
}
