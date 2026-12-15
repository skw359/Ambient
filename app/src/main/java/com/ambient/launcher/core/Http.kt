package com.ambient.launcher.core

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Minimal blocking HTTP GET (call from an IO dispatcher). No third-party networking library. */
object Http {
    private const val USER_AGENT = "Ambient-Launcher/1.0"

    @Throws(IOException::class)
    fun getText(url: String, timeoutMs: Int = 8_000): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "application/json")
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            return conn.inputStream.use { it.readBytes().decodeToString() }
        } finally {
            conn.disconnect()
        }
    }

    @Throws(IOException::class)
    fun getBytes(url: String, maxBytes: Int = 4 * 1024 * 1024, timeoutMs: Int = 8_000): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.setRequestProperty("User-Agent", USER_AGENT)
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
            if (conn.contentLengthLong > maxBytes) throw IOException("Too large")
            return conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > maxBytes) throw IOException("Too large")
                }
                out.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }
}
