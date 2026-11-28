package com.emotetap

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class EmoteService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: EmoteService? = null
        const val PREFS = "emote_prefs"
        val GAME_PACKAGES = setOf("com.dts.freefireth", "com.dts.freefiremax")
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences
    private lateinit var wm: WindowManager
    private var panel: View? = null
    private var capture: View? = null
    private var running = false
    private var runToken = 0
    private var currentPkg = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui") return
        currentPkg = pkg
    }

    override fun onInterrupt() {
        stopBurst()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        stopBurst()
        hidePanel()
        hideCapture()
        instance = null
        return super.onUnbind(intent)
    }

    // ---------- ভলিউম বাটন ----------

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (!::prefs.isInitialized) return false
        if (!hasPositions()) return false
        if (!(prefs.getBoolean("test_mode", false) || currentPkg in GAME_PACKAGES)) return false

        val mode = prefs.getInt("key_mode", 2) // 0 = শুধু আপ, 1 = শুধু ডাউন, 2 = দুটোই
        if (mode == 0 && code != KeyEvent.KEYCODE_VOLUME_UP) return false
        if (mode == 1 && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false

        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            if (running) stopBurst() else startBurst()
        }
        return true // ভলিউম পরিবর্তন বন্ধ রাখে
    }

    private fun hasPositions() =
        prefs.contains("x1") && prefs.contains("y1") && prefs.contains("x2") && prefs.contains("y2")

    // ---------- ট্যাপ ----------

    fun startBurst() {
        if (running) return
        if (!hasPositions()) {
            toast("আগে দুইটা পজিশন সেট করো")
            return
        }
        running = true
        val token = ++runToken
        val total = prefs.getInt("count", 10)
        val delay = prefs.getInt("delay", 60).toLong()
        tapStep(token, 0, total, delay)
    }

    fun stopBurst() {
        running = false
        runToken++
    }

    private fun tapStep(token: Int, done: Int, total: Int, delay: Long) {
        if (!running || token != runToken) return
        if (done >= total) {
            running = false
            return
        }
        val x1 = prefs.getFloat("x1", 0f)
        val y1 = prefs.getFloat("y1", 0f)
        val x2 = prefs.getFloat("x2", 0f)
        val y2 = prefs.getFloat("y2", 0f)

        // একসাথে সর্বোচ্চ ৫ জোড়া (১০ স্ট্রোক) এক গেসচারে পাঠাই
        val pairs = minOf(5, total - done)
        val builder = GestureDescription.Builder()
        var t = 0L
        repeat(pairs) {
            builder.addStroke(stroke(x1, y1, t)); t += delay
            builder.addStroke(stroke(x2, y2, t)); t += delay
        }

        val ok = dispatchGesture(builder.build(), object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                tapStep(token, done + pairs, total, delay)
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                running = false
            }
        }, handler)
        if (!ok) running = false
    }

    private fun stroke(x: Float, y: Float, start: Long): GestureDescription.StrokeDescription {
        val path = Path().apply { moveTo(x, y) }
        return GestureDescription.StrokeDescription(path, start, 1)
    }

    // ---------- পজিশন সেট করার প্যানেল ----------

    fun showPanel() {
        if (panel != null) return

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 160
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xCC222222.toInt())
            setPadding(8, 8, 8, 8)
            gravity = Gravity.CENTER_VERTICAL
        }

        val handle = TextView(this).apply {
            text = "✥"
            textSize = 22f
            setTextColor(Color.WHITE)
            setPadding(20, 0, 20, 0)
        }
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        handle.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = lp.x
                    startY = lp.y
                    touchX = e.rawX
                    touchY = e.rawY
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = startX + (e.rawX - touchX).toInt()
                    lp.y = startY + (e.rawY - touchY).toInt()
                    wm.updateViewLayout(row, lp)
                }
            }
            true
        }
        row.addView(handle)

        fun btn(label: String, action: () -> Unit): Button = Button(this).apply {
            text = label
            textSize = 14f
            minWidth = 0
            minimumWidth = 0
            setPadding(28, 8, 28, 8)
            setOnClickListener { action() }
        }

        row.addView(btn("১") { beginCapture(1) })
        row.addView(btn("২") { beginCapture(2) })
        row.addView(btn("▶") { if (running) stopBurst() else startBurst() })
        row.addView(btn("✕") { hidePanel() })

        wm.addView(row, lp)
        panel = row
    }

    fun hidePanel() {
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null
    }

    private fun beginCapture(slot: Int) {
        hideCapture()

        val v = View(this).apply {
            setBackgroundColor(0x55000000)
            setOnTouchListener { _, e ->
                if (e.action == MotionEvent.ACTION_DOWN) {
                    prefs.edit()
                        .putFloat("x$slot", e.rawX)
                        .putFloat("y$slot", e.rawY)
                        .apply()
                    toast("পজিশন $slot সেট হয়েছে (${e.rawX.toInt()}, ${e.rawY.toInt()})")
                    hideCapture()
                }
                true
            }
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        wm.addView(v, lp)
        capture = v
        toast("এবার স্ক্রিনে যেখানে ট্যাপ হবে সেখানে ছুঁয়ে দাও (পজিশন $slot)")
    }

    private fun hideCapture() {
        capture?.let { runCatching { wm.removeView(it) } }
        capture = null
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
