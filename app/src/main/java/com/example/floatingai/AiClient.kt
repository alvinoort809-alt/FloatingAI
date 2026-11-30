package com.example.floatingai

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class AiClient(private val apiKey: String, private val model: String) {

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val history = JSONArray()

    fun ask(prompt: String, onResult: (Result<String>) -> Unit) {
        history.put(JSONObject().put("role", "user").put("content", prompt))
        io.execute {
            val result = runCatching { call() }
            result.onSuccess { text ->
                history.put(JSONObject().put("role", "assistant").put("content", text))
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

        val conn = (URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("content-type", "application/json")
            setRequestProperty("x-api-key", apiKey)
            setRequestProperty("anthropic-version", "2023-06-01")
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
        val content = JSONObject(text).getJSONArray("content")
        val sb = StringBuilder()
        for (i in 0 until content.length()) {
            val block = content.getJSONObject(i)
            if (block.optString("type") == "text") sb.append(block.getString("text"))
        }
        return sb.toString().trim()
    }
}
