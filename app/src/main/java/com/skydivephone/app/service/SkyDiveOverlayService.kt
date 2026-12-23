package com.skydivephone.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.skydivephone.app.MainActivity
import com.skydivephone.app.R
import com.skydivephone.app.SkyDiveApp
import com.skydivephone.app.data.SkyDiveConfig
import com.skydivephone.app.live.DemoScriptEngine
import com.skydivephone.app.live.GeminiLiveClient
import com.skydivephone.app.live.LiveAudioEngine
import com.skydivephone.app.model.AgentMode
import com.skydivephone.app.model.ConfirmationRequest
import com.skydivephone.app.model.MarkType
import com.skydivephone.app.model.OverlayMark
import com.skydivephone.app.model.RiskLevel
import com.skydivephone.app.model.SessionPhase
import com.skydivephone.app.model.SessionUiSnapshot
import com.skydivephone.app.model.TranscriptItem
import com.skydivephone.app.overlay.FloatingPillController
import com.skydivephone.app.overlay.InkLayerView
import com.skydivephone.app.safety.SafetyGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Foreground overlay service combining:
 * - Click-through InkLayerView (cursor, tap ripples, rings, boxes, arrows, freehand, notes)
 * - Draggable top-center FloatingPillController
 * - Official Gemini Live API WebSocket session (audio 16k/24k + 1 FPS JPEG screen + tool calls)
 * - Offline Demo mode for testing every Skydive feature with zero API key
 * - Real-time SafetyGate checks & confirmation prompts
 */
class SkyDiveOverlayService : Service(), GeminiLiveClient.Listener, FloatingPillController.Callbacks {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var windowManager: WindowManager
    private var inkLayer: InkLayerView? = null
    private var pillController: FloatingPillController? = null

    private var liveClient: GeminiLiveClient? = null
    private var audioEngine: LiveAudioEngine? = null
    private var screenLoopJob: Job? = null
    private var demoJob: Job? = null

    private val marks = mutableListOf<OverlayMark>()
    private val transcripts = mutableListOf<TranscriptItem>()
    private var pendingConfirm: ConfirmationRequest? = null
    private var isMicMuted = true
    private var isDemoMode = false
    private var lastAmplitude = 0f
    private var taskCancelled = false
    private var currentPhase = SessionPhase.IDLE
    private var currentStatus = "Ready"
    private var lastReply = ""
    private var lastInputBuffer = StringBuilder()
    private var lastOutputBuffer = StringBuilder()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                shutdownAll()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_DEMO -> {
                startAsForeground()
                ensureOverlaysAttached()
                runDemo(intent.getStringExtra(EXTRA_PROMPT) ?: "Show me where to tap")
            }
            ACTION_SHOW, null -> {
                startAsForeground()
                ensureOverlaysAttached()
                val cfg = SkyDiveConfig.state.value
                if (cfg.agentMode == AgentMode.DEMO) {
                    runDemo("Guide me on this screen")
                } else {
                    pushState(SessionPhase.IDLE, if (cfg.hasApiKey) "Tap mic or type" else "Add Gemini key", "")
                }
            }
        }
        return START_STICKY
    }

    private fun startAsForeground() {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, SkyDiveOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, SkyDiveApp.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_skydive)
            .setContentTitle("SkyDive Phone active")
            .setContentText("Tap Stop to end overlay & live session.")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun ensureOverlaysAttached() {
        if (!Settings.canDrawOverlays(this)) {
            pushState(SessionPhase.ERROR, "Overlay permission off", "Enable Display over other apps in Settings.")
            return
        }

        if (inkLayer == null) {
            val view = InkLayerView(this).apply {
                val cfg = SkyDiveConfig.state.value
                setNoteStyle(cfg.noteBgColor, cfg.noteTextColor, cfg.accentColor)
            }
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            runCatching { windowManager.addView(view, lp) }
            inkLayer = view
        }

        if (pillController == null) {
            pillController = FloatingPillController(this, windowManager, this).also { it.attach() }
        }
    }

    private fun ensureLiveConnected(): Boolean {
        if (isDemoMode) return false
        val key = SkyDiveConfig.getApiKey()
        if (key.isBlank()) {
            pushState(
                SessionPhase.ERROR,
                "API key needed",
                "Paste your Gemini API key in Settings, or switch to Offline Demo mode."
            )
            return false
        }
        val client = liveClient ?: GeminiLiveClient(this).also { liveClient = it }
        if (client.isReady) return true

        val cfg = SkyDiveConfig.state.value
        pushState(SessionPhase.CONNECTING, "Connecting Gemini…", "")
        client.connect(key, cfg, SkyDiveConfig.getMemoryNotes())
        return true
    }

    private fun ensureAudioEngine(): LiveAudioEngine =
        audioEngine ?: LiveAudioEngine(
            scope = scope,
            onMicChunk = { chunk -> liveClient?.sendAudioChunk(chunk) },
            onAmplitude = { amp ->
                scope.launch {
                    lastAmplitude = amp
                    pillController?.updateWaveform(amp, !isMicMuted || currentPhase == SessionPhase.SPEAKING)
                }
            }
        ).also { audioEngine = it }

    private fun startScreenStreamLoop() {
        screenLoopJob?.cancel()
        if (!SkyDiveConfig.state.value.shareLiveScreen) return
        screenLoopJob = scope.launch(Dispatchers.IO) {
            val fps = SkyDiveConfig.state.value.frameFps.coerceIn(0.25f, 2.0f)
            val intervalMs = (1000f / fps).toLong()
            while (isActive) {
                val client = liveClient
                val a11y = SkyDiveAccessibilityService.instance
                if (client?.isReady == true && a11y != null) {
                    val jpeg = a11y.captureFrameJpeg(maxWidth = 640, quality = 66, skipIfUnchanged = true)
                    if (jpeg != null) {
                        client.sendVideoFrame(jpeg)
                    }
                }
                delay(intervalMs)
            }
        }
    }

    private fun runDemo(prompt: String) {
        demoJob?.cancel()
        taskCancelled = false
        isDemoMode = true
        isMicMuted = false
        addTranscript(TranscriptItem.Speaker.USER, prompt)
        demoJob = scope.launch {
            DemoScriptEngine.run(
                prompt = prompt,
                speed = SkyDiveConfig.state.value.actionSpeed,
                isCancelled = { taskCancelled },
                host = object : DemoScriptEngine.Host {
                    override fun setStatus(text: String) {
                        pushState(SessionPhase.ACTING, text, lastReply)
                    }

                    override fun setReply(text: String) {
                        pushState(SessionPhase.ACTING, currentStatus, text)
                        addTranscript(TranscriptItem.Speaker.ASSISTANT, text)
                    }

                    override fun setAmplitude(level: Float) {
                        lastAmplitude = level
                        pillController?.updateWaveform(level, true)
                    }

                    override fun moveCursor(normX: Float, normY: Float, showClick: Boolean) {
                        inkLayer?.moveCursor(normX, normY, showClick)
                    }

                    override fun addMark(mark: OverlayMark) {
                        marks.add(mark)
                        inkLayer?.setMarks(marks)
                        pillController?.updateMarks(marks)
                    }

                    override fun clearMarks() {
                        marks.clear()
                        inkLayer?.clearAll()
                        pillController?.updateMarks(marks)
                    }

                    override fun requestDemoConfirm(
                        actionName: String,
                        summary: String,
                        reason: String,
                        risk: RiskLevel
                    ) {
                        val req = ConfirmationRequest(
                            actionName = actionName,
                            summary = summary,
                            reason = reason,
                            riskLevel = risk,
                            onApprove = {
                                pendingConfirm = null
                                pushState(SessionPhase.IDLE, "Demo approved ✓", "Simulated send completed safely.")
                                addTranscript(TranscriptItem.Speaker.SAFETY, "Approved demo action: $actionName")
                            },
                            onDeny = {
                                pendingConfirm = null
                                pushState(SessionPhase.IDLE, "Demo denied", "Action skipped — you stayed in control.")
                                addTranscript(TranscriptItem.Speaker.SAFETY, "Denied demo action: $actionName")
                            }
                        )
                        pendingConfirm = req
                        pillController?.showConfirmation(req)
                        pushState(SessionPhase.WAITING_CONFIRMATION, "Needs approval", lastReply)
                    }
                }
            )
        }
    }

    // === FloatingPillController.Callbacks ===

    override fun onToggleMic() {
        isMicMuted = !isMicMuted
        if (SkyDiveConfig.state.value.agentMode == AgentMode.DEMO) {
            if (!isMicMuted) runDemo("Show me around this screen")
            return
        }
        val engine = ensureAudioEngine()
        engine.setMuted(isMicMuted)
        if (!isMicMuted) {
            if (!ensureLiveConnected()) {
                isMicMuted = true
                return
            }
            engine.startCapture()
            pushState(SessionPhase.LISTENING, "Listening…", lastReply)
        } else {
            pushState(SessionPhase.IDLE, "Mic muted", lastReply)
        }
    }

    override fun onSubmitText(text: String) {
        addTranscript(TranscriptItem.Speaker.USER, text)
        if (SkyDiveConfig.state.value.agentMode == AgentMode.DEMO || text.startsWith("/demo", ignoreCase = true)) {
            runDemo(text.removePrefix("/demo").trim().ifBlank { "Guide me on this screen" })
            return
        }
        isDemoMode = false
        taskCancelled = false
        if (!ensureLiveConnected()) return
        scope.launch {
            // Wait briefly for setupComplete if connecting for the first time
            repeat(20) {
                if (liveClient?.isReady == true) return@repeat
                delay(150)
            }
            if (liveClient?.isReady == true) {
                // Always send a fresh frame alongside text if available
                SkyDiveAccessibilityService.instance?.captureFrameJpeg(skipIfUnchanged = false)?.let {
                    liveClient?.sendVideoFrame(it)
                }
                liveClient?.sendText(text)
                pushState(SessionPhase.THINKING, "Thinking…", lastReply)
            } else {
                pushState(SessionPhase.ERROR, "Connection timeout", "Check network and Gemini API key.")
            }
        }
    }

    override fun onStopTask() {
        taskCancelled = true
        demoJob?.cancel()
        audioEngine?.interruptPlayback()
        pendingConfirm?.onDeny?.invoke()
        pendingConfirm = null
        pillController?.showConfirmation(null)
        pushState(SessionPhase.PAUSED, "Stopped", "Task stopped. Double-tap ■ to close.")
    }

    override fun onEmergencyStop() {
        shutdownAll()
        stopSelf()
    }

    override fun onCloseOverlay() {
        shutdownAll()
        stopSelf()
    }

    override fun onRemoveMark(markId: String) {
        marks.removeAll { it.id == markId }
        inkLayer?.setMarks(marks)
        pillController?.updateMarks(marks)
        pushState(currentPhase, currentStatus, lastReply)
    }

    override fun onClearAllMarks() {
        marks.clear()
        inkLayer?.clearAll()
        pillController?.updateMarks(marks)
        pushState(currentPhase, currentStatus, lastReply)
    }

    // === GeminiLiveClient.Listener ===

    override fun onSetupComplete() {
        scope.launch {
            pushState(
                if (isMicMuted) SessionPhase.IDLE else SessionPhase.LISTENING,
                if (isMicMuted) "Live ready" else "Listening…",
                ""
            )
            addTranscript(TranscriptItem.Speaker.SYSTEM, "Connected to ${SkyDiveConfig.state.value.modelName}")
            startScreenStreamLoop()
        }
    }

    override fun onAudioOut(pcm24k: ByteArray) {
        ensureAudioEngine().playPcm24k(pcm24k)
        scope.launch {
            if (currentPhase != SessionPhase.SPEAKING) {
                pushState(SessionPhase.SPEAKING, "Speaking…", lastReply)
            }
        }
    }

    override fun onInputTranscript(text: String) {
        scope.launch {
            lastInputBuffer.append(text)
            pushState(SessionPhase.LISTENING, "Listening…", lastReply)
        }
    }

    override fun onOutputTranscript(text: String) {
        scope.launch {
            lastOutputBuffer.append(text)
            pushState(currentPhase, currentStatus, lastOutputBuffer.toString().trim())
        }
    }

    override fun onInterrupted() {
        audioEngine?.interruptPlayback()
        scope.launch {
            lastOutputBuffer.clear()
            pushState(SessionPhase.LISTENING, "Listening…", "")
        }
    }

    override fun onTurnComplete() {
        audioEngine?.markTurnDone()
        scope.launch {
            if (lastInputBuffer.isNotBlank()) {
                addTranscript(TranscriptItem.Speaker.USER, lastInputBuffer.toString().trim())
                lastInputBuffer.clear()
            }
            if (lastOutputBuffer.isNotBlank()) {
                addTranscript(TranscriptItem.Speaker.ASSISTANT, lastOutputBuffer.toString().trim())
                lastOutputBuffer.clear()
            }
            pushState(
                if (isMicMuted) SessionPhase.IDLE else SessionPhase.LISTENING,
                if (isMicMuted) "Ready" else "Listening…",
                lastReply
            )
        }
    }

    override fun onGoAway(timeLeft: String) {
        scope.launch {
            addTranscript(TranscriptItem.Speaker.SYSTEM, "Session rotating ($timeLeft), reconnecting…")
            liveClient?.disconnect()
            ensureLiveConnected()
        }
    }

    override fun onError(message: String) {
        scope.launch {
            pushState(SessionPhase.ERROR, "Error", message.take(120))
            addTranscript(TranscriptItem.Speaker.SYSTEM, "Error: $message")
        }
    }

    override fun onClosed(code: Int, reason: String) {
        scope.launch {
            if (code != 1000 && currentPhase != SessionPhase.IDLE) {
                pushState(SessionPhase.PAUSED, "Disconnected ($code)", reason)
            }
        }
    }

    override fun onToolCall(id: String, name: String, args: JSONObject) {
        scope.launch {
            executeToolCall(id, name, args)
        }
    }

    private suspend fun executeToolCall(id: String, name: String, args: JSONObject) {
        val a11y = SkyDiveAccessibilityService.instance
        val cfg = SkyDiveConfig.state.value
        val activePkg = a11y?.currentPackage.orEmpty()
        val label = args.optString("label", args.optString("name", ""))
        val textArg = args.optString("text", "")

        val targetNodeIsPassword = when (name) {
            "type_text" -> a11y?.isFocusedNodePassword() == true
            "tap", "long_press" -> {
                val x = args.optDouble("x", 500.0).toFloat()
                val y = args.optDouble("y", 500.0).toFloat()
                a11y?.findNodeAt(x, y)?.isPassword == true
            }
            else -> false
        }

        val decision = SafetyGate.evaluate(
            toolName = name,
            mode = cfg.agentMode,
            targetLabel = label,
            textToType = textArg,
            targetIsPassword = targetNodeIsPassword,
            activePackage = activePkg
        )

        if (decision.blockedHard) {
            addTranscript(TranscriptItem.Speaker.SAFETY, "Blocked $name: ${decision.reason}")
            liveClient?.sendToolResponse(
                id,
                name,
                JSONObject().put("status", "blocked").put("reason", decision.reason)
            )
            pushState(SessionPhase.PAUSED, "Protected", decision.reason)
            return
        }

        if (decision.requiresConfirmation) {
            pushState(SessionPhase.WAITING_CONFIRMATION, "Confirm action", decision.reason)
            val req = ConfirmationRequest(
                actionName = name,
                summary = if (label.isNotBlank()) "Target: $label" else args.toString().take(80),
                reason = decision.reason,
                riskLevel = decision.riskLevel,
                onApprove = {
                    pendingConfirm = null
                    scope.launch {
                        val result = performToolNow(name, args, a11y)
                        liveClient?.sendToolResponse(id, name, result)
                        addTranscript(TranscriptItem.Speaker.ACTION, "Approved $name")
                        pushState(SessionPhase.ACTING, "Running $name…", lastReply)
                    }
                },
                onDeny = {
                    pendingConfirm = null
                    liveClient?.sendToolResponse(
                        id,
                        name,
                        JSONObject().put("status", "denied_by_user")
                    )
                    addTranscript(TranscriptItem.Speaker.SAFETY, "User denied $name")
                    pushState(SessionPhase.IDLE, "Action denied", lastReply)
                }
            )
            pendingConfirm = req
            pillController?.showConfirmation(req)
            return
        }

        val result = performToolNow(name, args, a11y)
        liveClient?.sendToolResponse(id, name, result)
    }

    private suspend fun performToolNow(
        name: String,
        args: JSONObject,
        a11y: SkyDiveAccessibilityService?
    ): JSONObject {
        val cfg = SkyDiveConfig.state.value
        val speed = cfg.actionSpeed
        return when (name) {
            "draw_circle" -> {
                val mark = OverlayMark(
                    type = MarkType.CIRCLE,
                    x = args.optDouble("x", 500.0).toFloat(),
                    y = args.optDouble("y", 500.0).toFloat(),
                    radius = args.optDouble("radius", 65.0).toFloat(),
                    label = args.optString("label", ""),
                    colorHex = args.optString("color", cfg.accentColor)
                )
                marks.add(mark)
                inkLayer?.setMarks(marks)
                pillController?.updateMarks(marks)
                JSONObject().put("status", "ok")
            }
            "draw_box" -> {
                val mark = OverlayMark(
                    type = MarkType.BOX,
                    x = args.optDouble("x1", 300.0).toFloat(),
                    y = args.optDouble("y1", 300.0).toFloat(),
                    x2 = args.optDouble("x2", 700.0).toFloat(),
                    y2 = args.optDouble("y2", 500.0).toFloat(),
                    label = args.optString("label", ""),
                    colorHex = args.optString("color", cfg.accentColor)
                )
                marks.add(mark)
                inkLayer?.setMarks(marks)
                pillController?.updateMarks(marks)
                JSONObject().put("status", "ok")
            }
            "draw_arrow" -> {
                val mark = OverlayMark(
                    type = MarkType.ARROW,
                    x = args.optDouble("x1", 300.0).toFloat(),
                    y = args.optDouble("y1", 600.0).toFloat(),
                    x2 = args.optDouble("x2", 500.0).toFloat(),
                    y2 = args.optDouble("y2", 400.0).toFloat(),
                    label = args.optString("label", ""),
                    colorHex = args.optString("color", cfg.accentColor)
                )
                marks.add(mark)
                inkLayer?.setMarks(marks)
                pillController?.updateMarks(marks)
                JSONObject().put("status", "ok")
            }
            "draw_stroke" -> {
                val ptsArr = args.optJSONArray("points")
                val pts = mutableListOf<Pair<Float, Float>>()
                if (ptsArr != null) {
                    for (i in 0 until ptsArr.length()) {
                        val p = ptsArr.optJSONObject(i) ?: continue
                        pts.add(p.optDouble("x", 0.0).toFloat() to p.optDouble("y", 0.0).toFloat())
                    }
                }
                marks.add(
                    OverlayMark(
                        type = MarkType.FREEHAND,
                        x = pts.firstOrNull()?.first ?: 0f,
                        y = pts.firstOrNull()?.second ?: 0f,
                        points = pts,
                        colorHex = args.optString("color", cfg.accentColor)
                    )
                )
                inkLayer?.setMarks(marks)
                pillController?.updateMarks(marks)
                JSONObject().put("status", "ok")
            }
            "show_note" -> {
                marks.add(
                    OverlayMark(
                        type = MarkType.CALLOUT,
                        x = args.optDouble("x", 180.0).toFloat(),
                        y = args.optDouble("y", 280.0).toFloat(),
                        label = args.optString("text", "")
                    )
                )
                inkLayer?.setMarks(marks)
                pillController?.updateMarks(marks)
                JSONObject().put("status", "ok")
            }
            "clear_annotations" -> {
                onClearAllMarks()
                JSONObject().put("status", "cleared")
            }
            "set_note_style" -> {
                val bg = args.optString("bgColor", cfg.noteBgColor)
                val tx = args.optString("textColor", cfg.noteTextColor)
                val ac = args.optString("accentColor", cfg.accentColor)
                SkyDiveConfig.setNoteStyle(bg, tx, ac)
                inkLayer?.setNoteStyle(bg, tx, ac)
                JSONObject().put("status", "styled")
            }
            "update_memory" -> {
                val note = args.optString("note", "").trim()
                if (note.isNotEmpty()) SkyDiveConfig.appendMemoryNote(note)
                JSONObject().put("status", "saved")
            }
            "read_screen_elements" -> {
                if (a11y == null) JSONObject().put("error", "Accessibility service not enabled")
                else a11y.readScreenElements()
            }
            "tap" -> {
                if (a11y == null) return JSONObject().put("error", "Accessibility service not enabled")
                val x = args.optDouble("x", 500.0).toFloat()
                val y = args.optDouble("y", 500.0).toFloat()
                pushState(SessionPhase.ACTING, "Tapping…", lastReply)
                inkLayer?.moveCursor(x, y, showRipple = true)
                delay(speed.cursorMs)
                val ok = a11y.tap(x, y)
                delay(speed.settleMs)
                addTranscript(TranscriptItem.Speaker.ACTION, "tap(${x.toInt()}, ${y.toInt()})")
                JSONObject().put("status", if (ok) "ok" else "failed")
            }
            "long_press" -> {
                if (a11y == null) return JSONObject().put("error", "Accessibility service not enabled")
                val x = args.optDouble("x", 500.0).toFloat()
                val y = args.optDouble("y", 500.0).toFloat()
                inkLayer?.moveCursor(x, y, showRipple = true)
                delay(speed.cursorMs)
                val ok = a11y.longPress(x, y, args.optLong("durationMs", 600L))
                delay(speed.settleMs)
                JSONObject().put("status", if (ok) "ok" else "failed")
            }
            "swipe" -> {
                if (a11y == null) return JSONObject().put("error", "Accessibility service not enabled")
                val x1 = args.optDouble("x1", 500.0).toFloat()
                val y1 = args.optDouble("y1", 700.0).toFloat()
                val x2 = args.optDouble("x2", 500.0).toFloat()
                val y2 = args.optDouble("y2", 300.0).toFloat()
                inkLayer?.moveCursor(x1, y1, false)
                delay(speed.cursorMs / 2)
                inkLayer?.moveCursor(x2, y2, false)
                val ok = a11y.swipe(x1, y1, x2, y2, args.optLong("durationMs", 320L))
                delay(speed.settleMs)
                JSONObject().put("status", if (ok) "ok" else "failed")
            }
            "scroll" -> {
                if (a11y == null) return JSONObject().put("error", "Accessibility service not enabled")
                val dir = args.optString("direction", "down")
                val ok = a11y.scroll(dir)
                delay(speed.settleMs)
                addTranscript(TranscriptItem.Speaker.ACTION, "scroll($dir)")
                JSONObject().put("status", if (ok) "ok" else "failed")
            }
            "type_text" -> {
                if (a11y == null) return JSONObject().put("error", "Accessibility service not enabled")
                val (ok, msg) = a11y.typeText(args.optString("text", ""), args.optBoolean("clearFirst", false))
                addTranscript(TranscriptItem.Speaker.ACTION, "type_text: $msg")
                JSONObject().put("status", if (ok) "ok" else "failed").put("message", msg)
            }
            "press_back" -> JSONObject().put("status", if (a11y?.pressBack() == true) "ok" else "failed")
            "press_home" -> JSONObject().put("status", if (a11y?.pressHome() == true) "ok" else "failed")
            "press_recents" -> JSONObject().put("status", if (a11y?.pressRecents() == true) "ok" else "failed")
            "launch_app" -> {
                if (a11y == null) return JSONObject().put("error", "Accessibility service not enabled")
                val (ok, msg) = a11y.launchApp(args.optString("name", ""))
                delay(speed.settleMs + 250L)
                addTranscript(TranscriptItem.Speaker.ACTION, msg)
                JSONObject().put("status", if (ok) "ok" else "failed").put("message", msg)
            }
            else -> JSONObject().put("error", "Unknown tool: $name")
        }
    }

    private fun pushState(phase: SessionPhase, status: String, reply: String) {
        currentPhase = phase
        currentStatus = status
        lastReply = reply
        pillController?.updateStatus(phase, status, isMicMuted, reply)
        _sessionState.value = SessionUiSnapshot(
            isOverlayVisible = pillController != null,
            phase = phase,
            statusText = status,
            lastReply = reply,
            isMicMuted = isMicMuted,
            isDemoMode = isDemoMode,
            amplitude = lastAmplitude,
            marksCount = marks.size,
            activeApp = SkyDiveAccessibilityService.instance?.currentPackage.orEmpty(),
            transcripts = transcripts.toList()
        )
    }

    private fun addTranscript(speaker: TranscriptItem.Speaker, text: String) {
        transcripts.add(TranscriptItem(speaker = speaker, text = text))
        if (transcripts.size > 60) transcripts.removeAt(0)
        _sessionState.value = _sessionState.value.copy(transcripts = transcripts.toList())
    }

    private fun shutdownAll() {
        taskCancelled = true
        demoJob?.cancel()
        screenLoopJob?.cancel()
        liveClient?.disconnect()
        liveClient = null
        audioEngine?.release()
        audioEngine = null
        pendingConfirm = null
        pillController?.detach()
        pillController = null
        inkLayer?.let { v -> runCatching { windowManager.removeView(v) } }
        inkLayer = null
        marks.clear()
        _sessionState.value = _sessionState.value.copy(
            isOverlayVisible = false,
            phase = SessionPhase.IDLE,
            statusText = "Ready",
            isMicMuted = true,
            marksCount = 0
        )
    }

    override fun onDestroy() {
        shutdownAll()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_SHOW = "com.skydivephone.app.SHOW"
        const val ACTION_DEMO = "com.skydivephone.app.DEMO"
        const val ACTION_STOP = "com.skydivephone.app.STOP"
        const val EXTRA_PROMPT = "prompt"
        private const val NOTIF_ID = 4201

        private val _sessionState = MutableStateFlow(SessionUiSnapshot())
        val sessionState: StateFlow<SessionUiSnapshot> = _sessionState.asStateFlow()
    }
}
