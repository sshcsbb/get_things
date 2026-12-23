package io.github.sshcsbb.clipcrate

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

/** Thin wrapper around yt-dlp and FFmpeg. Every call blocks: use it from a worker thread. */
object Engine {
    private const val PREFS = "engine"
    private const val LAST_UPDATE = "last_update"
    private const val UPDATE_INTERVAL_MS = 24 * 60 * 60 * 1000L

    private val YOUTUBE = Regex("^https?://([\\w-]+\\.)*(youtube\\.com|youtube-nocookie\\.com|youtu\\.be)/", RegexOption.IGNORE_CASE)

    /** The one yt-dlp client that needs neither a JavaScript challenge nor a token. */
    private const val FAST_CLIENT = "youtube:player_client=visionos"

    private var ready = false

    /** Keeps yt-dlp from being replaced while it is running. */
    private val runLock = Any()

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        val app = context.applicationContext
        YoutubeDL.getInstance().init(app)
        FFmpeg.getInstance().init(app)
        addMissingCxxRuntime(app)
        ready = true
    }

    /** See copyCxxShared in app/build.gradle.kts. */
    private fun addMissingCxxRuntime(context: Context) {
        val name = "libc++_shared.so"
        val source = File(context.applicationInfo.nativeLibraryDir, name)
        val libDir = File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib")
        val target = File(libDir, name)
        if (source.exists() && libDir.isDirectory && !target.exists()) source.copyTo(target)
    }

    /** Null until the first update, because the bundled copy does not report its version. */
    fun version(context: Context): String? =
        YoutubeDL.getInstance().versionName(context)?.removePrefix("yt-dlp")?.trim()

    fun updateIsDue(context: Context): Boolean {
        val last = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(LAST_UPDATE, 0)
        return System.currentTimeMillis() - last > UPDATE_INTERVAL_MS
    }

    /** Sites change often, so an up-to-date yt-dlp matters more than an up-to-date app. */
    fun update(context: Context) {
        init(context)
        synchronized(runLock) {
            YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext, YoutubeDL.UpdateChannel.STABLE)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(LAST_UPDATE, System.currentTimeMillis()).apply()
    }

    /**
     * YouTube's default clients make the slow bundled QuickJS solve a challenge for every link.
     * The fast client skips that, but may not work for every video, so callers need a fallback.
     */
    fun hasFastClient(url: String) = YOUTUBE.containsMatchIn(url)

    /** Downloads [url] into [dir] and returns the finished file. */
    fun download(
        context: Context,
        url: String,
        choice: Choice,
        dir: File,
        processId: String,
        artwork: Boolean = true,
        fastClient: Boolean = false,
        extraOptions: List<String> = emptyList(),
        onOutput: (Float, String) -> Unit
    ): File {
        init(context)
        dir.mkdirs()
        val request = YoutubeDLRequest(url)
        choice.apply(request, artwork)
        if (fastClient) request.addOption("--extractor-args", FAST_CLIENT)
        request.addOption("--no-playlist")
        request.addOption("--playlist-items", "1")
        request.addOption("--embed-metadata")
        request.addOption("--no-mtime")
        request.addOption("--newline")
        request.addOption("--windows-filenames")
        request.addOption("--retries", "5")
        request.addOption("-o", File(dir, "%(title).120B.%(ext)s").absolutePath)
        extraOptions.forEach { request.addOption(it) }

        synchronized(runLock) {
            YoutubeDL.getInstance().execute(request, processId, false) { percent, _, line ->
                onOutput(percent, line)
            }
        }
        return dir.listFiles().orEmpty()
            .filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".jpg") }
            .maxByOrNull { it.length() }
            ?: throw IllegalStateException("The download finished without a file")
    }

    fun cancel(processId: String) {
        YoutubeDL.getInstance().destroyProcessById(processId)
    }

    /** Reduces yt-dlp's stderr to the line that explains the failure. */
    fun readableError(error: Throwable): String {
        val lines = error.message.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }
        val line = lines.lastOrNull { it.startsWith("ERROR:") } ?: lines.lastOrNull()
        return line?.removePrefix("ERROR:")?.trim() ?: error.javaClass.simpleName
    }
}
