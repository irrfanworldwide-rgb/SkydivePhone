package com.skydivephone.app.safety

import com.skydivephone.app.model.AgentMode
import com.skydivephone.app.model.RiskLevel

/**
 * Safety stack inspired by OpenAI Skydive's real-time safeguards and OpenPhoneUse/Freefall gates:
 * - Never reads or types into password fields.
 * - Blocks irreversible/financial/security actions unless the user explicitly approves.
 * - Respects Guide-only mode (forbids all input injection).
 */
object SafetyGate {

    data class Decision(
        val allowed: Boolean,
        val requiresConfirmation: Boolean = false,
        val blockedHard: Boolean = false,
        val riskLevel: RiskLevel = RiskLevel.MEDIUM,
        val reason: String = ""
    )

    private val paymentKeywords = Regex(
        "\\b(pay|buy|purchase|checkout|place order|confirm order|transfer|send money|upi|bank|card|subscribe|billing|withdraw|donate|tip)\\b",
        RegexOption.IGNORE_CASE
    )
    private val deleteKeywords = Regex(
        "\\b(delete|remove permanently|erase|wipe|factory reset|uninstall|format|clear data|empty trash)\\b",
        RegexOption.IGNORE_CASE
    )
    private val sendKeywords = Regex(
        "\\b(send|post|publish|tweet|reply|submit|share publicly|call|dial|hang up)\\b",
        RegexOption.IGNORE_CASE
    )
    private val securityKeywords = Regex(
        "\\b(password|passcode|pin|otp|2fa|two-factor|biometric|recovery key|seed phrase|disable security|grant admin|allow all)\\b",
        RegexOption.IGNORE_CASE
    )

    private val annotationTools = setOf(
        "draw_circle", "draw_box", "draw_arrow", "draw_stroke", "show_note", "clear_annotations", "set_note_style", "update_memory"
    )

    private val inputTools = setOf(
        "tap", "long_press", "swipe", "scroll", "type_text", "press_back", "press_home", "press_recents", "launch_app"
    )

    fun evaluate(
        toolName: String,
        mode: AgentMode,
        targetLabel: String = "",
        textToType: String = "",
        targetIsPassword: Boolean = false,
        activePackage: String = ""
    ): Decision {
        if (toolName in annotationTools) {
            return Decision(allowed = true)
        }

        if (targetIsPassword && toolName in inputTools) {
            return Decision(
                allowed = false,
                blockedHard = true,
                riskLevel = RiskLevel.CRITICAL,
                reason = "Password fields are protected — please type credentials yourself."
            )
        }

        if (mode == AgentMode.GUIDE && toolName in inputTools) {
            return Decision(
                allowed = false,
                blockedHard = true,
                riskLevel = RiskLevel.MEDIUM,
                reason = "Guide-only mode is active. SkyDive can point and draw, not tap or type."
            )
        }

        // Prevent acting inside our own package unexpectedly when typing
        if (activePackage.startsWith("com.skydivephone.app") && toolName == "type_text") {
            return Decision(allowed = false, blockedHard = true, reason = "Refusing to type inside SkyDive settings.")
        }

        val combined = "$targetLabel $textToType".trim()

        if (securityKeywords.containsMatchIn(combined) && toolName == "type_text") {
            return Decision(
                allowed = false,
                blockedHard = true,
                riskLevel = RiskLevel.CRITICAL,
                reason = "SkyDive never enters passwords, OTPs, or recovery codes."
            )
        }

        if (paymentKeywords.containsMatchIn(combined)) {
            return Decision(
                allowed = false,
                requiresConfirmation = true,
                riskLevel = RiskLevel.CRITICAL,
                reason = "This looks like a payment, purchase, or money transfer."
            )
        }

        if (deleteKeywords.containsMatchIn(combined)) {
            return Decision(
                allowed = false,
                requiresConfirmation = true,
                riskLevel = RiskLevel.HIGH,
                reason = "This action may permanently delete data or uninstall an app."
            )
        }

        if (sendKeywords.containsMatchIn(combined) && toolName in setOf("tap", "long_press")) {
            return Decision(
                allowed = false,
                requiresConfirmation = true,
                riskLevel = RiskLevel.HIGH,
                reason = "This action sends, posts, calls, or submits something externally."
            )
        }

        if (toolName == "tap" && targetLabel.isBlank() && activePackage.contains("bank", ignoreCase = true)) {
            return Decision(
                allowed = false,
                requiresConfirmation = true,
                riskLevel = RiskLevel.HIGH,
                reason = "Confirming tap inside a banking/finance app."
            )
        }

        return Decision(allowed = true)
    }
}
