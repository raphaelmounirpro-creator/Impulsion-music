package be.raph.pulse.data.download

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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import be.raph.pulse.MainActivity
import be.raph.pulse.PulseApplication
import be.raph.pulse.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

/** Keeps the process alive while the queue works (screen off, other apps), with a progress notification. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Téléchargements", NotificationManager.IMPORTANCE_LOW))
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, ID, notification("Préparation…", 0, 0), type)
        scope.coroutineContext.cancelChildren()
        scope.launch {
            (application as PulseApplication).downloads.jobs.collectLatest { jobs ->
                val pending = jobs.count { !it.finished }
                if (pending == 0) {
                    stopSelf()
                    return@collectLatest
                }
                val done = jobs.count { it.state is JobState.Done }
                val current = jobs.firstOrNull { it.state is JobState.Downloading || it.state is JobState.Searching }
                val text = current?.let { "${it.item.artist} – ${it.item.title}".trim(' ', '–') } ?: "En attente…"
                manager.notify(ID, notification(text, done, jobs.size))
                delay(500)
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        (application as PulseApplication).downloads.cancelAll()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(text: String, done: Int, total: Int): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_pulse)
            .setContentTitle(if (total > 0) "Téléchargement $done/$total" else "Téléchargement")
            .setContentText(text)
            .setProgress(total, done, total == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .build()
    }

    companion object {
        private const val CHANNEL = "downloads"
        private const val ID = 42

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
            } catch (refused: IllegalStateException) {
                // Started from the background (rare): the queue still runs while the app is open.
            }
        }
    }
}
