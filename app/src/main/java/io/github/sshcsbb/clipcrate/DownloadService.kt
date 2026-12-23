package io.github.sshcsbb.clipcrate

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.io.File
import java.util.concurrent.Executors

/** Runs the queue one download at a time and keeps it alive while the app is in the background. */
class DownloadService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var notifications: NotificationManager
    private lateinit var wakeLock: PowerManager.WakeLock
    private var pending = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW)
        )
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ClipCrate:download")
        wakeLock.setReferenceCounted(false)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(
            NOTIFICATION_ID,
            notification(getString(R.string.app_name), getString(R.string.status_preparing), -1),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        val job = Downloads.find(intent?.getStringExtra(EXTRA_JOB))
        pending++
        worker.execute {
            if (job != null && job.state == State.QUEUED) run(job)
            main.post {
                pending--
                if (pending == 0) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Android 15+ limits this service type to a few hours per day and then calls this. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Downloads.jobs.filter { it.isActive }.forEach { cancel(it) }
        stopSelf()
    }

    override fun onDestroy() {
        worker.shutdown()
        if (wakeLock.isHeld) wakeLock.release()
        super.onDestroy()
    }

    private fun run(job: Job) {
        val dir = File(cacheDir, "jobs/" + job.id)
        job.state = State.RUNNING
        wakeLock.acquire(WAKE_LIMIT_MS)
        try {
            show(job, getString(R.string.status_preparing), -1)
            Engine.init(this)
            if (Engine.updateIsDue(this)) {
                show(job, getString(R.string.status_updating), -1)
                // Offline or rate-limited: carry on with the version already installed.
                try { Engine.update(this) } catch (e: Exception) { }
            }
            if (job.state == State.CANCELLED) return
            show(job, getString(R.string.status_connecting), -1)
            val file = fetch(job, dir)
            if (job.state == State.CANCELLED) return
            job.title = file.nameWithoutExtension
            show(job, getString(R.string.status_saving), -1)
            job.mime = MediaSaver.mimeOf(file)
            job.uri = MediaSaver.save(this, file, job.title)
            job.state = State.DONE
            show(job, getString(R.string.status_done, folderOf(job)), 100)
        } catch (e: Exception) {
            if (job.state != State.CANCELLED) {
                job.state = State.FAILED
                val error = Engine.readableError(e)
                show(job, if (error.contains("not a bot")) getString(R.string.error_bot_check) else error, -1)
            }
        } finally {
            dir.deleteRecursively()
            if (wakeLock.isHeld) wakeLock.release()
            Downloads.changed()
        }
    }

    private fun fetch(job: Job, dir: File): File {
        val output = { percent: Float, line: String -> onOutput(job, percent, line) }
        var artwork = true
        var fastClient = Engine.hasFastClient(job.url)
        while (true) {
            try {
                return Engine.download(this, job.url, job.choice, dir, job.id, artwork, fastClient, onOutput = output)
            } catch (e: Exception) {
                if (job.state == State.CANCELLED) throw e
                val artworkFailed = Regex("thumbnail|mutagen|AtomicParsley", RegexOption.IGNORE_CASE)
                    .containsMatchIn(Engine.readableError(e))
                when {
                    // Some covers cannot be embedded; the music matters more than its picture.
                    artwork && artworkFailed -> artwork = false
                    fastClient -> fastClient = false
                    else -> throw e
                }
                dir.deleteRecursively()
                show(job, getString(R.string.status_connecting), -1)
            }
        }
    }

    private fun onOutput(job: Job, percent: Float, line: String) {
        if (job.state != State.RUNNING) {
            // Cancelled before the process existed.
            Engine.cancel(job.id)
            return
        }
        val text = line.trim()
        if (text.startsWith(DESTINATION)) {
            // "Title.f137.mp4" -> "Title"
            job.title = File(text.removePrefix(DESTINATION).trim()).name
                .substringBeforeLast('.').replace(Regex("\\.f[0-9a-z-]+$"), "")
        }
        if (text.startsWith("[download]")) {
            if (percent < 0) show(job, getString(R.string.status_connecting), -1)
            else show(job, getString(R.string.status_downloading, percent.toInt()), percent.toInt())
        } else if (CONVERTING.any { text.startsWith(it) }) {
            show(job, getString(R.string.status_converting), -1)
        }
    }

    private fun show(job: Job, status: String, progress: Int) {
        if (job.state == State.CANCELLED || (job.status == status && job.progress == progress)) return
        job.status = status
        job.progress = progress
        Downloads.changed()
        if (job.state == State.RUNNING) {
            notifications.notify(NOTIFICATION_ID, notification(job.title, status, progress))
        }
    }

    private fun folderOf(job: Job) = if (job.mime.startsWith("audio/")) "Music/ClipCrate" else "Movies/ClipCrate"

    private fun notification(title: String, text: String, progress: Int): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, Math.max(progress, 0), progress < 0)
            .build()
    }

    companion object {
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION_ID = 1
        private const val EXTRA_JOB = "job"
        private const val DESTINATION = "[download] Destination:"
        private const val WAKE_LIMIT_MS = 3 * 60 * 60 * 1000L
        private val CONVERTING = listOf("[Merger]", "[ExtractAudio]", "[VideoRemuxer]", "[Metadata]", "[EmbedThumbnail]")

        fun enqueue(context: Context, job: Job) {
            Downloads.add(job)
            context.startForegroundService(
                Intent(context, DownloadService::class.java).putExtra(EXTRA_JOB, job.id)
            )
        }

        fun cancel(job: Job) {
            if (!job.isActive) return
            job.state = State.CANCELLED
            job.status = ""
            Downloads.changed()
            Thread { Engine.cancel(job.id) }.start()
        }
    }
}
