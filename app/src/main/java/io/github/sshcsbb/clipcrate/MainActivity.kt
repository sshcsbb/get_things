package io.github.sshcsbb.clipcrate

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import java.util.UUID

class MainActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var url: EditText
    private lateinit var type: RadioGroup
    private lateinit var options: RadioGroup
    private lateinit var note: TextView
    private lateinit var jobList: LinearLayout
    private lateinit var engine: TextView
    private var updating = false

    private val audioSelected get() = type.checkedRadioButtonId == R.id.type_audio

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = getPreferences(Context.MODE_PRIVATE)
        url = findViewById(R.id.url)
        type = findViewById(R.id.type)
        options = findViewById(R.id.options)
        note = findViewById(R.id.note)
        jobList = findViewById(R.id.jobs)
        engine = findViewById(R.id.engine)

        type.check(if (prefs.getBoolean(KEY_AUDIO, true)) R.id.type_audio else R.id.type_video)
        type.setOnCheckedChangeListener { _, _ ->
            prefs.edit().putBoolean(KEY_AUDIO, audioSelected).apply()
            showOptions()
        }
        showOptions()

        findViewById<View>(R.id.paste).setOnClickListener { paste() }
        findViewById<View>(R.id.download).setOnClickListener { startDownload() }
        findViewById<View>(R.id.clear).setOnClickListener { Downloads.clearFinished() }
        engine.setOnClickListener { updateEngine() }
        loadEngine()

        if (savedInstanceState == null) readShared(intent)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(NOTIFICATIONS), 0)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readShared(intent)
    }

    override fun onStart() {
        super.onStart()
        Downloads.listener = { renderJobs() }
        renderJobs()
    }

    override fun onStop() {
        Downloads.listener = null
        super.onStop()
    }

    private fun readShared(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val link = findLink(intent.getStringExtra(Intent.EXTRA_TEXT))
        if (link == null) toast(R.string.error_no_link) else url.setText(link)
    }

    private fun paste() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip
        val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this) else null
        val link = findLink(text)
        if (link == null) toast(R.string.error_no_link) else url.setText(link)
    }

    private fun findLink(text: CharSequence?): String? =
        text?.let { Regex("https?://\\S+", RegexOption.IGNORE_CASE).find(it)?.value }

    private fun showOptions() {
        val audio = audioSelected
        val labels = if (audio) AudioFormat.values().map { it.label } else VideoQuality.values().map { it.label }
        val key = if (audio) KEY_FORMAT else KEY_QUALITY
        val fallback = if (audio) AudioFormat.M4A.ordinal else VideoQuality.P1080.ordinal
        val selected = prefs.getInt(key, fallback).coerceIn(0, labels.size - 1)

        options.setOnCheckedChangeListener(null)
        options.clearCheck()
        options.removeAllViews()
        labels.forEachIndexed { index, label ->
            val chip = layoutInflater.inflate(R.layout.item_chip, options, false) as RadioButton
            chip.id = index + 1
            chip.text = label
            options.addView(chip)
        }
        options.check(selected + 1)
        options.setOnCheckedChangeListener { _, id ->
            if (id > 0) prefs.edit().putInt(key, id - 1).apply()
            showNote()
        }
        showNote()
    }

    private fun selectedIndex() = Math.max(options.checkedRadioButtonId - 1, 0)

    private fun showNote() {
        note.setText(if (audioSelected) AudioFormat.values()[selectedIndex()].note else R.string.note_video)
    }

    private fun startDownload() {
        val link = findLink(url.text)
        if (link == null) {
            toast(R.string.error_no_link)
            return
        }
        val choice =
            if (audioSelected) Choice.Audio(AudioFormat.values()[selectedIndex()])
            else Choice.Video(VideoQuality.values()[selectedIndex()])
        val job = Job(UUID.randomUUID().toString(), link, choice)
        job.status = getString(R.string.status_queued)
        DownloadService.enqueue(this, job)
        url.setText("")
    }

    private fun renderJobs() {
        val jobs = Downloads.jobs
        // A download may have updated yt-dlp on its way.
        if (!updating && Engine.version(this) != null) engine.text = engineText()
        findViewById<View>(R.id.jobs_header).visibility = if (jobs.isEmpty()) View.GONE else View.VISIBLE
        findViewById<View>(R.id.clear).visibility = if (jobs.any { !it.isActive }) View.VISIBLE else View.GONE
        while (jobList.childCount > jobs.size) jobList.removeViewAt(jobList.childCount - 1)
        while (jobList.childCount < jobs.size) {
            layoutInflater.inflate(R.layout.item_job, jobList as ViewGroup, true)
        }
        jobs.forEachIndexed { index, job -> bind(jobList.getChildAt(index), job) }
    }

    private fun bind(view: View, job: Job) {
        view.findViewById<TextView>(R.id.job_title).text = job.title
        view.findViewById<TextView>(R.id.job_format).text = job.choice.label
        val status = view.findViewById<TextView>(R.id.job_status)
        status.text = if (job.state == State.CANCELLED) getString(R.string.status_cancelled) else job.status
        status.setTextColor(getColor(if (job.state == State.FAILED) R.color.error else R.color.muted))

        val bar = view.findViewById<ProgressBar>(R.id.job_progress)
        bar.visibility = if (job.state == State.RUNNING) View.VISIBLE else View.GONE
        bar.isIndeterminate = job.progress < 0
        if (job.progress >= 0) bar.progress = job.progress

        val primary = view.findViewById<Button>(R.id.job_primary)
        val share = view.findViewById<Button>(R.id.job_share)
        share.visibility = if (job.state == State.DONE) View.VISIBLE else View.GONE
        share.setOnClickListener { share(job) }
        when {
            job.isActive -> {
                primary.setText(R.string.cancel)
                primary.setOnClickListener { DownloadService.cancel(job) }
            }
            job.state == State.DONE -> {
                primary.setText(R.string.open)
                primary.setOnClickListener { open(job) }
            }
            else -> {
                primary.setText(R.string.retry)
                primary.setOnClickListener { retry(job) }
            }
        }
    }

    private fun retry(job: Job) {
        Downloads.jobs.remove(job)
        val again = Job(UUID.randomUUID().toString(), job.url, job.choice)
        again.status = getString(R.string.status_queued)
        DownloadService.enqueue(this, again)
    }

    private fun open(job: Job) {
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(job.uri, job.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(view)
        } catch (e: ActivityNotFoundException) {
            toast(R.string.error_no_player)
        }
    }

    private fun share(job: Job) {
        val send = Intent(Intent.ACTION_SEND).setType(job.mime)
            .putExtra(Intent.EXTRA_STREAM, job.uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, null))
    }

    private fun loadEngine() {
        engine.setText(R.string.engine_starting)
        inBackground {
            try {
                Engine.init(this)
                engineText()
            } catch (e: Exception) {
                getString(R.string.engine_failed, Engine.readableError(e))
            }
        }
    }

    private fun updateEngine() {
        if (updating) return
        if (Downloads.jobs.any { it.isActive }) {
            toast(R.string.engine_busy)
            return
        }
        updating = true
        engine.setText(R.string.status_updating)
        inBackground {
            try {
                Engine.update(this)
                engineText()
            } catch (e: Exception) {
                getString(R.string.engine_failed, Engine.readableError(e))
            }
        }
    }

    private fun engineText(): String {
        val version = Engine.version(this)
        return if (version == null) getString(R.string.engine_bundled) else getString(R.string.engine_version, version)
    }

    private fun inBackground(work: () -> String) {
        Thread {
            val text = work()
            runOnUiThread {
                updating = false
                engine.text = text
            }
        }.start()
    }

    private fun toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private companion object {
        const val NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"
        const val KEY_AUDIO = "audio"
        const val KEY_FORMAT = "format"
        const val KEY_QUALITY = "quality"
    }
}
