package com.skydivephone.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.skydivephone.app.model.ConfirmationRequest
import com.skydivephone.app.model.OverlayMark
import com.skydivephone.app.model.SessionPhase
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * Exact Skydive-inspired floating capsule bar rendered via SYSTEM_ALERT_WINDOW:
 * - Starts top-center, draggable to top-left/top-right corners or anywhere vertically.
 * - Shows glowing sky-blue orb, animated live waveform bars, Mic toggle, Stop button, Expand chevron, and × close.
 * - Expands inline for typing mid-session, viewing live reply text, clearing individual marks with ×, and approving risky actions.
 * - Double-tapping Stop (within 1s) triggers an emergency full-session stop (mobile equivalent of double-Esc).
 */
class FloatingPillController(
    private val context: Context,
    private val windowManager: WindowManager,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onToggleMic()
        fun onSubmitText(text: String)
        fun onStopTask()
        fun onEmergencyStop()
        fun onCloseOverlay()
        fun onRemoveMark(markId: String)
        fun onClearAllMarks()
    }

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * density).toInt()

    private var rootView: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null

    private var orbDot: View? = null
    private var statusTextView: TextView? = null
    private var waveformContainer: LinearLayout? = null
    private val waveBars = mutableListOf<View>()
    private var micButton: TextView? = null
    private var stopButton: TextView? = null
    private var expandButton: TextView? = null

    private var expandedPanel: LinearLayout? = null
    private var promptInput: EditText? = null
    private var replyView: TextView? = null
    private var marksChipRow: LinearLayout? = null
    private var confirmCard: LinearLayout? = null
    private var confirmTitle: TextView? = null
    private var confirmReason: TextView? = null
    private var confirmAllowBtn: Button? = null
    private var confirmDenyBtn: Button? = null

    private var isExpanded = false
    private var isFocusable = false
    private var lastStopTapMs = 0L
    private var waveTick = 0f

    @SuppressLint("ClickableViewAccessibility")
    fun attach() {
        if (rootView != null) return

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }

        // === TOP CAPSULE PILL ===
        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(7), dp(8), dp(7))
            background = roundedBg("#F00C1018", "#554DA3FF", 999f, 1.4f)
            elevation = dp(10).toFloat()
        }

        // Glowing Skydive orb / drag handle
        val orb = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply {
                marginEnd = dp(8)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#4DA3FF"))
                setStroke(dp(2), Color.parseColor("#DCEEFF"))
            }
        }
        orbDot = orb
        pill.addView(orb)

        // Status + live waveform column
        val centerCol = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
        }

        val waveRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(20)).apply {
                marginEnd = dp(8)
            }
        }
        waveBars.clear()
        repeat(5) { idx ->
            val bar = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(3), dp(6 + (idx % 2) * 4)).apply {
                    marginEnd = dp(2)
                }
                background = roundedBg("#8FC7FF", "#00000000", 99f, 0f)
            }
            waveBars.add(bar)
            waveRow.addView(bar)
        }
        waveformContainer = waveRow
        centerCol.addView(waveRow)

        val statusTv = TextView(context).apply {
            text = "SkyDive ready"
            textSize = 12.5f
            setTextColor(Color.parseColor("#F0F6FF"))
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
        }
        statusTextView = statusTv
        centerCol.addView(statusTv)
        pill.addView(centerCol)

        // Mic button (toggle listening / mute waveform)
        val micBtn = TextView(context).apply {
            text = "🎤"
            textSize = 14f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(4) }
            background = roundedBg("#264DA3FF", "#664DA3FF", 99f, 1f)
            setOnClickListener { callbacks.onToggleMic() }
        }
        micButton = micBtn
        pill.addView(micBtn)

        // Stop button (single tap stops task, double tap stops entire session)
        val stopBtn = TextView(context).apply {
            text = "■"
            textSize = 11f
            setTextColor(Color.parseColor("#FFECEF"))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(4) }
            background = roundedBg("#D93848", "#33FFFFFF", 99f, 1f)
            setOnClickListener {
                val now = SystemClock.uptimeMillis()
                if (now - lastStopTapMs <= 1000L) {
                    callbacks.onEmergencyStop()
                } else {
                    lastStopTapMs = now
                    callbacks.onStopTask()
                }
            }
        }
        stopButton = stopBtn
        pill.addView(stopBtn)

        // Expand/collapse button
        val expBtn = TextView(context).apply {
            text = "▾"
            textSize = 14f
            setTextColor(Color.parseColor("#C8DCF5"))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(28)).apply { marginEnd = dp(2) }
            setOnClickListener { toggleExpanded() }
        }
        expandButton = expBtn
        pill.addView(expBtn)

        // Close / minimize ×
        val closeBtn = TextView(context).apply {
            text = "×"
            textSize = 17f
            setTextColor(Color.parseColor("#9FB4CE"))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(28))
            setOnClickListener { callbacks.onCloseOverlay() }
        }
        pill.addView(closeBtn)

        container.addView(
            pill,
            LinearLayout.LayoutParams(dp(320), ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        // === EXPANDED PANEL (text input, reply preview, marks × chips) ===
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundedBg("#F20E131D", "#404DA3FF", 20f, 1f)
            layoutParams = LinearLayout.LayoutParams(dp(320), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6)
            }
        }

        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val input = EditText(context).apply {
            hint = "Ask or steer SkyDive…"
            setHintTextColor(Color.parseColor("#7D93AF"))
            setTextColor(Color.parseColor("#F5F9FF"))
            textSize = 13f
            maxLines = 2
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_SEND
            background = roundedBg("#1A2233", "#33FFFFFF", 14f, 1f)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            setOnFocusChangeListener { _, focused ->
                if (!focused) setWindowFocusable(false)
            }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    val txt = text.toString().trim()
                    if (txt.isNotEmpty()) {
                        callbacks.onSubmitText(txt)
                        setText("")
                        setWindowFocusable(false)
                    }
                    true
                } else false
            }
        }
        // Enable keyboard focus when the user explicitly taps the prompt box
        input.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_DOWN) {
                setWindowFocusable(true)
            }
            false
        }
        promptInput = input
        inputRow.addView(input)

        val sendBtn = TextView(context).apply {
            text = "Go"
            textSize = 12.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.parseColor("#0B0E14"))
            gravity = Gravity.CENTER
            background = roundedBg("#4DA3FF", "#00000000", 12f, 0f)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            setOnClickListener {
                val txt = input.text.toString().trim()
                if (txt.isNotEmpty()) {
                    callbacks.onSubmitText(txt)
                    input.setText("")
                    setWindowFocusable(false)
                }
            }
        }
        inputRow.addView(sendBtn)
        panel.addView(inputRow)

        val replyTv = TextView(context).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#C7DCF8"))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            }
        }
        replyView = replyTv
        panel.addView(replyTv)

        val chipScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6)
            }
        }
        val chips = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        marksChipRow = chips
        chipScroll.addView(chips)
        panel.addView(chipScroll)

        expandedPanel = panel
        container.addView(panel)

        // === SAFETY CONFIRMATION CARD ===
        val cCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = roundedBg("#F51E151B", "#E6FF5D6C", 18f, 1.5f)
            layoutParams = LinearLayout.LayoutParams(dp(320), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6)
            }
        }
        val cTitle = TextView(context).apply {
            text = "Confirm action"
            textSize = 13.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.parseColor("#FFD6DA"))
        }
        val cReason = TextView(context).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#F5E2E4"))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(4)
                bottomMargin = dp(10)
            }
        }
        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val denyBtn = Button(context).apply {
            text = "Deny"
            isAllCaps = false
            setTextColor(Color.parseColor("#F5E2E4"))
            background = roundedBg("#33FFFFFF", "#44FFFFFF", 12f, 1f)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(8) }
        }
        val allowBtn = Button(context).apply {
            text = "Allow once"
            isAllCaps = false
            setTextColor(Color.parseColor("#0B0E14"))
            background = roundedBg("#FF8A95", "#00000000", 12f, 0f)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
        }
        btnRow.addView(denyBtn)
        btnRow.addView(allowBtn)
        cCard.addView(cTitle)
        cCard.addView(cReason)
        cCard.addView(btnRow)

        confirmCard = cCard
        confirmTitle = cTitle
        confirmReason = cReason
        confirmAllowBtn = allowBtn
        confirmDenyBtn = denyBtn
        container.addView(cCard)

        // Window layout params (top-center capsule just like macOS Skydive)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = dp(42)
        }

        // Make the pill draggable to reposition anywhere (top-left/center/right)
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var dragged = false
        val dragListener = View.OnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = lp.x
                    initialY = lp.y
                    touchX = event.rawX
                    touchY = event.rawY
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 6 || abs(dy) > 6) dragged = true
                    lp.x = initialX + dx
                    lp.y = max(dp(16), initialY + dy)
                    runCatching { windowManager.updateViewLayout(container, lp) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) toggleExpanded()
                    true
                }
                else -> false
            }
        }
        orb.setOnTouchListener(dragListener)
        centerCol.setOnTouchListener(dragListener)

        params = lp
        rootView = container
        runCatching { windowManager.addView(container, lp) }
    }

    fun detach() {
        rootView?.let { v ->
            runCatching { windowManager.removeView(v) }
        }
        rootView = null
        params = null
    }

    fun toggleExpanded() {
        isExpanded = !isExpanded
        expandedPanel?.visibility = if (isExpanded) View.VISIBLE else View.GONE
        expandButton?.text = if (isExpanded) "▴" else "▾"
        if (!isExpanded) setWindowFocusable(false)
    }

    private fun setWindowFocusable(focusable: Boolean) {
        if (isFocusable == focusable) return
        val v = rootView ?: return
        val lp = params ?: return
        isFocusable = focusable
        lp.flags = if (focusable) {
            lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        runCatching { windowManager.updateViewLayout(v, lp) }
    }

    fun updateStatus(phase: SessionPhase, status: String, isMicMuted: Boolean, reply: String) {
        statusTextView?.text = status
        val orbColor = when (phase) {
            SessionPhase.LISTENING -> "#4DA3FF"
            SessionPhase.ACTING -> "#5CE1E6"
            SessionPhase.SPEAKING -> "#8CC5FF"
            SessionPhase.WAITING_CONFIRMATION -> "#FF6B78"
            SessionPhase.ERROR -> "#FF5A65"
            SessionPhase.PAUSED -> "#FBBF24"
            else -> "#64748B"
        }
        (orbDot?.background as? GradientDrawable)?.setColor(Color.parseColor(orbColor))

        micButton?.apply {
            text = if (isMicMuted) "🔇" else "🎤"
            background = if (isMicMuted) {
                roundedBg("#22FFFFFF", "#33FFFFFF", 99f, 1f)
            } else {
                roundedBg("#4DA3FF", "#A7D2FF", 99f, 1.2f)
            }
        }

        if (reply.isNotBlank()) {
            replyView?.text = reply
            replyView?.visibility = View.VISIBLE
        } else {
            replyView?.visibility = View.GONE
        }
    }

    fun updateWaveform(amplitude: Float, active: Boolean) {
        waveTick += 0.55f
        waveBars.forEachIndexed { idx, bar ->
            val phase = sin(waveTick + idx * 0.9f).toFloat()
            val heightDp = if (active) {
                (6f + (amplitude * 14f + 4f) * (0.45f + 0.55f * abs(phase))).coerceIn(5f, 20f)
            } else {
                5f
            }
            val lp = bar.layoutParams
            lp.height = dp(heightDp.toInt())
            bar.layoutParams = lp
            bar.alpha = if (active) 1f else 0.35f
        }
    }

    fun updateMarks(marks: List<OverlayMark>) {
        val row = marksChipRow ?: return
        row.removeAllViews()
        if (marks.isEmpty()) return

        val clearAll = TextView(context).apply {
            text = "Clear all ×"
            textSize = 11f
            setTextColor(Color.parseColor("#FFB4BC"))
            setPadding(dp(9), dp(4), dp(9), dp(4))
            background = roundedBg("#33FF5D6C", "#55FF5D6C", 99f, 1f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { callbacks.onClearAllMarks() }
        }
        row.addView(clearAll)

        marks.take(6).forEach { m ->
            val label = m.label.ifBlank { m.type.name.lowercase() }.take(16)
            val chip = TextView(context).apply {
                text = "$label ×"
                textSize = 11f
                setTextColor(Color.parseColor("#DCEBFF"))
                setPadding(dp(9), dp(4), dp(9), dp(4))
                background = roundedBg("#264DA3FF", "#444DA3FF", 99f, 1f)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener { callbacks.onRemoveMark(m.id) }
            }
            row.addView(chip)
        }
    }

    fun showConfirmation(req: ConfirmationRequest?) {
        val card = confirmCard ?: return
        if (req == null) {
            card.visibility = View.GONE
            return
        }
        confirmTitle?.text = "Confirm: ${req.actionName}"
        confirmReason?.text = "${req.summary}\n${req.reason}"
        confirmAllowBtn?.setOnClickListener {
            card.visibility = View.GONE
            req.onApprove()
        }
        confirmDenyBtn?.setOnClickListener {
            card.visibility = View.GONE
            req.onDeny()
        }
        card.visibility = View.VISIBLE
    }

    private fun roundedBg(fillHex: String, strokeHex: String, radiusDp: Float, strokeDp: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * density
            setColor(Color.parseColor(fillHex))
            if (strokeDp > 0f) {
                setStroke((strokeDp * density).toInt().coerceAtLeast(1), Color.parseColor(strokeHex))
            }
        }
}
