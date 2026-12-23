package com.skydivephone.app.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skydivephone.app.data.SettingsSnapshot
import com.skydivephone.app.model.SessionUiSnapshot
import com.skydivephone.app.model.TranscriptItem
import com.skydivephone.app.ui.theme.SkyAccent
import com.skydivephone.app.ui.theme.SkyBg
import com.skydivephone.app.ui.theme.SkyBorder
import com.skydivephone.app.ui.theme.SkyDanger
import com.skydivephone.app.ui.theme.SkyMuted
import com.skydivephone.app.ui.theme.SkyPearl
import com.skydivephone.app.ui.theme.SkySuccess
import com.skydivephone.app.ui.theme.SkySurface
import com.skydivephone.app.ui.theme.SkySurfaceElevated
import com.skydivephone.app.ui.theme.SkyWarning

data class PermissionState(
    val overlayGranted: Boolean,
    val accessibilityEnabled: Boolean,
    val micGranted: Boolean,
    val notificationsGranted: Boolean
)

@Composable
fun HomeScreen(
    settings: SettingsSnapshot,
    session: SessionUiSnapshot,
    permissions: PermissionState,
    onLaunchOverlay: () -> Unit,
    onRunDemo: () -> Unit,
    onStopOverlay: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestMic: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "orb")
    val pulse by infinite.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            tween(1800, easing = FastOutSlowInEasing),
            RepeatMode.Reverse
        ),
        label = "pulse"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SkyBg)
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "SkyDive Phone",
                        color = SkyPearl,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        if (settings.hasApiKey) "${settings.modelName} · ${settings.agentMode.label}"
                        else "No API key yet · Offline Demo ready",
                        color = SkyMuted,
                        fontSize = 12.5.sp
                    )
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(SkySurface)
                        .border(1.dp, SkyBorder, CircleShape)
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = SkyPearl)
                }
            }
        }

        // Hero Skydive Orb Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF152038), SkySurface)
                        )
                    )
                    .border(1.dp, SkyBorder, RoundedCornerShape(26.dp))
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(116.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = (size.minDimension / 2f) * 0.72f * pulse
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0x704DA3FF),
                                    Color(0x184DA3FF),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = r * 1.45f
                            ),
                            radius = r * 1.45f
                        )
                        drawCircle(
                            brush = Brush.linearGradient(
                                listOf(Color(0xFF8CC5FF), SkyAccent, Color(0xFF1F63C4))
                            ),
                            radius = r * 0.72f
                        )
                        drawCircle(
                            color = Color(0xAAFFFFFF),
                            radius = r * 0.22f,
                            center = Offset(center.x - r * 0.2f, center.y - r * 0.22f)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (session.isOverlayVisible) session.statusText else "Use your phone at the speed of thought",
                    color = SkyPearl,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Floating top pill · live waveform · pearl cursor · screen ink",
                    color = SkyMuted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!session.isOverlayVisible) {
                        Button(
                            onClick = onLaunchOverlay,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SkyAccent,
                                contentColor = SkyBg
                            )
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open SkyDive", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = onStopOverlay,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SkyDanger,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Stop SkyDive", fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedButton(
                        onClick = onRunDemo,
                        modifier = Modifier.height(48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.TouchApp, null, tint = SkyAccent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Try Demo", color = SkyPearl)
                    }
                }
            }
        }

        // Permission checklist
        item {
            Text(
                "Permissions",
                color = SkyPearl,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(SkySurface)
                    .border(1.dp, SkyBorder, RoundedCornerShape(18.dp))
            ) {
                PermissionRow(
                    icon = Icons.Rounded.Layers,
                    title = "Display over other apps",
                    subtitle = "Draws the floating pill, cursor & ink layer",
                    granted = permissions.overlayGranted,
                    onClick = onOpenOverlaySettings
                )
                PermissionDivider()
                PermissionRow(
                    icon = Icons.Rounded.AccessibilityNew,
                    title = "Accessibility Screen Control",
                    subtitle = "Taps, scrolls & reads non-password screens",
                    granted = permissions.accessibilityEnabled,
                    onClick = onOpenAccessibilitySettings
                )
                PermissionDivider()
                PermissionRow(
                    icon = Icons.Rounded.Mic,
                    title = "Microphone",
                    subtitle = "Optional — for real-time Gemini Live voice",
                    granted = permissions.micGranted,
                    onClick = onRequestMic
                )
                PermissionDivider()
                PermissionRow(
                    icon = Icons.Rounded.Notifications,
                    title = "Notifications",
                    subtitle = "Keeps the foreground session & Stop action visible",
                    granted = permissions.notificationsGranted,
                    onClick = onRequestNotifications
                )
            }
        }

        // API status banner if missing
        if (!settings.hasApiKey) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF1F1C14))
                        .border(1.dp, Color(0x66FBBF24), RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenSettings)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Connect Google Gemini Live API",
                            color = SkyWarning,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Add your key in Settings (encrypted in Android Keystore) for real voice + live screen control.",
                            color = SkyMuted,
                            fontSize = 12.sp
                        )
                    }
                    Text("Setup →", color = SkyAccent, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                }
            }
        }

        // Recent session log
        if (session.transcripts.isNotEmpty()) {
            item {
                Text(
                    "Session Activity",
                    color = SkyPearl,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(session.transcripts.reversed().take(12), key = { it.id }) { entry ->
                val tagColor = when (entry.speaker) {
                    TranscriptItem.Speaker.USER -> SkyAccent
                    TranscriptItem.Speaker.ASSISTANT -> SkySuccess
                    TranscriptItem.Speaker.SAFETY -> SkyDanger
                    TranscriptItem.Speaker.ACTION -> SkyWarning
                    TranscriptItem.Speaker.SYSTEM -> SkyMuted
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SkySurfaceElevated)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        entry.speaker.name,
                        color = tagColor,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(72.dp)
                    )
                    Text(
                        entry.text,
                        color = SkyPearl,
                        fontSize = 12.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item { Spacer(Modifier.height(28.dp)) }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (granted) SkySuccess else SkyAccent,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = SkyPearl, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = SkyMuted, fontSize = 11.5.sp)
        }
        if (granted) {
            Icon(Icons.Rounded.CheckCircle, "Granted", tint = SkySuccess, modifier = Modifier.size(20.dp))
        } else {
            Text("Enable", color = SkyAccent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun PermissionDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .height(1.dp)
            .background(SkyBorder)
    )
}
