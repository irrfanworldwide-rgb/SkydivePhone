package com.skydivephone.app.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import com.skydivephone.app.model.MarkType
import com.skydivephone.app.model.OverlayMark
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Click-through full-screen Canvas overlay replicating Skydive's visual layer:
 * - Animated pearl/sky-blue cursor with smooth spring interpolation and click ripples
 * - Glowing circles, rounded boxes, arrows, freehand strokes, and styled callout notes
 */
class InkLayerView(context: Context) : View(context) {

    private val marks = mutableListOf<OverlayMark>()
    private val ripples = mutableListOf<Ripple>()

    private var cursorVisible = false
    private var cursorX = 500f
    private var cursorY = 500f
    private var targetCursorX = 500f
    private var targetCursorY = 500f

    private var noteBgColor = Color.parseColor("#E6111622")
    private var noteTextColor = Color.parseColor("#F4F8FF")
    private var accentColor = Color.parseColor("#4DA3FF")

    private val density = resources.displayMetrics.density

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 3.5f * density
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 9f * density
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13.5f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private data class Ripple(val normX: Float, val normY: Float, val startMs: Long, val color: Int)

    fun setNoteStyle(bgHex: String, textHex: String, accentHex: String) {
        noteBgColor = safeColor(bgHex, noteBgColor)
        noteTextColor = safeColor(textHex, noteTextColor)
        accentColor = safeColor(accentHex, accentColor)
        invalidate()
    }

    fun setMarks(newMarks: List<OverlayMark>) {
        marks.clear()
        marks.addAll(newMarks)
        invalidate()
    }

    fun moveCursor(normX: Float, normY: Float, showRipple: Boolean = false) {
        if (!cursorVisible) {
            cursorX = normX
            cursorY = normY
            cursorVisible = true
        }
        targetCursorX = normX.coerceIn(0f, 1000f)
        targetCursorY = normY.coerceIn(0f, 1000f)
        if (showRipple) {
            ripples.add(Ripple(targetCursorX, targetCursorY, SystemClock.uptimeMillis(), accentColor))
        }
        invalidate()
    }

    fun hideCursor() {
        cursorVisible = false
        invalidate()
    }

    fun clearAll() {
        marks.clear()
        ripples.clear()
        cursorVisible = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        val now = SystemClock.uptimeMillis()
        var needsNextFrame = false

        // Draw marks
        for (m in marks) {
            val col = safeColor(m.colorHex, accentColor)
            val cx = (m.x / 1000f) * w
            val cy = (m.y / 1000f) * h
            val x2 = (m.x2 / 1000f) * w
            val y2 = (m.y2 / 1000f) * h

            when (m.type) {
                MarkType.CIRCLE -> {
                    val r = (m.radius / 1000f) * min(w, h)
                    glowPaint.color = withAlpha(col, 72)
                    canvas.drawCircle(cx, cy, r, glowPaint)
                    strokePaint.color = col
                    strokePaint.strokeWidth = 3.2f * density
                    canvas.drawCircle(cx, cy, r, strokePaint)
                    if (m.label.isNotBlank()) {
                        drawPillLabel(canvas, cx, cy - r - 18f * density, m.label, col)
                    }
                }
                MarkType.BOX -> {
                    val rect = RectF(min(cx, x2), min(cy, y2), maxOf(cx, x2), maxOf(cy, y2))
                    val rad = 14f * density
                    fillPaint.color = withAlpha(col, 28)
                    canvas.drawRoundRect(rect, rad, rad, fillPaint)
                    glowPaint.color = withAlpha(col, 68)
                    canvas.drawRoundRect(rect, rad, rad, glowPaint)
                    strokePaint.color = col
                    strokePaint.strokeWidth = 2.8f * density
                    canvas.drawRoundRect(rect, rad, rad, strokePaint)
                    if (m.label.isNotBlank()) {
                        drawPillLabel(canvas, rect.centerX(), rect.top - 16f * density, m.label, col)
                    }
                }
                MarkType.ARROW -> {
                    glowPaint.color = withAlpha(col, 68)
                    canvas.drawLine(cx, cy, x2, y2, glowPaint)
                    strokePaint.color = col
                    strokePaint.strokeWidth = 3.5f * density
                    canvas.drawLine(cx, cy, x2, y2, strokePaint)
                    drawArrowHead(canvas, cx, cy, x2, y2, col)
                    if (m.label.isNotBlank()) {
                        drawPillLabel(canvas, cx, cy - 16f * density, m.label, col)
                    }
                }
                MarkType.FREEHAND -> {
                    if (m.points.size >= 2) {
                        val path = Path()
                        path.moveTo((m.points[0].first / 1000f) * w, (m.points[0].second / 1000f) * h)
                        for (i in 1 until m.points.size) {
                            path.lineTo((m.points[i].first / 1000f) * w, (m.points[i].second / 1000f) * h)
                        }
                        glowPaint.color = withAlpha(col, 65)
                        canvas.drawPath(path, glowPaint)
                        strokePaint.color = col
                        strokePaint.strokeWidth = 3.2f * density
                        canvas.drawPath(path, strokePaint)
                    }
                }
                MarkType.CALLOUT -> {
                    drawNoteCard(canvas, cx, cy, m.label, w)
                }
                MarkType.RIPPLE -> {
                    val r = (m.radius / 1000f) * min(w, h)
                    strokePaint.color = withAlpha(col, 180)
                    canvas.drawCircle(cx, cy, r, strokePaint)
                }
            }
        }

        // Draw click ripples
        val iter = ripples.iterator()
        while (iter.hasNext()) {
            val rp = iter.next()
            val progress = (now - rp.startMs) / 520f
            if (progress >= 1f) {
                iter.remove()
            } else {
                val px = (rp.normX / 1000f) * w
                val py = (rp.normY / 1000f) * h
                val radius = (10f + progress * 46f) * density
                val alpha = ((1f - progress) * 210f).toInt().coerceIn(0, 255)
                strokePaint.color = withAlpha(rp.color, alpha)
                strokePaint.strokeWidth = (3.5f * (1f - progress * 0.6f)) * density
                canvas.drawCircle(px, py, radius, strokePaint)
                needsNextFrame = true
            }
        }

        // Draw animated pearl cursor
        if (cursorVisible) {
            val dx = targetCursorX - cursorX
            val dy = targetCursorY - cursorY
            if (kotlin.math.abs(dx) > 0.6f || kotlin.math.abs(dy) > 0.6f) {
                cursorX += dx * 0.28f
                cursorY += dy * 0.28f
                needsNextFrame = true
            } else {
                cursorX = targetCursorX
                cursorY = targetCursorY
            }
            val px = (cursorX / 1000f) * w
            val py = (cursorY / 1000f) * h

            // Outer soft halo
            fillPaint.color = withAlpha(accentColor, 65)
            canvas.drawCircle(px, py, 20f * density, fillPaint)
            // Pearl body
            fillPaint.color = Color.parseColor("#F4F8FF")
            canvas.drawCircle(px, py, 10.5f * density, fillPaint)
            // Sky-blue crisp ring
            strokePaint.color = accentColor
            strokePaint.strokeWidth = 2.6f * density
            canvas.drawCircle(px, py, 10.5f * density, strokePaint)
            // Specular highlight
            fillPaint.color = Color.WHITE
            canvas.drawCircle(px - 3f * density, py - 3f * density, 3f * density, fillPaint)
        }

        if (needsNextFrame) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawArrowHead(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int) {
        val angle = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
        val len = 15f * density
        val p = Path().apply {
            moveTo(x2, y2)
            lineTo((x2 - len * cos(angle - 0.5)).toFloat(), (y2 - len * sin(angle - 0.5)).toFloat())
            lineTo((x2 - len * cos(angle + 0.5)).toFloat(), (y2 - len * sin(angle + 0.5)).toFloat())
            close()
        }
        fillPaint.color = color
        canvas.drawPath(p, fillPaint)
    }

    private fun drawPillLabel(canvas: Canvas, cx: Float, cy: Float, text: String, accent: Int) {
        val padH = 10f * density
        val padV = 5f * density
        val tw = labelPaint.measureText(text)
        val rect = RectF(cx - tw / 2f - padH, cy - 12f * density - padV, cx + tw / 2f + padH, cy + 4f * density + padV)
        fillPaint.color = noteBgColor
        canvas.drawRoundRect(rect, 999f, 999f, fillPaint)
        strokePaint.color = withAlpha(accent, 190)
        strokePaint.strokeWidth = 1.4f * density
        canvas.drawRoundRect(rect, 999f, 999f, strokePaint)
        labelPaint.color = noteTextColor
        canvas.drawText(text, cx - tw / 2f, cy + 1f * density, labelPaint)
    }

    private fun drawNoteCard(canvas: Canvas, x: Float, y: Float, text: String, canvasW: Float) {
        val lines = text.split("\n").take(5)
        val padH = 14f * density
        val padV = 10f * density
        val lineH = 19f * density
        val maxLineW = lines.maxOfOrNull { textPaint.measureText(it) } ?: 60f * density
        val cardW = (maxLineW + padH * 2f).coerceAtMost(canvasW * 0.78f)
        val cardH = lines.size * lineH + padV * 2f
        val left = x.coerceIn(14f * density, (canvasW - cardW - 14f * density).coerceAtLeast(14f * density))
        val top = y.coerceAtLeast(60f * density)

        val rect = RectF(left, top, left + cardW, top + cardH)
        fillPaint.color = noteBgColor
        canvas.drawRoundRect(rect, 16f * density, 16f * density, fillPaint)
        strokePaint.color = withAlpha(accentColor, 170)
        strokePaint.strokeWidth = 1.5f * density
        canvas.drawRoundRect(rect, 16f * density, 16f * density, strokePaint)

        textPaint.color = noteTextColor
        var ty = top + padV + 13.5f * density
        for (line in lines) {
            canvas.drawText(line, left + padH, ty, textPaint)
            ty += lineH
        }
    }

    private fun safeColor(hex: String, fallback: Int): Int =
        runCatching { Color.parseColor(hex) }.getOrDefault(fallback)

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
