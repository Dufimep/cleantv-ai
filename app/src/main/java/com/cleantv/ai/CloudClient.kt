package com.cleantv.ai

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

class CloudClient(private val prefs: Prefs) {

    class CloudException(message: String) : Exception(message)

    fun chat(history: List<JSONObject>, tools: JSONArray?): JSONObject {
        return try {
            request(history, tools)
        } catch (e: CloudException) {
            // Sebagian endpoint tidak mendukung tool calling. Coba sekali lagi tanpa tools.
            if (tools != null && e.message?.contains("tool", ignoreCase = true) == true) {
                request(history, null)
            } else {
                throw e
            }
        }
    }

    private fun request(history: List<JSONObject>, tools: JSONArray?): JSONObject {
        val base = prefs.baseUrl.trimEnd('/')
        val url = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"

        val body = JSONObject()
        body.put("model", prefs.model)
        body.put("temperature", 0.35)
        val messages = JSONArray()
        history.forEach { messages.put(it) }
        body.put("messages", messages)
        if (tools != null) {
            body.put("tools", tools)
            body.put("tool_choice", "auto")
        }

        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 90_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer ${prefs.apiKey}")
        }

        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { s ->
                BufferedReader(InputStreamReader(s, Charsets.UTF_8)).use { it.readText() }
            } ?: ""

            if (code !in 200..299) {
                val short = text.replace(Regex("\\s+"), " ").take(300)
                throw CloudException("HTTP $code: $short")
            }

            val root = try {
                JSONObject(text)
            } catch (e: Exception) {
                throw CloudException("Respons bukan JSON yang valid.")
            }

            val choices = root.optJSONArray("choices")
                ?: throw CloudException("Respons tidak berisi choices.")
            if (choices.length() == 0) throw CloudException("Respons kosong.")
            return choices.getJSONObject(0).optJSONObject("message")
                ?: throw CloudException("Respons tidak berisi message.")
        } catch (e: CloudException) {
            throw e
        } catch (e: Exception) {
            throw CloudException(e.message ?: "Gagal menghubungi server AI.")
        } finally {
            conn.disconnect()
        }
    }
}
