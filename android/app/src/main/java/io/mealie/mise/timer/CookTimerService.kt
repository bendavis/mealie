package io.mealie.mise.timer

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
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
import java.util.concurrent.atomic.AtomicLong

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

/**
 * Counts down to a fixed end time (elapsedRealtime, which keeps counting in deep sleep) rather than
 * subtracting a second per tick, so a sleeping phone can't make the timer run late. A partial wake lock keeps
 * the tick loop alive with the screen off, and an exact alarm rings the timer even if the loop is held up.
 */
class CookTimerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    /** elapsedRealtime at which the running timer ends; 0 when paused or idle. */
    private var endAtElapsed = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        CookTimerAlerts.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val seconds = intent.getIntExtra(EXTRA_SECONDS, 60).coerceAtLeast(1)
                val label = intent.getStringExtra(EXTRA_LABEL) ?: "Cook Timer"
                startForeground(NOTIF_ID_RUNNING, buildRunningNotification(label, seconds, running = true))
                run(label, seconds)
            }
            ACTION_PAUSE -> {
                val cur = CookTimerStore.state.value
                if (!cur.running) return START_NOT_STICKY
                val remaining = remainingSeconds()
                halt()
                CookTimerStore.update(cur.copy(remainingSeconds = remaining, running = false))
                notifyRunning(cur.label, remaining, running = false)
            }
            ACTION_RESUME -> {
                val cur = CookTimerStore.state.value
                if (!cur.running && cur.remainingSeconds > 0) {
                    startForeground(NOTIF_ID_RUNNING, buildRunningNotification(cur.label, cur.remainingSeconds, running = true))
                    run(cur.label, cur.remainingSeconds)
                }
            }
            ACTION_STOP -> {
                halt()
                CookTimerStore.update(CookTimerUiState())
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun run(label: String, seconds: Int) {
        halt()
        endAtElapsed = SystemClock.elapsedRealtime() + seconds * 1000L
        acquireWakeLock(seconds * 1000L + WAKE_LOCK_SLACK_MS)
        CookTimerAlerts.scheduleAlarm(this, endAtElapsed, label)
        CookTimerStore.update(CookTimerUiState(label = label, remainingSeconds = seconds, running = true))
        notifyRunning(label, seconds, running = true)
        tickJob = scope.launch {
            while (true) {
                val msLeft = endAtElapsed - SystemClock.elapsedRealtime()
                if (msLeft <= 0) {
                    finish(label)
                    break
                }
                val left = ((msLeft + 999) / 1000).toInt()
                val cur = CookTimerStore.state.value
                if (cur.remainingSeconds != left) CookTimerStore.update(cur.copy(remainingSeconds = left))
                // Wake exactly on the next second boundary of the countdown.
                delay((msLeft - 1) % 1000 + 1)
            }
        }
    }

    private fun finish(label: String) {
        val endAt = endAtElapsed
        endAtElapsed = 0L
        CookTimerAlerts.cancelAlarm(this)
        CookTimerStore.update(CookTimerUiState())
        CookTimerAlerts.fireDone(this, label, endAt)
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Stops the countdown, alarm and wake lock without touching the UI state. */
    private fun halt() {
        tickJob?.cancel()
        tickJob = null
        endAtElapsed = 0L
        CookTimerAlerts.cancelAlarm(this)
        releaseWakeLock()
    }

    private fun remainingSeconds(): Int {
        if (endAtElapsed == 0L) return CookTimerStore.state.value.remainingSeconds
        val msLeft = endAtElapsed - SystemClock.elapsedRealtime()
        return ((msLeft + 999) / 1000).toInt().coerceAtLeast(0)
    }

    private fun acquireWakeLock(timeoutMs: Long) {
        releaseWakeLock()
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Mise:CookTimer").apply {
            setReferenceCounted(false)
            acquire(timeoutMs)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun notifyRunning(label: String, remainingSec: Int, running: Boolean) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIF_ID_RUNNING, buildRunningNotification(label, remainingSec, running))
    }

    /**
     * While running the notification counts down on its own (a chronometer), so it stays right even between
     * updates from this service.
     */
    private fun buildRunningNotification(label: String, remainingSec: Int, running: Boolean): Notification {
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
        val toggleIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, CookTimerService::class.java).setAction(if (running) ACTION_PAUSE else ACTION_RESUME),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = label.ifBlank { "Mise Cook Timer" }
        val builder = NotificationCompat.Builder(this, CookTimerAlerts.CHANNEL_RUNNING)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(if (running) title else "$title (Paused)")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, if (running) "Pause" else "Resume", toggleIntent)
            .addAction(0, "Stop", stopIntent)
        if (running) {
            builder.setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setWhen(System.currentTimeMillis() + remainingSec * 1000L)
                .setShowWhen(true)
                .setContentText("Remaining")
        } else {
            builder.setShowWhen(false)
                .setContentText("%02d:%02d remaining".format(remainingSec / 60, remainingSec % 60))
        }
        return builder.build()
    }

    override fun onDestroy() {
        tickJob?.cancel()
        releaseWakeLock()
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
        private const val NOTIF_ID_RUNNING = 7001
        private const val WAKE_LOCK_SLACK_MS = 60_000L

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

/** Fires the done alert from the exact alarm, in case the service's countdown was held up or killed. */
class CookTimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            CookTimerAlerts.ACTION_ALARM -> {
                val endAt = intent.getLongExtra(CookTimerAlerts.EXTRA_END_AT, 0L)
                val label = intent.getStringExtra(CookTimerService.EXTRA_LABEL) ?: "Cook Timer"
                if (CookTimerAlerts.fireDone(context, label, endAt)) {
                    CookTimerStore.update(CookTimerUiState())
                    // The service (if still alive) would otherwise keep its wake lock and notification.
                    runCatching { CookTimerService.stop(context) }
                }
            }
            CookTimerAlerts.ACTION_DISMISS ->
                context.getSystemService(NotificationManager::class.java).cancel(CookTimerAlerts.NOTIF_ID_DONE)
        }
    }
}

internal object CookTimerAlerts {
    const val CHANNEL_RUNNING = "mise_timer_running"

    /**
     * Notification channels can't be changed once created, and the first "done" channel played the ordinary
     * notification sound, so the alarm sound lives on a new channel and the old one is deleted.
     */
    private const val CHANNEL_DONE = "mise_timer_alarm"
    private const val OLD_CHANNEL_DONE = "mise_timer_done"
    const val NOTIF_ID_DONE = 7002
    const val ACTION_ALARM = "io.mealie.mise.timer.ALARM"
    const val ACTION_DISMISS = "io.mealie.mise.timer.DISMISS"
    const val EXTRA_END_AT = "end_at"

    /** End time of the last timer that rang, so the service and the alarm never both ring for one timer. */
    private val lastFiredEndAt = AtomicLong(-1L)

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel(OLD_CHANNEL_DONE)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_RUNNING, "Active Cook Timers", NotificationManager.IMPORTANCE_LOW),
        )
        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_DONE, "Finished Cook Timers", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Rings when a cook timer finishes"
                setSound(
                    alarmSound,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 400, 200, 400, 200, 600)
            },
        )
    }

    private fun alarmIntent(context: Context, endAtElapsed: Long, label: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, CookTimerAlarmReceiver::class.java)
                .setAction(ACTION_ALARM)
                .putExtra(EXTRA_END_AT, endAtElapsed)
                .putExtra(CookTimerService.EXTRA_LABEL, label),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun scheduleAlarm(context: Context, endAtElapsed: Long, label: String) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent(context, endAtElapsed, label)
        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exactAllowed) {
            am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, endAtElapsed, pi)
        } else {
            // Without exact-alarm access the wake-locked countdown in the service is what rings on time.
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, endAtElapsed, pi)
        }
    }

    fun cancelAlarm(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context, 0L, ""))
    }

    /** Rings once per timer (keyed by its end time). Returns false if this timer already rang. */
    fun fireDone(context: Context, label: String, endAtElapsed: Long): Boolean {
        val previous = lastFiredEndAt.getAndSet(endAtElapsed)
        if (endAtElapsed != 0L && previous == endAtElapsed) return false
        ensureChannels(context)
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val dismissIntent = PendingIntent.getBroadcast(
            context,
            1,
            Intent(context, CookTimerAlarmReceiver::class.java).setAction(ACTION_DISMISS),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Timer Done!")
            .setContentText(label.ifBlank { "Your kitchen timer finished." })
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .addAction(0, "Dismiss", dismissIntent)
            .build()
        // Keep ringing until it is opened, dismissed or swiped away, like a kitchen timer.
        notification.flags = notification.flags or Notification.FLAG_INSISTENT
        context.getSystemService(NotificationManager::class.java).notify(NOTIF_ID_DONE, notification)
        return true
    }
}
