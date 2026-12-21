# YUNO

YUNO is an independent Android YouTube client project built with Kotlin and Jetpack Compose. It uses NewPipe Extractor for public YouTube content discovery and AndroidX Media3 for playback.

The project is under active development. Some areas are working in the current implementation, while account integration, Shorts, the home feed, and VPN routing are not yet complete.

## Implemented

- [x] Android app foundation and GitHub Actions debug APK build
- [x] YouTube search with paginated results
- [x] Video metadata and thumbnails
- [x] Video stream resolution and Media3 playback
- [x] Playback speed controls (0.5x–2x)
- [x] Playback quality ceiling selection (Auto, up to 360p–2160p, subject to source availability)
- [x] Subtitle track enable/disable control (only when subtitle tracks are provided by the source)
- [x] Local watch history and saved videos
- [x] Local channel subscriptions and channel video feed
- [x] Related-video recommendations based on the most recently watched video
- [x] Shared dark/glass-inspired visual system

## Not yet implemented

- [ ] A real global home/recommendation feed
- [ ] Shorts browsing and vertical short-form player
- [ ] YouTube/Google account sign-in and cloud-synced subscriptions
- [ ] VPN service, app-level routing, and Happ-compatible configuration import
- [ ] Full player track selection UI (individual audio/subtitle language selection)
- [ ] Complete runtime compatibility testing across Android versions and devices

## Build

Open the project in Android Studio or run:

```bash
gradle :app:assembleDebug
```

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions also publishes the debug APK as a workflow artifact.

## License

This project is licensed under **GNU General Public License v3.0 only**. See [LICENSE](LICENSE).

Third-party dependencies retain their own licenses. YUNO is independent and is not affiliated with or endorsed by YouTube or Google.
