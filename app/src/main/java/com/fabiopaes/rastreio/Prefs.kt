// Rastreio Antifurto — Criado por Fabio Paes
package com.fabiopaes.rastreio

import android.content.Context

/** Armazena a configuração do app (URL do backend, segredo, intervalo). */
class Prefs(context: Context) {

    private val sp = context.getSharedPreferences("rastreio", Context.MODE_PRIVATE)

    var url: String
        get() = sp.getString("url", "") ?: ""
        set(v) = sp.edit().putString("url", v.trim()).apply()

    var device: String
        get() = sp.getString("device", "Meu aparelho") ?: "Meu aparelho"
        set(v) = sp.edit().putString("device", v.trim()).apply()

    var secret: String
        get() = sp.getString("secret", "") ?: ""
        set(v) = sp.edit().putString("secret", v.trim()).apply()

    /** Intervalo entre envios, em minutos (mínimo 1). */
    var intervalMin: Int
        get() = sp.getInt("interval", 5)
        set(v) = sp.edit().putInt("interval", v.coerceAtLeast(1)).apply()

    /** Se o rastreamento deve estar ativo (usado para religar no boot). */
    var enabled: Boolean
        get() = sp.getBoolean("enabled", false)
        set(v) = sp.edit().putBoolean("enabled", v).apply()

    val isConfigured: Boolean
        get() = url.startsWith("http") && secret.isNotEmpty()
}
