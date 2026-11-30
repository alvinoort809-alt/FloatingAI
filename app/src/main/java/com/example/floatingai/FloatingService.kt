package com.example.floatingai

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView

class FloatingService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var root: View
    private lateinit var params: WindowManager.LayoutParams
    private var client: AiClient? = null

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        startAsForeground()

        val prefs = getSharedPreferences("cfg", Context.MODE_PRIVATE)
        client = AiClient(
            prefs.getString("key", "") ?: "",
            prefs.getString("model", null)?.takeIf { it.isNotBlank() } ?: "claude-haiku-5-5"
        )

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        root = LayoutInflater.from(this).inflate(R.layout.floating_chat, null)

        val width = (resources.displayMetrics.widthPixels * 0.85).toInt()
        params = WindowManager.LayoutParams(
            width,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (resources.displayMetrics.widthPixels - width) / 2
            y = 150
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        val header = root.findViewById<View>(R.id.header)
        val body = root.findViewById<View>(R.id.body)
        val chat = root.findViewById<TextView>(R.id.chat)
        val scroll = root.findViewById<ScrollView>(R.id.scroll)
        val input = root.findViewById<EditText>(R.id.input)
        val send = root.findViewById<Button>(R.id.btnSend)

        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f
        header.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = params.x; sy = params.y; tx = e.rawX; ty = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    params.x = sx + (e.rawX - tx).toInt()
                    params.y = sy + (e.rawY - ty).toInt()
                    wm.updateViewLayout(root, params)
                }
            }
            true
        }

        input.setOnTouchListener { v, e ->
            if (e.action == MotionEvent.ACTION_DOWN) setFocusable(true)
            false
        }

        fun submit() {
            val q = input.text.toString().trim()
            if (q.isEmpty()) return
            input.setText("")
            hideKeyboard(input)
            setFocusable(false)
            chat.append("\n\nAnda: $q\n…")
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
            send.isEnabled = false
            client?.ask(q) { result ->
                send.isEnabled = true
                val t = chat.text.toString().removeSuffix("…")
                chat.text = t + result.fold(
                    { "AI: $it" },
                    { "⚠ ${it.message}" }
                )
                scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
            }
        }
        send.setOnClickListener { submit() }

        root.findViewById<View>(R.id.btnMin).setOnClickListener {
            hideKeyboard(input)
            setFocusable(false)
            body.visibility = if (body.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        root.findViewById<View>(R.id.btnClose).setOnClickListener { stopSelf() }

        wm.addView(root, params)
    }

    private fun setFocusable(focusable: Boolean) {
        val f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        params.flags = if (focusable) params.flags and f.inv() else params.flags or f
        if (root.isAttachedToWindow) wm.updateViewLayout(root, params)
    }

    private fun hideKeyboard(v: View) {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(v.windowToken, 0)
    }

    private fun startAsForeground() {
        val channelId = "floating_ai"
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(channelId, "Floating AI", NotificationManager.IMPORTANCE_LOW)
        )
        val notif = Notification.Builder(this, channelId)
            .setContentTitle("Floating AI aktif")
            .setContentText("Jendela AI mengambang sedang berjalan")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notif)
        }
    }

    override fun onDestroy() {
        if (::root.isInitialized && root.isAttachedToWindow) wm.removeView(root)
        super.onDestroy()
    }
}
