package dev.rock3r.dreamine.data

import dev.rock3r.dreamine.model.BackendConfig
import java.net.HttpURLConnection
import java.net.URL

internal class HaHttpException(val statusCode: Int, message: String) : Exception(message)

internal interface HaTransport {
    fun request(method: String, path: String, body: ByteArray? = null): String
    fun requestBytes(path: String): ByteArray
}

internal class HttpHaTransport(private val config: BackendConfig) : HaTransport {
    override fun request(method: String, path: String, body: ByteArray?): String {
        val conn = open(path, method, body)
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code == 401 || code == 403) throw BackendAuthException("Home Assistant rejected the token")
            if (code !in 200..299) throw HaHttpException(code, "Home Assistant HTTP $code: ${text.take(160)}")
            return text
        } finally {
            conn.disconnect()
        }
    }

    override fun requestBytes(path: String): ByteArray {
        val conn = open(path, "GET", null)
        try {
            val code = conn.responseCode
            if (code == 401 || code == 403) throw BackendAuthException("Home Assistant rejected the token")
            if (code !in 200..299) throw HaHttpException(code, "Home Assistant HTTP $code")
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    private fun open(path: String, method: String, body: ByteArray?): HttpURLConnection {
        val base = config.baseUrl.trim().trimEnd('/')
        if (base.isBlank()) throw BackendUnavailableException("Set a Home Assistant URL first")
        if (config.token.isBlank()) throw BackendAuthException("Paste a Home Assistant long-lived token")
        val conn = URL(base + path).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 5000
        conn.readTimeout = 8000
        conn.setRequestProperty("Authorization", "Bearer ${config.token.trim()}")
        conn.setRequestProperty("Accept", "application/json")
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body) }
        }
        return conn
    }
}
