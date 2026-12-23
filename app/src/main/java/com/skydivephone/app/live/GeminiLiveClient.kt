package com.skydivephone.app.live

import android.util.Base64
import com.skydivephone.app.data.SettingsSnapshot
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Official Google Gemini Live API client using BidiGenerateContent over WebSockets:
 * wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent
 *
 * Supports:
 * - Standard API key (`?key=...`) or ephemeral token (`BidiGenerateContentConstrained?access_token=...`)
 * - 16 kHz PCM audio input, 24 kHz PCM audio output
 * - JPEG screen frame streaming (~1 FPS, change-gated by caller)
 * - Function calling (`toolCall` -> `toolResponse`)
 * - Input/output transcriptions, barge-in interruption, and `goAway` handling
 */
class GeminiLiveClient(
    private val listener: Listener
) {
    interface Listener {
        fun onSetupComplete()
        fun onAudioOut(pcm24k: ByteArray)
        fun onInputTranscript(text: String)
        fun onOutputTranscript(text: String)
        fun onToolCall(id: String, name: String, args: JSONObject)
        fun onInterrupted()
        fun onTurnComplete()
        fun onGoAway(timeLeft: String)
        fun onError(message: String)
        fun onClosed(code: Int, reason: String)
    }

    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    var isReady: Boolean = false
        private set

    fun connect(credential: String, settings: SettingsSnapshot, memoryNotes: String) {
        disconnect()
        val url = if (settings.useEphemeralToken) {
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContentConstrained?access_token=$credential"
        } else {
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$credential"
        }

        val request = Request.Builder().url(url).build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                val modalities = if (settings.speakReplies) {
                    JSONArray().put("AUDIO")
                } else {
                    JSONArray().put("TEXT")
                }

                val genConfig = JSONObject().apply {
                    put("responseModalities", modalities)
                    if (settings.speakReplies) {
                        put("speechConfig", JSONObject().apply {
                            put("voiceConfig", JSONObject().apply {
                                put("prebuiltVoiceConfig", JSONObject().apply {
                                    put("voiceName", settings.voiceName)
                                })
                            })
                        })
                    }
                }

                val setup = JSONObject().apply {
                    put("model", "models/${settings.modelName}")
                    put("generationConfig", genConfig)
                    put("inputAudioTranscription", JSONObject())
                    put("outputAudioTranscription", JSONObject())
                    put("systemInstruction", JSONObject().apply {
                        put("parts", JSONArray().put(
                            JSONObject().put(
                                "text",
                                SkyDiveToolSchema.buildSystemInstruction(
                                    mode = settings.agentMode,
                                    customInstructions = settings.customInstructions,
                                    memoryNotes = memoryNotes
                                )
                            )
                        ))
                    })
                    put("tools", SkyDiveToolSchema.buildToolsJson())
                }
                ws.send(JSONObject().put("setup", setup).toString())
            }

            override fun onMessage(ws: WebSocket, text: String) {
                handleServerJson(text)
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                isReady = false
                val msg = t.message ?: response?.message ?: "Connection failed"
                listener.onError(msg)
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                isReady = false
                listener.onClosed(code, reason)
            }
        })
    }

    private fun handleServerJson(raw: String) {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return

        if (json.has("setupComplete")) {
            isReady = true
            listener.onSetupComplete()
            return
        }

        if (json.has("goAway")) {
            val goAway = json.optJSONObject("goAway")
            listener.onGoAway(goAway?.optString("timeLeft") ?: "")
            return
        }

        json.optJSONObject("serverContent")?.let { sc ->
            if (sc.optBoolean("interrupted", false)) {
                listener.onInterrupted()
            }
            sc.optJSONObject("inputTranscription")?.optString("text")?.takeIf { it.isNotBlank() }?.let {
                listener.onInputTranscript(it)
            }
            sc.optJSONObject("outputTranscription")?.optString("text")?.takeIf { it.isNotBlank() }?.let {
                listener.onOutputTranscript(it)
            }
            sc.optJSONObject("modelTurn")?.optJSONArray("parts")?.let { parts ->
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    val text = part.optString("text", "")
                    if (text.isNotBlank()) {
                        listener.onOutputTranscript(text)
                    }
                    part.optJSONObject("inlineData")?.let { inline ->
                        val mime = inline.optString("mimeType", "")
                        val data = inline.optString("data", "")
                        if (mime.startsWith("audio/pcm") && data.isNotEmpty()) {
                            val bytes = Base64.decode(data, Base64.DEFAULT)
                            listener.onAudioOut(bytes)
                        }
                    }
                }
            }
            if (sc.optBoolean("turnComplete", false)) {
                listener.onTurnComplete()
            }
        }

        json.optJSONObject("toolCall")?.optJSONArray("functionCalls")?.let { calls ->
            for (i in 0 until calls.length()) {
                val fc = calls.optJSONObject(i) ?: continue
                val id = fc.optString("id")
                val name = fc.optString("name")
                val args = fc.optJSONObject("args") ?: JSONObject()
                if (name.isNotBlank()) {
                    listener.onToolCall(id, name, args)
                }
            }
        }
    }

    fun sendText(text: String) {
        if (!isReady) return
        val msg = JSONObject().put("realtimeInput", JSONObject().put("text", text))
        webSocket?.send(msg.toString())
    }

    fun sendAudioChunk(pcm16k: ByteArray) {
        if (!isReady) return
        val b64 = Base64.encodeToString(pcm16k, Base64.NO_WRAP)
        val msg = JSONObject().put(
            "realtimeInput",
            JSONObject().put(
                "audio",
                JSONObject()
                    .put("data", b64)
                    .put("mimeType", "audio/pcm;rate=16000")
            )
        )
        webSocket?.send(msg.toString())
    }

    fun sendVideoFrame(jpegBytes: ByteArray) {
        if (!isReady) return
        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        val msg = JSONObject().put(
            "realtimeInput",
            JSONObject().put(
                "video",
                JSONObject()
                    .put("data", b64)
                    .put("mimeType", "image/jpeg")
            )
        )
        webSocket?.send(msg.toString())
    }

    fun sendToolResponse(id: String, name: String, responseObj: JSONObject) {
        if (!isReady) return
        val entry = JSONObject()
            .put("id", id)
            .put("name", name)
            .put("response", responseObj)
        val msg = JSONObject().put(
            "toolResponse",
            JSONObject().put("functionResponses", JSONArray().put(entry))
        )
        webSocket?.send(msg.toString())
    }

    fun disconnect() {
        isReady = false
        webSocket?.close(1000, "Session ended")
        webSocket = null
    }
}
