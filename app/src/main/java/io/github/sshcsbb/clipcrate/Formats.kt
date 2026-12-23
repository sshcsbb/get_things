package io.github.sshcsbb.clipcrate

import com.yausername.youtubedl_android.YoutubeDLRequest

/** Audio choices. [source] prefers a stream that needs no re-encoding for that format. */
enum class AudioFormat(val label: String, val ext: String, val source: String, val note: Int) {
    OPUS("Opus", "opus", "ba[acodec^=opus]/ba/b", R.string.note_opus),
    M4A("M4A", "m4a", "ba[ext=m4a]/ba/b", R.string.note_m4a),
    MP3("MP3", "mp3", "ba/b", R.string.note_mp3),
    FLAC("FLAC", "flac", "ba/b", R.string.note_flac)
}

/** Maximum video height; 0 means no limit. */
enum class VideoQuality(val label: String, val height: Int) {
    BEST("Best", 0),
    P2160("4K", 2160),
    P1440("1440p", 1440),
    P1080("1080p", 1080),
    P720("720p", 720),
    P480("480p", 480),
    P360("360p", 360)
}

sealed class Choice {
    abstract val label: String
    abstract fun apply(request: YoutubeDLRequest, artwork: Boolean)

    class Audio(private val format: AudioFormat) : Choice() {
        override val label = format.label

        override fun apply(request: YoutubeDLRequest, artwork: Boolean) {
            request.addOption("-f", format.source)
            request.addOption("-x")
            request.addOption("--audio-format", format.ext)
            if (format == AudioFormat.MP3) request.addOption("--audio-quality", "320K")
            if (artwork) {
                request.addOption("--embed-thumbnail")
                request.addOption("--convert-thumbnails", "jpg")
            }
        }
    }

    class Video(private val quality: VideoQuality) : Choice() {
        override val label = "MP4 " + quality.label

        override fun apply(request: YoutubeDLRequest, artwork: Boolean) {
            val res = if (quality.height == 0) "res" else "res:" + quality.height
            request.addOption("-f", "bv*+ba/b")
            // Resolution first, then the codecs that play on nearly every device.
            request.addOption("-S", "lang,$res,fps,vcodec:h264,acodec:aac")
            request.addOption("--merge-output-format", "mp4")
            // WebM is left alone because its codecs do not always fit in an MP4 file.
            request.addOption("--remux-video", "mov>mp4/flv>mp4/ts>mp4/mkv>mp4")
        }
    }
}
