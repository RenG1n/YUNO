# YUNO

YUNO is an independent Android YouTube client built with Kotlin, Jetpack Compose and AndroidX Media3. NewPipe Extractor provides public YouTube content metadata and stream extraction. Xray-core is integrated as a separate Go module and packaged as an Android AAR by GitHub Actions.

The project is under active development. A successful CI build confirms compilation, not full runtime compatibility. YouTube extraction, media playback and real VPN traffic still require physical-device testing and may be affected by upstream service or Android platform changes.

## Implemented

- [x] Android app foundation and GitHub Actions debug APK build
- [x] YouTube search with paginated results
- [x] Video metadata, thumbnails, channel links and stream resolution
- [x] Media3 playback with speed, quality ceiling and available audio/subtitle track selection
- [x] Local watch history, saved videos and watch-position resume
- [x] Local video playlists: create, add current video, open, reorder and remove individual items
- [x] Local channel subscriptions (device-local, not Google account sync)
- [x] Channel pages and paginated channel video lists
- [x] Category-based discovery backed by real YouTube searches
- [x] Shorts-like vertical feed with active-item playback and paging
- [x] Shared dark/glass-inspired visual system
- [x] Public proxy URI parsing for VLESS, VMess, Shadowsocks, SOCKS5, Trojan and Hysteria2/Hy2
- [x] Xray JSON outbound import and encrypted local proxy-profile storage
- [x] HTTPS subscription import and clipboard paste
- [x] Android VpnService with Xray Go engine and per-app routing for selected external apps
- [x] Physical-network change detection and VPN reconnect handling

## Current limitations

- Local playlists, history, saved videos and channel subscriptions are stored on this device. They do not synchronize with a Google/YouTube account.
- The discovery screen is category-based search, not YouTube's personalized home feed or official trending feed.
- The Shorts screen uses public search results filtered for short-form content. It is not the official Shorts API, ranking or recommendation feed.
- NewPipe Extractor may stop working temporarily if YouTube changes its website/API or requires additional anti-bot verification.
- Encrypted Happ containers (happ://crypto, happ://crypt and happ://crypt5) are deliberately unsupported; YUNO does not have Happ's private decryption keys. Standard public links and supported Xray JSON formats can be imported.
- YUNO-only VPN routing is deliberately blocked pending a separate local-proxy design. Per-app routing currently targets explicitly selected external apps.
- VPN CONNECTED means the Xray start call returned successfully; it does not prove that proxy authentication or end-to-end Internet traffic worked.
- The current proxy diagnostic tests TCP reachability only. It does not authenticate to the proxy or validate UDP/Hysteria2 traffic.
- IPv4/IPv6 routing, DNS leak resistance, network handover, battery use and proxy traffic need testing on physical Android devices.
- The current build is a debug APK. Release signing and device-specific QA remain future work.

## Local playlists

YUNO supports up to 20 local playlists with up to 100 videos per playlist. Playlists are stored in app-private SharedPreferences on this device. Temporary stream URLs are not persisted; the stream is resolved again when a user starts playback.

## Build

Open the project in Android Studio or run the Gradle task `:app:assembleDebug`.

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions publishes the APK as a `YUNO-debug` workflow artifact.

## License

This project is licensed under **GNU General Public License v3.0 only**. See [LICENSE](LICENSE).

Third-party dependencies retain their own licenses. YUNO is independent and is not affiliated with or endorsed by YouTube or Google.
