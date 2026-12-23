package com.skydivephone.app.ui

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skydivephone.app.data.SettingsSnapshot
import com.skydivephone.app.data.SkyDiveConfig
import com.skydivephone.app.model.ActionSpeed
import com.skydivephone.app.model.AgentMode
import com.skydivephone.app.ui.theme.SkyAccent
import com.skydivephone.app.ui.theme.SkyBg
import com.skydivephone.app.ui.theme.SkyBorder
import com.skydivephone.app.ui.theme.SkyMuted
import com.skydivephone.app.ui.theme.SkyPearl
import com.skydivephone.app.ui.theme.SkySuccess
import com.skydivephone.app.ui.theme.SkySurface
import com.skydivephone.app.ui.theme.SkySurfaceElevated

@Composable
fun SettingsScreen(
    settings: SettingsSnapshot,
    onBack: () -> Unit
) {
    var keyDraft by remember { mutableStateOf("") }
    var customModelDraft by remember { mutableStateOf(settings.modelName) }
    var instructionsDraft by remember { mutableStateOf(settings.customInstructions) }
    var savedBanner by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SkyBg)
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = SkyPearl)
                }
                Text("SkyDive Settings", color = SkyPearl, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }

        // === GEMINI LIVE API KEY ===
        item {
            SectionCard("Google Gemini Live API") {
                Text(
                    if (settings.hasApiKey) "API key saved securely in Android Keystore."
                    else "Get a free/paid key from Google AI Studio (aistudio.google.com). Stored encrypted on-device.",
                    color = if (settings.hasApiKey) SkySuccess else SkyMuted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    label = { Text(if (settings.hasApiKey) "Replace API key / ephemeral token" else "Paste Gemini API key") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (keyDraft.isNotBlank()) {
                                SkyDiveConfig.setApiKey(keyDraft)
                                keyDraft = ""
                                savedBanner = "Key encrypted & saved."
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SkyAccent, contentColor = SkyBg),
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("Save key", fontWeight = FontWeight.Bold) }
                    if (settings.hasApiKey) {
                        OutlinedButton(
                            onClick = {
                                SkyDiveConfig.setApiKey("")
                                savedBanner = "Key removed."
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) { Text("Clear", color = SkyPearl) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = "Use ephemeral token endpoint",
                    subtitle = "Connect via BidiGenerateContentConstrained?access_token=",
                    checked = settings.useEphemeralToken,
                    onCheckedChange = SkyDiveConfig::setUseEphemeralToken
                )
                if (savedBanner.isNotEmpty()) {
                    Text(savedBanner, color = SkySuccess, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }

        // === MODEL & VOICE ===
        item {
            SectionCard("Model & Voice") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkyDiveConfig.SUPPORTED_MODELS.forEach { m ->
                        SelectableChip(
                            label = m.removePrefix("gemini-"),
                            selected = settings.modelName == m,
                            onClick = {
                                customModelDraft = m
                                SkyDiveConfig.setModelName(m)
                            }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = customModelDraft,
                    onValueChange = {
                        customModelDraft = it
                        SkyDiveConfig.setModelName(it)
                    },
                    label = { Text("Model ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Text("Voice", color = SkyMuted, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SkyDiveConfig.SUPPORTED_VOICES.forEach { v ->
                        SelectableChip(
                            label = v,
                            selected = settings.voiceName == v,
                            onClick = { SkyDiveConfig.setVoiceName(v) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = "Speak replies (24 kHz PCM)",
                    subtitle = "Off = faster silent text overlay replies",
                    checked = settings.speakReplies,
                    onCheckedChange = SkyDiveConfig::setSpeakReplies
                )
                ToggleRow(
                    title = "Stream live screen frames",
                    subtitle = "Change-gated downscaled JPEGs (~${String.format("%.1f", settings.frameFps)} FPS)",
                    checked = settings.shareLiveScreen,
                    onCheckedChange = SkyDiveConfig::setShareLiveScreen
                )
                Slider(
                    value = settings.frameFps,
                    onValueChange = SkyDiveConfig::setFrameFps,
                    valueRange = 0.5f..2.0f,
                    steps = 2
                )
            }
        }

        // === MODE & ACTION SPEED (matches official Skydive settings) ===
        item {
            SectionCard("Behavior & Action Speed") {
                Text("Operating mode", color = SkyMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                AgentMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (settings.agentMode == mode) Color(0x284DA3FF) else SkySurfaceElevated)
                            .border(
                                1.dp,
                                if (settings.agentMode == mode) SkyAccent else SkyBorder,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { SkyDiveConfig.setAgentMode(mode) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(mode.label, color = SkyPearl, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(mode.summary, color = SkyMuted, fontSize = 11.5.sp)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Action speed (cursor & tap pace)", color = SkyMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionSpeed.entries.forEach { spd ->
                        SelectableChip(
                            label = spd.label,
                            selected = settings.actionSpeed == spd,
                            onClick = { SkyDiveConfig.setActionSpeed(spd) }
                        )
                    }
                }
            }
        }

        // === CUSTOM INSTRUCTIONS & NOTE COLORS ===
        item {
            SectionCard("Custom Instructions & Overlay Style") {
                OutlinedTextField(
                    value = instructionsDraft,
                    onValueChange = {
                        instructionsDraft = it
                        SkyDiveConfig.setCustomInstructions(it)
                    },
                    label = { Text("e.g. Use Chrome for browsing. Reply briefly.") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Text("On-screen note theme", color = SkyMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StyleSwatch("Sky", "#E6111622", "#F4F8FF", "#4DA3FF", settings.accentColor == "#4DA3FF")
                    StyleSwatch("Amber", "#E622190D", "#FFF6E5", "#FBBF24", settings.accentColor == "#FBBF24")
                    StyleSwatch("Mint", "#E60E1F1A", "#E8FFF7", "#34D399", settings.accentColor == "#34D399")
                    StyleSwatch("Light", "#F0F4F8FF", "#0B1220", "#2563EB", settings.accentColor == "#2563EB")
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        SkyDiveConfig.resetMemory()
                        savedBanner = "Saved preferences memory reset."
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Reset SkyDive memory", color = SkyPearl, fontSize = 12.5.sp)
                }
            }
        }

        item { Spacer(Modifier.height(28.dp)) }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SkySurface)
            .border(1.dp, SkyBorder, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Text(title, color = SkyPearl, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun SelectableChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) Color(0x334DA3FF) else SkySurfaceElevated)
            .border(1.dp, if (selected) SkyAccent else SkyBorder, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            label,
            color = if (selected) SkyPearl else SkyMuted,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = SkyPearl, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = SkyMuted, fontSize = 11.sp)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun StyleSwatch(label: String, bgHex: String, textHex: String, accentHex: String, selected: Boolean) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable { SkyDiveConfig.setNoteStyle(bgHex, textHex, accentHex) }
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(android.graphics.Color.parseColor(accentHex)))
                .border(if (selected) 2.5.dp else 1.dp, if (selected) Color.White else SkyBorder, CircleShape)
        )
        Text(label, color = if (selected) SkyPearl else SkyMuted, fontSize = 10.5.sp)
    }
}
