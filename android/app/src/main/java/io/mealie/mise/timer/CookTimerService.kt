package io.mealie.mise.timer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import io.mealie.mise.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class CookTimerUiState(
    val label: String = "",
    val remainingSeconds: Int = 0,
    val running: Boolean = false,
)

object CookTimerStore {
    private val _state = MutableStateFlow(CookTimerUiState())
    val state: StateFlow<CookTimerUiState> = _state

    internal fun update(state: CookTimerUiState) {
        _state.value = state
    }
}

class CookTimerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val seconds = intent.getIntExtra(EXTRA_SECONDS, 60).coerceAtLeast(1)
                val label = intent.getStringExtra(EXTRA_LABEL) ?: "Cook Timer"
                CookTimerStore.update(CookTimerUiState(label = label, remainingSeconds = seconds, running = true))
                startForeground(NOTIF_ID_RUNNING, buildRunningNotification(label, seconds))
                startTicking()
            }
            ACTION_PAUSE -> {
                tickJob?.cancel()
                val cur = CookTimerStore.state.value
                CookTimerStore.update(cur.copy(running = false))
                val nm = getSystemService(NotificationManager::class.java)
                nm.notify(NOTIF_ID_RUNNING, buildRunningNotification("${cur.label} (Paused)", cur.remainingSeconds))
            }
            ACTION_RESUME -> {
                val cur = CookTimerStore.state.value
                if (cur.remainingSeconds > 0) {
                    CookTimerStore.update(cur.copy(running = true))
                    startForeground(NOTIF_ID_RUNNING, buildRunningNotification(cur.label, cur.remainingSeconds))
                    startTicking()
                }
            }
            ACTION_STOP -> {
                tickJob?.cancel()
                CookTimerStore.update(CookTimerUiState())
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startTicking() {
        tickJob?.cancel()
        tickJob = scope.launch {
            val nm = getSystemService(NotificationManager::class.java)
            while (true) {
                delay(1000L)
                val cur = CookTimerStore.state.value
                if (!cur.running) break
                val next = (cur.remainingSeconds - 1).coerceAtLeast(0)
                CookTimerStore.update(cur.copy(remainingSeconds = next, running = next > 0))
                if (next == 0) {
                    fireDoneAlert(cur.label)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    break
                } else {
                    nm.notify(NOTIF_ID_RUNNING, buildRunningNotification(cur.label, next))
                }
            }
        }
    }

    private fun fireDoneAlert(label: String) {
        val nm = getSystemService(NotificationManager::class.java)
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val doneNotif = NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Timer Done!")
            .setContentText(label.ifBlank { "Your kitchen timer finished." })
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setSound(soundUri)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        nm.notify(NOTIF_ID_DONE, doneNotif)

        runCatching {
            val pattern = longArrayOf(0, 400, 200, 400, 200, 600)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(VibratorManager::class.java)
                vm.defaultVibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                v.vibrate(VibrationEffect.createWaveform(pattern, -1))
            }
        }
    }

    private fun buildRunningNotification(label: String, remainingSec: Int): Notification {
        val mins = remainingSec / 60
        val secs = remainingSec % 60
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, CookTimerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_RUNNING)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(label.ifBlank { "Mise Cook Timer" })
            .setContentText("%02d:%02d remaining".format(mins, secs))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun ensureChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        val running = NotificationChannel(
            CHANNEL_RUNNING,
            "Active Cook Timers",
            NotificationManager.IMPORTANCE_LOW,
        )
        val done = NotificationChannel(
            CHANNEL_DONE,
            "Finished Cook Timers",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            enableVibration(true)
        }
        nm.createNotificationChannel(running)
        nm.createNotificationChannel(done)
    }

    override fun onDestroy() {
        tickJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "io.mealie.mise.timer.START"
        const val ACTION_PAUSE = "io.mealie.mise.timer.PAUSE"
        const val ACTION_RESUME = "io.mealie.mise.timer.RESUME"
        const val ACTION_STOP = "io.mealie.mise.timer.STOP"
        const val EXTRA_SECONDS = "seconds"
        const val EXTRA_LABEL = "label"
        private const val CHANNEL_RUNNING = "mise_timer_running"
        private const val CHANNEL_DONE = "mise_timer_done"
        private const val NOTIF_ID_RUNNING = 7001
        private const val NOTIF_ID_DONE = 7002

        fun start(context: Context, seconds: Int, label: String) {
            val intent = Intent(context, CookTimerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SECONDS, seconds)
                putExtra(EXTRA_LABEL, label)
            }
            context.startForegroundService(intent)
        }

        fun pause(context: Context) {
            context.startService(Intent(context, CookTimerService::class.java).setAction(ACTION_PAUSE))
        }

        fun resume(context: Context) {
            context.startService(Intent(context, CookTimerService::class.java).setAction(ACTION_RESUME))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, CookTimerService::class.java).setAction(ACTION_STOP))
        }
    }
}
