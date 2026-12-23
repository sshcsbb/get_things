# ClipCrate

A free, open-source video and audio downloader for Android. No ads, no account, no tracking.

ClipCrate runs [yt-dlp](https://github.com/yt-dlp/yt-dlp) and [FFmpeg](https://ffmpeg.org) on your phone, so it works with YouTube and the [many other sites yt-dlp supports](https://github.com/yt-dlp/yt-dlp/blob/master/supportedsites.md).

## Features

- Save video as MP4, from 360p up to the best quality available (WebM when a site offers nothing else)
- Save audio as Opus, M4A, MP3 or FLAC, with cover art and tags
- Share a link from another app straight to ClipCrate
- Queue downloads and keep them running in the background
- Update yt-dlp from inside the app (checked at most once a day when you download)
- Light and dark theme

## Which audio format should I pick?

| Format | Pick it when | Conversion |
| --- | --- | --- |
| **Opus** | You want the best quality for the size | Usually none |
| **M4A** | You want it to play almost everywhere (default) | Usually none |
| **MP3** | An old player or car stereo needs it | Always, at 320 kbps |
| **FLAC** | The site offers lossless audio | Yes, or none if the source is FLAC |

Most streaming sites, YouTube included, only serve lossy audio. Converting that to 320 kbps MP3 or FLAC makes the file bigger, not better.

## Install

Requires Android 10 or later.

1. Download [ClipCrate-arm64-v8a.apk](https://github.com/sshcsbb/get_things/raw/apk/ClipCrate-arm64-v8a.apk). Old 32-bit phones need [ClipCrate-armeabi-v7a.apk](https://github.com/sshcsbb/get_things/raw/apk/ClipCrate-armeabi-v7a.apk) instead.
2. Open it and allow installation from this source.

Files are saved to `Music/ClipCrate` and `Movies/ClipCrate`.

## Known limits

- A playlist link downloads only one item.
- Private, members-only and age-restricted videos are not supported, because the app has no sign-in.
- Phones that use 16 KB memory pages may fail to run the bundled FFmpeg ([upstream issue](https://github.com/yausername/youtubedl-android/issues/365)).
- If downloads suddenly fail, tap the yt-dlp version in the app to update it.

## Build

You need JDK 17, the Android SDK (API 35) and any NDK version installed through the SDK Manager.

```sh
./gradlew assembleRelease
```

APKs are written to `app/build/outputs/apk/release`. Without a release key they are signed with your debug key. To use your own, set `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.

Run the on-device engine test with `./gradlew connectedDebugAndroidTest`.

## Legal

Download only content you own, that is openly licensed, or that you have permission to save. You are responsible for following copyright law and the terms of the sites you use. ClipCrate is not affiliated with any of them.

## License

[GPL-3.0](LICENSE). Built with [youtubedl-android](https://github.com/yausername/youtubedl-android), yt-dlp, FFmpeg, Python and QuickJS.
