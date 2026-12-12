package com.volumenlr.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * Servicio en primer plano que mantiene el ajuste L/R activo para todo el audio,
 * aunque la app esté cerrada o la pantalla apagada. Muestra una notificación
 * con botones rápidos L − / L + / Apagar.
 *
 * Modos:
 *  - Global (por defecto): el efecto se pone en la sesión 0, la mezcla de todo el audio.
 *  - Por app (solo Android 9+): el efecto se pone en la sesión de cada reproductor
 *    que lo anuncia (Spotify, YouTube Music, VLC...). Sirve si el global no tiene efecto.
 */
class BalanceService : Service() {

    companion object {
        const val ACTION_START = "com.volumenlr.app.START"
        const val ACTION_STOP = "com.volumenlr.app.STOP"
        const val ACTION_LEFT_UP = "com.volumenlr.app.LEFT_UP"
        const val ACTION_LEFT_DOWN = "com.volumenlr.app.LEFT_DOWN"

        private const val CHANNEL_ID = "control"
        private const val NOTIF_ID = 1
        private const val GLOBAL_SESSION = 0
        /** Cada cuánto se vuelve a aplicar el ajuste por si el sistema lo reinició. */
        private const val REAPPLY_MS = 2000L

        /** Instancia activa, para que la pantalla aplique cambios al instante. */
        @Volatile
        var instance: BalanceService? = null
            private set

        /** Texto de estado que muestra la pantalla principal. */
        @Volatile
        var statusText: String = "Apagado"
            private set

        /** La pantalla principal se suscribe aquí para refrescarse. */
        var onChange: (() -> Unit)? = null

        val perAppModeSupported: Boolean
            get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
    }

    /** Efectos activos, por número de sesión de audio. */
    private val effects = HashMap<Int, ChannelGain>()
    private var currentPerAppMode: Boolean? = null
    private var receiverRegistered = false
    private var lastError: String? = null
    private val handler = Handler(Looper.getMainLooper())

    private val reapply = object : Runnable {
        override fun run() {
            pushGains()
            handler.postDelayed(this, REAPPLY_MS)
        }
    }

    private val sessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val session = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioManager.ERROR)
            if (session <= 0) return
            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> attach(session)
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> detach(session)
            }
            refreshUi()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android exige mostrar la notificación enseguida.
        goForeground()

        when (intent?.action) {
            ACTION_STOP -> {
                Prefs.setEnabled(this, false)
                stopForeground(true)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_LEFT_UP -> Prefs.setLeftDb(this, Prefs.leftDb(this) + 1)
            ACTION_LEFT_DOWN -> Prefs.setLeftDb(this, Prefs.leftDb(this) - 1)
        }

        Prefs.setEnabled(this, true)
        applySettings()
        handler.removeCallbacks(reapply)
        handler.postDelayed(reapply, REAPPLY_MS)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(reapply)
        releaseAll()
        unregisterSessionReceiver()
        currentPerAppMode = null
        instance = null
        statusText = "Apagado"
        onChange?.invoke()
        super.onDestroy()
    }

    /** Lee los ajustes guardados y los aplica (lo llama también la pantalla). */
    fun applySettings() {
        val perApp = Prefs.perAppMode(this) && perAppModeSupported
        if (perApp != currentPerAppMode) {
            releaseAll()
            lastError = null
            if (perApp) {
                registerSessionReceiver()
            } else {
                unregisterSessionReceiver()
                attach(GLOBAL_SESSION)
            }
            currentPerAppMode = perApp
        }
        pushGains()
        refreshUi()
    }

    // ---------- Efecto de audio ----------

    private fun wantedGains(): Pair<Int, Int> {
        val l = Prefs.leftDb(this)
        val r = Prefs.rightDb(this)
        return if (Prefs.swapSides(this)) Pair(r, l) else Pair(l, r)
    }

    private fun pushGains() {
        val (l, r) = wantedGains()
        for (gain in effects.values) {
            try {
                gain.setGains(l, r)
            } catch (e: Throwable) {
                lastError = ChannelGain.describe(e)
            }
        }
    }

    private fun attach(session: Int) {
        if (effects.containsKey(session)) return
        try {
            val gain = ChannelGain.create(session)
            effects[session] = gain
            val (l, r) = wantedGains()
            gain.setGains(l, r)
            lastError = null
        } catch (e: Throwable) {
            lastError = ChannelGain.describe(e)
        }
    }

    private fun detach(session: Int) {
        effects.remove(session)?.release()
    }

    private fun releaseAll() {
        for (gain in effects.values) gain.release()
        effects.clear()
    }

    private fun registerSessionReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        // Estos avisos los mandan otras apps (reproductores), por eso "exported".
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(sessionReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(sessionReceiver, filter)
        }
        receiverRegistered = true
    }

    private fun unregisterSessionReceiver() {
        if (!receiverRegistered) return
        try {
            unregisterReceiver(sessionReceiver)
        } catch (_: Throwable) {
        }
        receiverRegistered = false
    }

    // ---------- Estado y notificación ----------

    private fun computeStatus(): String {
        val noControl = effects.values.any { g ->
            try { !g.hasControl() } catch (_: Throwable) { false }
        }
        return when {
            currentPerAppMode == false && effects.containsKey(GLOBAL_SESSION) && noControl ->
                "Activo, pero otra app de audio (por ejemplo un ecualizador) tiene el control"
            currentPerAppMode == false && effects.containsKey(GLOBAL_SESSION) ->
                "Activo en todo el audio"
            currentPerAppMode == false ->
                "No se pudo activar en este teléfono" + (lastError?.let { ": $it" } ?: "")
            effects.isEmpty() ->
                "Modo por app: esperando a que una app de música empiece a sonar"
            else ->
                "Modo por app: activo en ${effects.size} " +
                    (if (effects.size == 1) "reproductor" else "reproductores")
        }
    }

    private fun refreshUi() {
        statusText = computeStatus()
        getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, buildNotification())
        onChange?.invoke()
    }

    private fun goForeground() {
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, "Control de volumen L/R", NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Muestra el ajuste actual y botones rápidos"
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    private fun serviceIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this, requestCode,
            Intent(this, BalanceService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun buildNotification(): Notification {
        val icon = Icon.createWithResource(this, R.drawable.ic_stat_balance)
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val title = "L " + Prefs.format(Prefs.leftDb(this)) +
            "   ·   R " + Prefs.format(Prefs.rightDb(this))

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_balance)
            .setContentTitle(title)
            .setContentText(statusText)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .addAction(Notification.Action.Builder(icon, "L −", serviceIntent(ACTION_LEFT_DOWN, 1)).build())
            .addAction(Notification.Action.Builder(icon, "L +", serviceIntent(ACTION_LEFT_UP, 2)).build())
            .addAction(Notification.Action.Builder(icon, "Apagar", serviceIntent(ACTION_STOP, 3)).build())
            .build()
    }
}
