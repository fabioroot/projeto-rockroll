// Rastreio Antifurto — Criado por Fabio Paes
package com.fabiopaes.rastreio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/** Religa o rastreamento após o aparelho reiniciar (ex: ladrão reinicia o celular). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == "android.intent.action.QUICKBOOT_POWERON") {
            val prefs = Prefs(context)
            if (prefs.enabled && prefs.isConfigured) {
                val svc = Intent(context, TrackingService::class.java)
                ContextCompat.startForegroundService(context, svc)
            }
        }
    }
}
