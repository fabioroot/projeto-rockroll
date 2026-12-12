// Rastreio Antifurto — Criado por Fabio Paes
package com.fabiopaes.rastreio

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.util.Base64
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Serviço em primeiro plano: coleta localização e, periodicamente, tira uma foto
 * e envia tudo para o backend (Apps Script -> Planilha + Drive).
 */
class TrackingService : Service() {

    companion object {
        const val ACTION_STOP = "com.fabiopaes.rastreio.STOP"
        const val ACTION_TEST = "com.fabiopaes.rastreio.TEST"
        private const val TAG = "RastreioService"
        private const val CHANNEL_ID = "rastreio_fg"
        private const val NOTIF_ID = 4201
    }

    private lateinit var prefs: Prefs
    private lateinit var locationManager: LocationManager
    private var lastLocation: Location? = null

    private lateinit var workerThread: HandlerThread
    private lateinit var worker: Handler
    private var wakeLock: PowerManager.WakeLock? = null
    private var running = false

    private val locationListener = LocationListener { loc -> lastLocation = loc }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        workerThread = HandlerThread("rastreio-worker").apply { start() }
        worker = Handler(workerThread.looper)
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "rastreio::wl").apply {
            setReferenceCounted(false)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopEverything(); return START_NOT_STICKY }
        }

        startForegroundSafe()
        if (!running) {
            running = true
            prefs.enabled = true
            try { wakeLock?.acquire() } catch (_: Exception) {}
            startLocationUpdates()
            val testOnly = intent?.action == ACTION_TEST
            worker.post { cycle(firstIsTest = testOnly) }
        }
        return START_STICKY
    }

    // --- Ciclo principal: localização + foto + envio, repetido no intervalo. ---
    private fun cycle(firstIsTest: Boolean = false) {
        try {
            val loc = freshLocation()
            val battery = batteryLevel()
            val photo = try {
                if (hasCameraPermission()) CameraCapturer.capture(this, preferFront = true) else null
            } catch (e: Exception) { Log.e(TAG, "captura falhou", e); null }

            val photoB64 = photo?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
            val note = if (firstIsTest) "teste manual" else ""

            val (ok, msg) = Uploader.send(
                url = prefs.url,
                secret = prefs.secret,
                device = prefs.device,
                lat = loc?.latitude,
                lng = loc?.longitude,
                accuracy = loc?.accuracy,
                battery = battery,
                photoBase64 = photoB64,
                note = note
            )
            Log.d(TAG, "envio ok=$ok fotoBytes=${photo?.size ?: 0} $msg")
        } catch (e: Exception) {
            Log.e(TAG, "erro no ciclo", e)
        } finally {
            if (running) {
                val delay = prefs.intervalMin.coerceAtLeast(1) * 60_000L
                worker.postDelayed({ cycle() }, delay)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        if (!hasLocationPermission()) return
        try {
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            for (p in providers) {
                if (locationManager.isProviderEnabled(p)) {
                    locationManager.requestLocationUpdates(p, 30_000L, 0f, locationListener, workerThread.looper)
                    locationManager.getLastKnownLocation(p)?.let { last ->
                        if (lastLocation == null) lastLocation = last
                    }
                }
            }
        } catch (e: Exception) { Log.e(TAG, "erro location updates", e) }
    }

    @SuppressLint("MissingPermission")
    private fun freshLocation(): Location? {
        if (!hasLocationPermission()) return null
        return try {
            val gps = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            val net = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            val candidates = listOfNotNull(lastLocation, gps, net)
            candidates.maxByOrNull { it.time }
        } catch (e: Exception) { lastLocation }
    }

    private fun batteryLevel(): Int {
        return try {
            val i = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) (level * 100 / scale) else -1
        } catch (e: Exception) { -1 }
    }

    private fun startForegroundSafe() {
        createChannel()
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, TrackingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openIntent = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.btn_stop), stopIntent)
            .build()

        var type = 0
        if (hasLocationPermission()) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        if (hasCameraPermission()) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        if (type == 0) type = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION

        try {
            ServiceCompat.startForeground(this, NOTIF_ID, notif, type)
        } catch (e: Exception) {
            Log.e(TAG, "startForeground falhou", e)
            // Fallback sem tipo (versões antigas)
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(
                CHANNEL_ID, getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(ch)
        }
    }

    private fun stopEverything() {
        running = false
        prefs.enabled = false
        try { locationManager.removeUpdates(locationListener) } catch (_: Exception) {}
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Exception) {}
        worker.removeCallbacksAndMessages(null)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun hasLocationPermission() = ContextCompat.checkSelfPermission(
        this, android.Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    private fun hasCameraPermission() = ContextCompat.checkSelfPermission(
        this, android.Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    override fun onDestroy() {
        try { locationManager.removeUpdates(locationListener) } catch (_: Exception) {}
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Exception) {}
        workerThread.quitSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
