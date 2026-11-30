package com.example.floatingai

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val prefs = getSharedPreferences("cfg", Context.MODE_PRIVATE)
        val apiKey = findViewById<EditText>(R.id.apiKey)
        val model = findViewById<EditText>(R.id.model)
        status = findViewById(R.id.status)

        apiKey.setText(prefs.getString("key", ""))
        prefs.getString("model", null)?.let { model.setText(it) }

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            prefs.edit()
                .putString("key", apiKey.text.toString().trim())
                .putString("model", model.text.toString().trim())
                .apply()
            Toast.makeText(this, "Tersimpan", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnStart).setOnClickListener {
            if (prefs.getString("key", "").isNullOrBlank()) {
                Toast.makeText(this, "Isi dan simpan API key dulu", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Aktifkan 'Tampilkan di atas aplikasi lain'", Toast.LENGTH_LONG).show()
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
                return@setOnClickListener
            }
            if (Build.VERSION.SDK_INT >= 33) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
            startForegroundService(Intent(this, FloatingService::class.java))
            moveTaskToBack(true)
        }

        findViewById<Button>(R.id.btnStop).setOnClickListener {
            stopService(Intent(this, FloatingService::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        status.text = if (Settings.canDrawOverlays(this))
            "Izin overlay: aktif ✔"
        else
            "Izin overlay: belum aktif. Tekan 'Mulai' untuk mengaktifkan.\n" +
            "Di Redmi/Xiaomi, aktifkan juga 'Mulai otomatis' dan set Penghemat baterai ke 'Tanpa batasan'."
    }
}
