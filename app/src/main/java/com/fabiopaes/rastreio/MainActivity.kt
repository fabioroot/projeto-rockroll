// Rastreio Antifurto — Criado por Fabio Paes
package com.fabiopaes.rastreio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.fabiopaes.rastreio.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var prefs: Prefs

    companion object {
        private const val REQ_MAIN = 100
        private const val REQ_BG = 101
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        prefs = Prefs(this)

        // Carrega config salva
        b.etUrl.setText(prefs.url)
        b.etDevice.setText(prefs.device)
        b.etSecret.setText(prefs.secret)
        b.etInterval.setText(prefs.intervalMin.toString())

        b.btnSave.setOnClickListener { saveConfig(); toast("Configuração salva") }

        b.btnPerms.setOnClickListener { requestPerms() }

        b.btnTest.setOnClickListener {
            if (!ensureReady()) return@setOnClickListener
            saveConfig()
            launchService(TrackingService.ACTION_TEST)
            toast("Teste disparado — veja a planilha em instantes")
        }

        b.btnStart.setOnClickListener {
            if (!ensureReady()) return@setOnClickListener
            saveConfig()
            launchService(null)
            toast("Rastreamento iniciado")
            refreshStatus()
        }

        b.btnStop.setOnClickListener {
            launchService(TrackingService.ACTION_STOP)
            prefs.enabled = false
            toast("Rastreamento parado")
            refreshStatus()
        }

        refreshStatus()
    }

    override fun onResume() { super.onResume(); refreshStatus() }

    private fun saveConfig() {
        prefs.url = b.etUrl.text.toString()
        prefs.device = b.etDevice.text.toString().ifBlank { "Meu aparelho" }
        prefs.secret = b.etSecret.text.toString()
        prefs.intervalMin = b.etInterval.text.toString().toIntOrNull() ?: 5
    }

    private fun ensureReady(): Boolean {
        saveConfig()
        if (!prefs.isConfigured) {
            toast("Preencha a URL do Web App e o segredo")
            return false
        }
        if (!hasPerm(Manifest.permission.ACCESS_FINE_LOCATION)) {
            toast("Conceda a permissão de localização primeiro")
            requestPerms()
            return false
        }
        return true
    }

    private fun requestPerms() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.CAMERA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), REQ_MAIN)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        // Depois das permissões de primeiro plano, pede a localização em segundo plano.
        if (requestCode == REQ_MAIN &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            hasPerm(Manifest.permission.ACCESS_FINE_LOCATION) &&
            !hasPerm(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                REQ_BG
            )
        }
        refreshStatus()
    }

    private fun launchService(action: String?) {
        val i = Intent(this, TrackingService::class.java)
        if (action != null) i.action = action
        ContextCompat.startForegroundService(this, i)
    }

    private fun hasPerm(p: String) =
        ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun refreshStatus() {
        val bg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            yn(hasPerm(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) else "n/a"
        val sb = StringBuilder()
        sb.appendLine("Configurado: ${yn(prefs.isConfigured)}")
        sb.appendLine("Rastreando: ${yn(prefs.enabled)}")
        sb.appendLine("Intervalo: ${prefs.intervalMin} min")
        sb.appendLine("Permissões:")
        sb.appendLine("  • Localização: ${yn(hasPerm(Manifest.permission.ACCESS_FINE_LOCATION))}")
        sb.appendLine("  • Localização em 2º plano: $bg")
        sb.appendLine("  • Câmera: ${yn(hasPerm(Manifest.permission.CAMERA))}")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            sb.appendLine("  • Notificações: ${yn(hasPerm(Manifest.permission.POST_NOTIFICATIONS))}")
        b.tvStatus.text = sb.toString().trimEnd()
    }

    private fun yn(v: Boolean) = if (v) "sim" else "não"
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()
}
