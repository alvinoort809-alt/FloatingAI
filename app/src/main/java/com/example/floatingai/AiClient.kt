package com.example.floatingai

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class AiClient(private val apiKey: String, modelName: String) {

    // Nama model lama (claude-...) otomatis diganti ke model Gemini
    private val model = modelName.takeIf { it.isNotBlank() && !it.startsWith("claude") }
        ?: "gemini-3.5-flash-lite"

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val history = JSONArray()

    private fun turn(role: String, text: String) = JSONObject()
        .put("role", role)
        .put("parts", JSONArray().put(JSONObject().put("text", text)))

    fun ask(prompt: String, onResult: (Result<String>) -> Unit) {
        history.put(turn("user", prompt))
        io.execute {
            val result = runCatching { call() }
            result.onSuccess { text ->
                history.put(turn("model", text))
            }.onFailure {
                history.remove(history.length() - 1)
            }
            main.post { onResult(result) }
        }
    }

    fun reset() {
        while (history.length() > 0) history.remove(0)
    }

    private fun call(): String {
        val body = JSONObject().put("contents", history)

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("content-type", "application/json")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        conn.outputStream.use { it.write(body.toString().toByteArray()) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream.bufferedReader().use { it.readText() }
        if (code !in 200..299) {
            val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }
                .getOrDefault(text)
            error("Error $code: $msg")
        }

        val candidates = JSONObject(text).optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            error("Tidak ada jawaban dari AI (mungkin diblokir filter).")
        }
        val parts = candidates.getJSONObject(0)
            .optJSONObject("content")?.optJSONArray("parts")
            ?: error("Jawaban kosong.")
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            sb.append(parts.getJSONObject(i).optString("text"))
        }
        return sb.toString().trim()
    }
}
