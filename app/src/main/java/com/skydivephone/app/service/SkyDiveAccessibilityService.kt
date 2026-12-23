package com.skydivephone.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.abs

/**
 * AccessibilityService providing:
 * - Normalized 0..1000 gestures (tap, long press, swipe, scroll)
 * - Non-password text input & UI hierarchy reading
 * - API 30+ live screen capture (downscaled + change-gated JPEG)
 * - Active foreground app tracking
 */
class SkyDiveAccessibilityService : AccessibilityService() {

    private val screenshotExecutor = Executors.newSingleThreadExecutor()
    private var lastFrameDigest: Long = 0L

    @Volatile
    var currentPackage: String = ""
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        screenshotExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.packageName?.toString()?.takeIf { it.isNotBlank() }?.let { pkg ->
            if (pkg != "com.android.systemui" && !pkg.startsWith("com.skydivephone.app")) {
                currentPackage = pkg
            }
        }
    }

    private fun screenSize(): Pair<Int, Int> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width().coerceAtLeast(1) to bounds.height().coerceAtLeast(1)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels.coerceAtLeast(1) to dm.heightPixels.coerceAtLeast(1)
        }
    }

    fun normToPx(nx: Float, ny: Float): Pair<Float, Float> {
        val (w, h) = screenSize()
        val x = (nx.coerceIn(0f, 1000f) / 1000f) * w
        val y = (ny.coerceIn(0f, 1000f) / 1000f) * h
        return x to y
    }

    fun findNodeAt(nx: Float, ny: Float): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val (px, py) = normToPx(nx, ny)
        val x = px.toInt()
        val y = py.toInt()
        var best: AccessibilityNodeInfo? = null
        var bestArea = Int.MAX_VALUE
        val rect = Rect()

        fun walk(node: AccessibilityNodeInfo?) {
            if (node == null) return
            node.getBoundsInScreen(rect)
            if (rect.contains(x, y)) {
                val area = (rect.width() * rect.height()).coerceAtLeast(1)
                if (area <= bestArea && (node.isClickable || node.isEditable || !node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank())) {
                    best = node
                    bestArea = area
                }
                for (i in 0 until node.childCount) {
                    walk(node.getChild(i))
                }
            }
        }
        walk(root)
        return best
    }

    suspend fun tap(nx: Float, ny: Float): Boolean {
        val (px, py) = normToPx(nx, ny)
        val path = Path().apply { moveTo(px, py) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 65)
        return dispatch(GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun longPress(nx: Float, ny: Float, durationMs: Long = 600L): Boolean {
        val (px, py) = normToPx(nx, ny)
        val path = Path().apply { moveTo(px, py) }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(300L, 2000L))
        return dispatch(GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 320L): Boolean {
        val (px1, py1) = normToPx(x1, y1)
        val (px2, py2) = normToPx(x2, y2)
        val path = Path().apply {
            moveTo(px1, py1)
            lineTo(px2, py2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(80L, 1500L))
        return dispatch(GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun scroll(direction: String): Boolean = when (direction.lowercase()) {
        "down" -> swipe(500f, 760f, 500f, 260f, 340L)
        "up" -> swipe(500f, 260f, 500f, 760f, 340L)
        "left" -> swipe(800f, 500f, 200f, 500f, 300L)
        "right" -> swipe(200f, 500f, 800f, 500f, 300L)
        else -> false
    }

    fun isFocusedNodePassword(): Boolean {
        val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return focused.isPassword
    }

    fun typeText(text: String, clearFirst: Boolean = false): Pair<Boolean, String> {
        val root = rootInActiveWindow ?: return false to "No active window"
        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: findFirstEditable(root)
            ?: return false to "No text field focused"

        if (target.isPassword) {
            return false to "Refused: password field is protected"
        }

        val finalValue = if (clearFirst || target.text.isNullOrBlank()) {
            text
        } else {
            "${target.text}$text"
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, finalValue)
        }
        val ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return ok to if (ok) "Typed text" else "Could not enter text in this field"
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val found = findFirstEditable(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    fun pressBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun pressHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun pressRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    fun launchApp(name: String): Pair<Boolean, String> {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        val query = name.trim().lowercase()
        val match = apps.firstOrNull {
            val label = it.loadLabel(pm).toString().lowercase()
            val pkg = it.activityInfo.packageName.lowercase()
            label == query || pkg == query
        } ?: apps.firstOrNull {
            val label = it.loadLabel(pm).toString().lowercase()
            val pkg = it.activityInfo.packageName.lowercase()
            label.contains(query) || pkg.contains(query)
        } ?: return false to "App \"$name\" not found"

        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return false to "Cannot launch ${match.activityInfo.packageName}"
        startActivity(launch)
        return true to "Opened ${match.loadLabel(pm)}"
    }

    /**
     * Produces a compact JSON list of visible interactive elements (0..1000 coords).
     * Password values are strictly excluded.
     */
    fun readScreenElements(maxItems: Int = 60): JSONObject {
        val root = rootInActiveWindow ?: return JSONObject().put("elements", JSONArray())
        val (w, h) = screenSize()
        val arr = JSONArray()
        val rect = Rect()

        fun walk(node: AccessibilityNodeInfo?) {
            if (node == null || arr.length() >= maxItems) return
            node.getBoundsInScreen(rect)
            val validBounds = rect.width() > 6 && rect.height() > 6
            val rawText = if (node.isPassword) "[password hidden]" else node.text?.toString()?.trim().orEmpty()
            val desc = if (node.isPassword) "" else node.contentDescription?.toString()?.trim().orEmpty()

            if (validBounds && (rawText.isNotEmpty() || desc.isNotEmpty() || node.isClickable || node.isEditable)) {
                arr.put(JSONObject().apply {
                    if (rawText.isNotEmpty()) put("text", rawText.take(80))
                    if (desc.isNotEmpty()) put("desc", desc.take(80))
                    put("cx", ((rect.exactCenterX() / w) * 1000f).toInt().coerceIn(0, 1000))
                    put("cy", ((rect.exactCenterY() / h) * 1000f).toInt().coerceIn(0, 1000))
                    if (node.isClickable) put("clickable", true)
                    if (node.isEditable) put("editable", true)
                    if (node.isPassword) put("password", true)
                })
            }
            for (i in 0 until node.childCount) {
                walk(node.getChild(i))
                if (arr.length() >= maxItems) break
            }
        }
        walk(root)

        return JSONObject()
            .put("package", currentPackage)
            .put("elements", arr)
    }

    /**
     * Captures a downscaled JPEG frame via AccessibilityService.takeScreenshot (Android 11+).
     * Uses a fast pixel digest to skip unchanged frames when `skipIfUnchanged` is true.
     */
    suspend fun captureFrameJpeg(
        maxWidth: Int = 640,
        quality: Int = 68,
        skipIfUnchanged: Boolean = true
    ): ByteArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return suspendCancellableCoroutine { cont ->
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    screenshotExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val hwBuffer = screenshot.hardwareBuffer
                            val bitmap = try {
                                val wrapped = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace)
                                wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                            } finally {
                                hwBuffer.close()
                            }
                            if (bitmap == null) {
                                if (cont.isActive) cont.resume(null)
                                return
                            }
                            val scaled = if (bitmap.width > maxWidth) {
                                val ratio = maxWidth.toFloat() / bitmap.width.toFloat()
                                val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
                                Bitmap.createScaledBitmap(bitmap, maxWidth, targetH, true).also {
                                    bitmap.recycle()
                                }
                            } else {
                                bitmap
                            }
                            val digest = computeDigest(scaled)
                            if (skipIfUnchanged && digest == lastFrameDigest) {
                                scaled.recycle()
                                if (cont.isActive) cont.resume(null)
                                return
                            }
                            lastFrameDigest = digest

                            val out = ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                            scaled.recycle()
                            if (cont.isActive) cont.resume(out.toByteArray())
                        }

                        override fun onFailure(errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                )
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private fun computeDigest(bmp: Bitmap): Long {
        var hash = 1125899906842597L
        val stepX = (bmp.width / 12).coerceAtLeast(1)
        val stepY = (bmp.height / 16).coerceAtLeast(1)
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val p = bmp.getPixel(x, y)
                val bucket = ((p shr 16) and 0xF0) xor ((p shr 8) and 0xF0) xor (p and 0xF0)
                hash = 31 * hash + abs(bucket)
                x += stepX
            }
            y += stepY
        }
        return hash
    }

    private suspend fun dispatch(gesture: GestureDescription): Boolean =
        suspendCancellableCoroutine { cont ->
            val ok = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null
            )
            if (!ok && cont.isActive) cont.resume(false)
        }

    companion object {
        @Volatile
        var instance: SkyDiveAccessibilityService? = null
            private set

        val isConnected: Boolean
            get() = instance != null
    }
}
