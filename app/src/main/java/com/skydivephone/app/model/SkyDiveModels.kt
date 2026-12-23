package com.skydivephone.app.model

import java.util.UUID

enum class ActionSpeed(val label: String, val cursorMs: Long, val settleMs: Long) {
    DELIBERATE("Deliberate", 520L, 450L),
    BALANCED("Balanced", 240L, 220L),
    FAST("Fast", 90L, 90L)
}

enum class AgentMode(val label: String, val summary: String) {
    GUIDE("Guide only", "Points, circles, and explains. Never taps or types."),
    ASK_AND_ACT("Ask & Act", "Acts freely for navigation; asks before sends, deletes, or payments."),
    DEMO("Offline Demo", "Scripted showcase of Skydive cursor, drawings, and approvals — no API key.")
}

enum class SessionPhase {
    IDLE,
    CONNECTING,
    LISTENING,
    THINKING,
    ACTING,
    WAITING_CONFIRMATION,
    SPEAKING,
    PAUSED,
    ERROR
}

data class OverlayMark(
    val id: String = UUID.randomUUID().toString(),
    val type: MarkType,
    /** Normalized coordinates (0..1000) so marks remain accurate across rotations and DPIs */
    val x: Float,
    val y: Float,
    val x2: Float = x,
    val y2: Float = y,
    val radius: Float = 65f,
    val label: String = "",
    val colorHex: String = "#4DA3FF",
    val bgColorHex: String = "#E6111622",
    val textColorHex: String = "#F4F8FF",
    val points: List<Pair<Float, Float>> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis()
)

enum class MarkType {
    CIRCLE,
    BOX,
    ARROW,
    CALLOUT,
    FREEHAND,
    RIPPLE
}

data class ConfirmationRequest(
    val id: String = UUID.randomUUID().toString(),
    val actionName: String,
    val reason: String,
    val summary: String,
    val riskLevel: RiskLevel = RiskLevel.HIGH,
    val onApprove: () -> Unit,
    val onDeny: () -> Unit
)

enum class RiskLevel {
    MEDIUM,
    HIGH,
    CRITICAL
}

data class TranscriptItem(
    val id: String = UUID.randomUUID().toString(),
    val speaker: Speaker,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
) {
    enum class Speaker { USER, ASSISTANT, ACTION, SAFETY, SYSTEM }
}

data class SessionUiSnapshot(
    val isOverlayVisible: Boolean = false,
    val phase: SessionPhase = SessionPhase.IDLE,
    val statusText: String = "Ready",
    val lastReply: String = "",
    val isMicMuted: Boolean = true,
    val isDemoMode: Boolean = false,
    val amplitude: Float = 0f,
    val marksCount: Int = 0,
    val activeApp: String = "",
    val transcripts: List<TranscriptItem> = emptyList()
)
