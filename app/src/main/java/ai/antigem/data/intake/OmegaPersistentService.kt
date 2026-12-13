package ai.antigem.data.intake

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import ai.antigem.MainActivity
import ai.antigem.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Foreground service for OMEGA Persistent Mode (Phase 2): keeps the long-horizon loop alive in the
 * shade with Pause/Resume + Stop actions, polls persistent_state.json every 10 seconds and holds a
 * PARTIAL_WAKE_LOCK only while the runner is ACTIVE (released while SLEEPING/PAUSED, so waits cost
 * no battery). Modeled on AgyVoiceCallService.
 */
class OmegaPersistentService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile
    private var lastState: PersistentState = PersistentState()

    @Volatile
    private var startedAtMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Always first: a service started with startForegroundService() must call startForeground()
        // immediately, whatever the action (Android ends the app otherwise).
        val started = runCatching {
            val n = notification(this, lastState, System.currentTimeMillis() / 1000.0)
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, n)
            }
        }
        if (started.isFailure) {
            android.util.Log.w("OmegaPersistent", "service could not go foreground: ${started.exceptionOrNull()}")
            stopSelf(startId)
            return START_NOT_STICKY
        }
        when (intent?.action) {
            OmegaPersistentContract.ACTION_PAUSE -> launchPersistentCommand("pause", startId)
            OmegaPersistentContract.ACTION_RESUME -> launchPersistentCommand("resume", startId)
            OmegaPersistentContract.ACTION_STOP -> launchPersistentCommand("stop", startId)
            else -> {
                startedAtMs = SystemClock.elapsedRealtime()
                startPolling(startId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        job?.cancel()
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    private fun launchPersistentCommand(verb: String, startId: Int) {
        scope.launch {
            val paths = paths()
            val command = when (verb) {
                "resume" -> OmegaPersistentContract.buildResumeCommand(paths)
                "stop" -> OmegaPersistentContract.buildStopCommand(paths)
                else -> OmegaPersistentContract.buildPauseCommand(paths)
            }
            runCatching {
                OmegaIntake.runKernelCommandSuspend(this@OmegaPersistentService, "omega-persistent-$verb", command)
            }
            if (verb == "stop") {
                releaseWakeLock()
                stopSelf(startId)
            } else {
                refreshNotification()
            }
        }
    }

    private fun startPolling(startId: Int) {
        job?.cancel()
        job = scope.launch {
            while (isActive) {
                val nowSec = System.currentTimeMillis() / 1000.0
                val state = readState()
                lastState = state
                manageWakeLock(state)
                runCatching {
                    getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification(this@OmegaPersistentService, state, nowSec))
                }
                if (!OmegaPersistentContract.isRunning(state)) {
                    val elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
                    if (elapsedMs >= START_GRACE_MS) {
                        if (state.mode == "DONE" || state.mode == "ESCALATED") {
                            runCatching {
                                getSystemService(NotificationManager::class.java).notify(FINAL_NOTIF_ID, finalNotification(this@OmegaPersistentService, state))
                            }
                        }
                        releaseWakeLock()
                        stopSelf(startId)
                        break
                    }
                }
                delay(POLL_MS)
            }
        }
    }

    private fun refreshNotification() {
        val state = readState()
        lastState = state
        manageWakeLock(state)
        runCatching {
            getSystemService(NotificationManager::class.java).notify(
                NOTIF_ID,
                notification(this, state, System.currentTimeMillis() / 1000.0)
            )
        }
    }

    private fun paths(): OmegaBridgePaths = OmegaBridge.resolve(File(OmegaIntake.homePath(applicationContext)))

    private fun readState(): PersistentState {
        val file = OmegaPersistentContract.stateFile(paths())
        val text = runCatching { if (file.canRead()) file.readText() else "" }.getOrDefault("")
        return OmegaPersistentContract.parseState(text)
    }

    private fun manageWakeLock(state: PersistentState) {
        if (OmegaPersistentContract.shouldHoldWakeLock(state)) {
            if (wakeLock == null) {
                runCatching {
                    wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
                        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "antigem:omega-persistent")
                        .apply { setReferenceCounted(false) }
                }
            }
            runCatching {
                if (wakeLock?.isHeld != true) wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        } else {
            releaseWakeLock()
        }
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
    }

    companion object {
        private const val CHANNEL = "omega_persistent"
        private const val NOTIF_ID = 7742
        private const val FINAL_NOTIF_ID = 7743
        private const val POLL_MS = 10_000L
        private const val START_GRACE_MS = 15_000L
        private const val WAKE_LOCK_TIMEOUT_MS = 60L * 60L * 1000L
        const val ACTION_OPEN_MISSIONS = "ai.antigem.action.OMEGA_PERSISTENT_OPEN"

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "OMEGA Persistent", NotificationManager.IMPORTANCE_LOW).apply {
                        description = "Shown while an OMEGA persistent mission is running"
                        setShowBadge(false)
                    }
                )
            }
        }

        private fun pendingFlags(): Int =
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)

        private fun notification(context: Context, state: PersistentState, nowEpochSec: Double): Notification {
            ensureChannel(context)
            val flags = pendingFlags()
            fun serviceAction(action: String, code: Int): PendingIntent =
                PendingIntent.getService(context, code, Intent(context, OmegaPersistentService::class.java).setAction(action), flags)
            val openIntent = Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_MISSIONS)
                .putExtra("omega_open_missions", true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val open = PendingIntent.getActivity(context, 0, openIntent, flags)
            val title = "∞ OMEGA Persistent · ${state.mode}"
            val text = "${OmegaPersistentContract.formatElapsedVsBudget(state, nowEpochSec)} · " +
                "Pass ${state.passNum}/${state.maxPasses} · ${state.goal.take(60)}"
            val builder = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
            if (state.mode == "PAUSED") {
                builder.addAction(0, "Resume", serviceAction(OmegaPersistentContract.ACTION_RESUME, 1))
            } else {
                builder.addAction(0, "Pause", serviceAction(OmegaPersistentContract.ACTION_PAUSE, 1))
            }
            builder.addAction(0, "Stop", serviceAction(OmegaPersistentContract.ACTION_STOP, 2))
            return builder.build()
        }

        private fun finalNotification(context: Context, state: PersistentState): Notification {
            ensureChannel(context)
            val flags = pendingFlags()
            val openIntent = Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_MISSIONS)
                .putExtra("omega_open_missions", true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val open = PendingIntent.getActivity(context, 0, openIntent, flags)
            val title = if (state.mode == "ESCALATED") "∞ OMEGA Persistent · ESCALATED" else "∞ OMEGA Persistent · DONE"
            val body = when {
                state.mode == "ESCALATED" && state.lastError.isNotBlank() -> state.lastError.take(160)
                state.goal.isNotBlank() -> state.goal.take(160)
                else -> "Pass ${state.passNum}/${state.maxPasses} complete"
            }
            return NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
        }

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, OmegaPersistentService::class.java).setAction(OmegaPersistentContract.ACTION_START)
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, OmegaPersistentService::class.java))
        }
    }
}
