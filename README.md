# ZTDM (Zex Turbo Download Manager)

ZTDM is an independent native Android download manager built with Kotlin, Jetpack Compose, Material 3, and a custom multi-connection HTTP Range engine. It operates standalone and also accepts download handoffs from 7 Browser via Android Intents.

Application ID: `com.zex.ztdm`  
Version: `1.0.0`  
License: MIT

## Features

- Multi-connection segmented HTTP downloads using `Range` requests with automatic fallback to single-connection streaming when a server does not support partial content
- Server capability probe (`HEAD` with ranged `GET` verification) displaying real file size, HTTP status, and resume support before starting
- Safe temporary segment files (`.ztdm_tmp_<id>/seg_<n>.part`) merged atomically only after all bytes match the expected total
- Optional SHA-256 checksum verification that removes corrupt outputs on mismatch
- Real byte-rate speed smoothing and ETA calculated strictly from actual transferred bytes
- Persistent SQLite (WAL mode) queue that recovers interrupted downloads into `Paused` state across app restarts
- Duplicate URL detection and automatic numbered filename deduplication
- Separate status views (`All`, `Downloading`, `Queued`, `Completed`, `Failed`), file category filters (`Documents`, `Archives`, `Video`, `Audio`, `Apps`, `Images`, `Other`), and live search
- Priority scheduling (`High`, `Normal`, `Low`), configurable concurrent downloads (1 to 8), and per-download connections (1 to 16)
- Automatic retry with backoff on transient errors, Wi-Fi-only option, and foreground `dataSync` notification with Pause all action
- Open and share completed files securely through `FileProvider`
- Explicit Intent integration (`com.zex.ztdm.action.ENQUEUE_DOWNLOAD`) plus `ACTION_SEND` plain-text URL sharing
- Light, dark, and system themes

## Screenshots

No device screenshots are bundled in this release. After installing on an Android 10+ device, capture views for the main download list, add-download server probe dialog, segmented transfer details, and settings screen.

## Architecture

ZTDM keeps its download core decoupled from Android UI code so it can be integration-tested directly on the JVM:

- `data/` defines `DownloadTask`, `DownloadSegment`, `FormatUtils` (Content-Disposition RFC 5987 parsing, URL validation, categorization, SHA-256), `ZtdmDatabase` (WAL-mode SQLite), and `ZtdmSettingsStore`.
- `engine/HttpProbe.kt` follows redirects up to 10 hops, parses `Content-Range` / `Accept-Ranges` / `ETag`, and flags HTTP 401/403/404/410 responses.
- `engine/SegmentPlanner.kt` splits ranged downloads evenly across connections while enforcing a minimum segment size and falling back to one stream for small or unseekable resources.
- `engine/DownloadEngine.kt` coordinates concurrent queues, parallel segment coroutines, live speed reporting, safe merging, pause/resume recovery, and retries.
- `engine/DownloadForegroundService.kt` maintains an Android 10 to 15 compliant `dataSync` foreground notification while transfers are active.
- `ui/` renders Jetpack Compose views driven by `ZtdmViewModel` state flows.

## Technology Stack

- Kotlin 2.0.21
- Android Gradle Plugin 8.5.2 (Gradle 8.8)
- Jetpack Compose (BOM 2024.10.01) and Material 3
- AndroidX Core, Activity Compose, Lifecycle ViewModel/Runtime Compose
- Kotlin Coroutines and Flow
- `java.net.HttpURLConnection`, SQLite (`SQLiteOpenHelper`), and `FileProvider`

## Requirements

- Android 10 (API 29) or newer
- Android Studio or JDK 17+ with Android SDK 35 to build from source

## Installation

1. Download the `ztdm-v1.0.0-release.apk` asset from the GitHub Releases page.
2. Enable **Install unknown apps** for your file manager or browser if prompted.
3. Open the APK file and confirm installation.

## Build Instructions

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

To build a signed release APK, supply signing credentials via environment variables or an untracked `keystore.properties` file:

```properties
storeFile=/path/to/release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=YOUR_KEY_ALIAS
keyPassword=YOUR_KEY_PASSWORD
```

Then run:

```bash
./gradlew assembleRelease
```

The release APK is written to `app/build/outputs/apk/release/`.

## Usage

- Tap **+** to add a direct HTTP or HTTPS URL. Tap **Check server** to inspect size and resume capability before starting.
- Tap any download card to inspect its per-segment progress bars, transfer mode, URL, SHA-256 hash, or error details.
- Share any URL from another app directly to ZTDM, or select **Download with ZTDM** inside 7 Browser.
- Choose between scoped App Downloads and the shared `Download` folder in **Settings > Storage**.

## Compatibility

- Minimum SDK: API 29 (Android 10)
- Target / Compile SDK: API 35 (Android 15)
- ABI support: pure Kotlin/DEX APK (no custom native `.so` libraries), compatible with `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`

## Known Limitations

- Downloads requiring browser session cookies or interactive logins (HTTP 401/cookie-gated CDNs) are not automatically authenticated.
- Android 14+ enforces system foreground `dataSync` service time limits when running long transfers entirely in the background.
- Choosing the shared public `Download` directory on some Android 11+ OEM builds may restrict direct file paths; the default scoped App Downloads directory works without extra storage permissions.
- Speed and ETA are computed from actual received bytes and may read `Unknown` briefly at the start of a transfer or when the server omits `Content-Length`.

## Contributing

Fork the repository, create a feature branch, run `./gradlew testDebugUnitTest lintDebug`, and open a pull request describing the change. Never commit signing keys or local configuration files.

## License

Licensed under the MIT License. See [LICENSE](LICENSE).

Third-party libraries used: AndroidX Compose, AndroidX Core/Activity/Lifecycle (Apache License 2.0), Kotlin Standard Library and Coroutines (Apache License 2.0), and JUnit 4 (Eclipse Public License 1.0, test scope only).
