package io.github.sshcsbb.clipcrate

import android.net.Uri
import android.os.Handler
import android.os.Looper

enum class State { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

class Job(val id: String, val url: String, val choice: Choice) {
    @Volatile var state = State.QUEUED
    @Volatile var title: String = url
    @Volatile var status: String = ""
    /** 0..100, or -1 while the amount of work is unknown. */
    @Volatile var progress = -1
    @Volatile var uri: Uri? = null
    @Volatile var mime: String = "*/*"

    val isActive get() = state == State.QUEUED || state == State.RUNNING
}

/** Downloads of this app session, newest first. The list is only touched on the main thread. */
object Downloads {
    private val main = Handler(Looper.getMainLooper())
    val jobs = ArrayList<Job>()
    var listener: (() -> Unit)? = null

    fun add(job: Job) {
        jobs.add(0, job)
        changed()
    }

    fun find(id: String?): Job? = jobs.firstOrNull { it.id == id }

    fun clearFinished() {
        jobs.removeAll { !it.isActive }
        changed()
    }

    fun changed() {
        main.post { listener?.invoke() }
    }
}
