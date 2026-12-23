package com.skydivephone.app.data

import android.content.Context
import android.content.SharedPreferences
import com.skydivephone.app.model.ActionSpeed
import com.skydivephone.app.model.AgentMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SettingsSnapshot(
    val hasApiKey: Boolean = false,
    val useEphemeralToken: Boolean = false,
    val modelName: String = SkyDiveConfig.DEFAULT_MODEL,
    val voiceName: String = "Puck",
    val actionSpeed: ActionSpeed = ActionSpeed.BALANCED,
    val agentMode: AgentMode = AgentMode.ASK_AND_ACT,
    val customInstructions: String = "",
    val noteBgColor: String = "#E6111622",
    val noteTextColor: String = "#F4F8FF",
    val accentColor: String = "#4DA3FF",
    val shareLiveScreen: Boolean = true,
    val speakReplies: Boolean = true,
    val frameFps: Float = 1.0f
)

object SkyDiveConfig {
    const val PREFS_NAME = "skydive_phone_prefs"
    const val DEFAULT_MODEL = "gemini-live-1"
    val SUPPORTED_MODELS = listOf(
        "gemini-live-1",
        "gemini-4-live",
        "gemini-live-duplex-1"
    )
    val SUPPORTED_VOICES = listOf("Puck", "Charon", "Kore", "Fenrir", "Aoede")

    private const val K_API_KEY_ENC = "api_key_enc"
    private const val K_EPHEMERAL = "use_ephemeral_token"
    private const val K_MODEL = "model_name"
    private const val K_VOICE = "voice_name"
    private const val K_SPEED = "action_speed"
    private const val K_MODE = "agent_mode"
    private const val K_INSTRUCTIONS = "custom_instructions"
    private const val K_NOTE_BG = "note_bg"
    private const val K_NOTE_TEXT = "note_text"
    private const val K_ACCENT = "accent"
    private const val K_SHARE_SCREEN = "share_live_screen"
    private const val K_SPEAK_REPLIES = "speak_replies"
    private const val K_FPS = "frame_fps"
    private const val K_MEMORY = "session_memory"

    private lateinit var prefs: SharedPreferences

    private val _state = MutableStateFlow(SettingsSnapshot())
    val state: StateFlow<SettingsSnapshot> = _state.asStateFlow()

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        refreshState()
    }

    private fun refreshState() {
        val key = getApiKey()
        _state.value = SettingsSnapshot(
            hasApiKey = key.isNotBlank(),
            useEphemeralToken = prefs.getBoolean(K_EPHEMERAL, false),
            modelName = prefs.getString(K_MODEL, DEFAULT_MODEL) ?: DEFAULT_MODEL,
            voiceName = prefs.getString(K_VOICE, "Puck") ?: "Puck",
            actionSpeed = runCatching {
                ActionSpeed.valueOf(prefs.getString(K_SPEED, ActionSpeed.BALANCED.name)!!)
            }.getOrDefault(ActionSpeed.BALANCED),
            agentMode = runCatching {
                AgentMode.valueOf(prefs.getString(K_MODE, AgentMode.ASK_AND_ACT.name)!!)
            }.getOrDefault(AgentMode.ASK_AND_ACT),
            customInstructions = prefs.getString(K_INSTRUCTIONS, "") ?: "",
            noteBgColor = prefs.getString(K_NOTE_BG, "#E6111622") ?: "#E6111622",
            noteTextColor = prefs.getString(K_NOTE_TEXT, "#F4F8FF") ?: "#F4F8FF",
            accentColor = prefs.getString(K_ACCENT, "#4DA3FF") ?: "#4DA3FF",
            shareLiveScreen = prefs.getBoolean(K_SHARE_SCREEN, true),
            speakReplies = prefs.getBoolean(K_SPEAK_REPLIES, true),
            frameFps = prefs.getFloat(K_FPS, 1.0f)
        )
    }

    fun getApiKey(): String = SecureKeyStore.decrypt(prefs.getString(K_API_KEY_ENC, "") ?: "")

    fun setApiKey(rawKey: String) {
        val clean = rawKey.trim()
        prefs.edit().putString(K_API_KEY_ENC, if (clean.isEmpty()) "" else SecureKeyStore.encrypt(clean)).apply()
        refreshState()
    }

    fun setUseEphemeralToken(enabled: Boolean) {
        prefs.edit().putBoolean(K_EPHEMERAL, enabled).apply()
        refreshState()
    }

    fun setModelName(model: String) {
        prefs.edit().putString(K_MODEL, model.trim().ifEmpty { DEFAULT_MODEL }).apply()
        refreshState()
    }

    fun setVoiceName(voice: String) {
        prefs.edit().putString(K_VOICE, voice).apply()
        refreshState()
    }

    fun setActionSpeed(speed: ActionSpeed) {
        prefs.edit().putString(K_SPEED, speed.name).apply()
        refreshState()
    }

    fun setAgentMode(mode: AgentMode) {
        prefs.edit().putString(K_MODE, mode.name).apply()
        refreshState()
    }

    fun setCustomInstructions(text: String) {
        prefs.edit().putString(K_INSTRUCTIONS, text).apply()
        refreshState()
    }

    fun setNoteStyle(bgHex: String, textHex: String, accentHex: String) {
        prefs.edit()
            .putString(K_NOTE_BG, bgHex)
            .putString(K_NOTE_TEXT, textHex)
            .putString(K_ACCENT, accentHex)
            .apply()
        refreshState()
    }

    fun setShareLiveScreen(enabled: Boolean) {
        prefs.edit().putBoolean(K_SHARE_SCREEN, enabled).apply()
        refreshState()
    }

    fun setSpeakReplies(enabled: Boolean) {
        prefs.edit().putBoolean(K_SPEAK_REPLIES, enabled).apply()
        refreshState()
    }

    fun setFrameFps(fps: Float) {
        prefs.edit().putFloat(K_FPS, fps.coerceIn(0.25f, 2.0f)).apply()
        refreshState()
    }

    fun getMemoryNotes(): String = prefs.getString(K_MEMORY, "") ?: ""

    fun appendMemoryNote(note: String) {
        val current = getMemoryNotes()
        val updated = (if (current.isBlank()) note else "$current\n- $note").takeLast(2000)
        prefs.edit().putString(K_MEMORY, updated).apply()
    }

    fun resetMemory() {
        prefs.edit().remove(K_MEMORY).apply()
    }
}
