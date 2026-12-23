package com.skydivephone.app.live

import com.skydivephone.app.model.ActionSpeed
import com.skydivephone.app.model.MarkType
import com.skydivephone.app.model.OverlayMark
import com.skydivephone.app.model.RiskLevel
import kotlinx.coroutines.delay
import kotlin.math.sin

/**
 * Zero-API-key Offline Demo engine that showcases the exact Skydive workflow over any screen:
 * animated waveform, pearl cursor glide, click ripple, glowing circle + arrow + callout note,
 * and a real SafetyGate approval card.
 */
object DemoScriptEngine {

    interface Host {
        fun setStatus(text: String)
        fun setReply(text: String)
        fun setAmplitude(level: Float)
        fun moveCursor(normX: Float, normY: Float, showClick: Boolean = false)
        fun addMark(mark: OverlayMark)
        fun clearMarks()
        fun requestDemoConfirm(actionName: String, summary: String, reason: String, risk: RiskLevel)
    }

    suspend fun run(
        prompt: String,
        speed: ActionSpeed,
        host: Host,
        isCancelled: () -> Boolean
    ) {
        val factor = when (speed) {
            ActionSpeed.DELIBERATE -> 1.6f
            ActionSpeed.BALANCED -> 1.0f
            ActionSpeed.FAST -> 0.5f
        }

        host.clearMarks()
        host.setStatus("Listening…")
        host.setReply("Demo: Watching screen & planning \"${prompt.ifBlank { "guide me" }}\"")

        for (i in 0 until 12) {
            if (isCancelled()) return
            host.setAmplitude((0.35f + 0.55f * kotlin.math.abs(sin(i * 0.7f))))
            delay((65 * factor).toLong())
        }
        host.setAmplitude(0.15f)
        if (isCancelled()) return

        host.setStatus("Guiding on screen…")
        host.moveCursor(500f, 360f, false)
        delay((320 * factor).toLong())
        if (isCancelled()) return

        host.addMark(
            OverlayMark(
                type = MarkType.CIRCLE,
                x = 500f,
                y = 360f,
                radius = 95f,
                label = "Focus area",
                colorHex = "#4DA3FF"
            )
        )
        host.setReply("Demo: I circled this area first and drew an arrow to show where Skydive would act.")
        delay((550 * factor).toLong())
        if (isCancelled()) return

        host.addMark(
            OverlayMark(
                type = MarkType.ARROW,
                x = 300f,
                y = 560f,
                x2 = 465f,
                y2 = 415f,
                label = "Next tap",
                colorHex = "#6CE5E8"
            )
        )
        host.addMark(
            OverlayMark(
                type = MarkType.CALLOUT,
                x = 240f,
                y = 635f,
                label = "Tap × on any note to clear it.\nAsk \"change note color\" to restyle!"
            )
        )
        host.moveCursor(465f, 415f, showClick = true)
        delay((700 * factor).toLong())
        if (isCancelled()) return

        host.setStatus("Safety pause")
        host.requestDemoConfirm(
            actionName = "Send message",
            summary = "Simulated send action (nothing is actually tapped in Demo mode).",
            reason = "SkyDive always pauses before sending, deleting, or paying.",
            risk = RiskLevel.HIGH
        )
    }
}
