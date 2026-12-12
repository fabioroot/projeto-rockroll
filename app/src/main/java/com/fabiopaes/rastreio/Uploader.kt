// Rastreio Antifurto — Criado por Fabio Paes
package com.fabiopaes.rastreio

import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Envia os dados para o Web App do Google Apps Script.
 * Trata o redirect 302 que o Apps Script sempre devolve em POST.
 */
object Uploader {

    private const val TAG = "RastreioUploader"

    /** Monta o JSON e envia. Retorna true em caso de sucesso (HTTP 200). */
    fun send(
        url: String,
        secret: String,
        device: String,
        lat: Double?,
        lng: Double?,
        accuracy: Float?,
        battery: Int,
        photoBase64: String?,
        note: String = ""
    ): Pair<Boolean, String> {
        val json = JSONObject().apply {
            put("secret", secret)
            put("device", device)
            put("ts", System.currentTimeMillis())
            put("lat", lat ?: JSONObject.NULL)
            put("lng", lng ?: JSONObject.NULL)
            put("accuracy", accuracy ?: JSONObject.NULL)
            put("battery", battery)
            put("note", note)
            if (photoBase64 != null) put("photo", photoBase64)
        }
        return postFollowing(url, json.toString(), maxRedirects = 4)
    }

    private fun postFollowing(initialUrl: String, body: String, maxRedirects: Int): Pair<Boolean, String> {
        var target = initialUrl
        var method = "POST"
        var attempt = 0
        while (true) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(target).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    instanceFollowRedirects = false
                    connectTimeout = 20000
                    readTimeout = 30000
                    if (method == "POST") {
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                }
                if (method == "POST") {
                    val out: OutputStream = conn.outputStream
                    out.write(body.toByteArray(Charsets.UTF_8))
                    out.flush()
                    out.close()
                }
                val code = conn.responseCode
                if (code in intArrayOf(301, 302, 303, 307, 308)) {
                    val loc = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (loc == null || attempt++ >= maxRedirects) {
                        return false to "Redirect sem Location (HTTP $code)"
                    }
                    target = loc
                    // Apps Script: 302/303 -> segue como GET para a URL de conteúdo.
                    method = if (code == 307 || code == 308) "POST" else "GET"
                    continue
                }
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                } ?: ""
                Log.d(TAG, "HTTP $code -> $text")
                return (code in 200..299) to "HTTP $code: $text"
            } catch (e: Exception) {
                Log.e(TAG, "Falha no envio", e)
                return false to "Erro: ${e.message}"
            } finally {
                conn?.disconnect()
            }
        }
    }
}
