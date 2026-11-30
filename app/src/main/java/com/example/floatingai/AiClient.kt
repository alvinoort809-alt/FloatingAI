package com.example.floatingai

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class AiClient(private val apiKey: String, modelName: String) {

    // Nama model lama (claude-... / gemini-...) otomatis diganti ke model Groq
    private val model = modelName.takeIf {
        it.isNotBlank() && !it.startsWith("claude") && !it.startsWith("gemini")
    } ?: "llama-3.3-70b-versatile"

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val history = JSONArray()

    private fun msg(role: String, text: String) =
        JSONObject().put("role", role).put("content", text)

    fun ask(prompt: String, onResult: (Result<String>) -> Unit) {
        history.put(msg("user", prompt))
        io.execute {
            val result = runCatching { call() }
            result.onSuccess { text ->
                history.put(msg("assistant", text))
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
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", 1024)
            .put("messages", history)

        val conn = (URL("https://api.groq.com/openai/v1/chat/completions")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("content-type", "application/json")
            setRequestProperty("authorization", "Bearer $apiKey")
            setRequestProperty("user-agent", "FloatingAI/1.0")
        }
        conn.outputStream.use { it.write(body.toString().toByteArray()) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream.bufferedReader().use { it.readText() }
        if (code !in 200..299) {
            val m = runCatching { JSONObject(text).getJSONObject("error").getString("message") }
                .getOrDefault(text)
            error("Error $code: $m")
        }

        val choices = JSONObject(text).optJSONArray("choices")
        if (choices == null || choices.length() == 0) error("Tidak ada jawaban dari AI.")
        return choices.getJSONObject(0)
            .getJSONObject("message")
            .optString("content")
            .trim()
    }
}
