# YUNO

YUNO is an independent Android YouTube client built with Kotlin, Jetpack Compose and AndroidX Media3. NewPipe Extractor provides public YouTube content metadata and stream extraction. Xray-core is integrated as a separate Go module and packaged as an Android AAR by GitHub Actions.

The project is under active development. A successful CI build confirms compilation, not full runtime compatibility. YouTube extraction, media playback, comments and real VPN traffic still require physical-device testing and may be affected by upstream service or Android platform changes.

## Implemented

- Dual-stack Cloudflare DNS upstreams (IPv4 and IPv6) with parallel queries; Xray queries both A and AAAA records. The Android VPN interface also advertises both Cloudflare IPv6 resolver addresses alongside its IPv4 resolvers. Both layers now consume one shared resolver list to prevent configuration drift.

- [x] Android app foundation and GitHub Actions debug APK build
- [x] YouTube search with paginated results and local recent-search history
- [x] Open YouTube watch, Shorts, live, embed and youtu.be links directly from Search
- [x] Receive shared YouTube URLs from the Android Share sheet (including while YUNO is already running)
- [x] Receive proxy share links, raw subscriptions, HTTPS subscription URLs and Xray JSON through Android Share sheet
- [x] Open VLESS, VMess, Shadowsocks, SOCKS5, Trojan, Hysteria2 and Happ protocol links directly in YUNO through Android deep links
- [x] Open YouTube playlist links with real playlist metadata and paginated contents
- [x] Video metadata, thumbnails, channel links and upload-date labels
- [x] Video stream resolution and Media3 playback
- [x] Background playback through MediaSessionService with Android media notification and system controls
- [x] Save watch position periodically and resume playback from the previous position
- [x] Picture-in-Picture playback on Android 8+ with a player-only PiP layout
- [x] Optional auto-enter PiP on Android 12+ after PiP has been enabled once
- [x] Playback speed controls (0.5x–2x)
- [x] Playback quality ceiling selection (Auto, up to 2160p, subject to source availability)
- [x] Subtitle enable/disable and selection of available audio/subtitle tracks
- [x] On-demand YouTube comments with automatic pagination while scrolling, retry after failures, author badges, pinned state and creator hearts
- [x] Related-video queue and optional local auto-play-next preference
- [x] Video information panel with description, views, likes, upload date and channel information
- [x] Local watch history and saved videos
- [x] Local channel subscriptions (device-local, not Google account sync)
- [x] Channel pages with avatar, banner, description, subscriber count when exposed by the extractor, verification state and paginated video list
- [x] Subscription feed sorted by upload date, newest first, with automatic per-channel pagination as the list is scrolled
- [x] Related-video suggestions based on the most recently watched video
- [x] Category-based discovery backed by real YouTube searches
- [x] Vertical Shorts feed using NewPipe's short-form metadata rather than duration alone
- [x] Shorts playback on the shared MediaSession player and the same VPN-aware OkHttp route as regular video playback
- [x] Shared dark/glass-inspired visual system
- [x] Public proxy URI parsing for VLESS, VMess, Shadowsocks, SOCKS5, Trojan and Hysteria2/Hy2
- [x] WireGuard import from Xray JSON outbound profiles (generic `wireguard://` share links are not supported)
- [x] Xray JSON outbound and outbound-array import for VLESS, VMess, Shadowsocks, SOCKS5, Trojan, Hysteria2/Hy2 and WireGuard
- [x] HTTPS subscription import and clipboard-paste workflow
- [x] AES-GCM encrypted local proxy-profile storage using Android Keystore
- [x] Android VpnService with a TUN interface and Xray Go engine
- [x] Per-app VPN routing for explicitly selected launchable apps
- [x] Local SOCKS-based YUNO-only routing for NewPipe Extractor, Coil images and Media3 OkHttp requests, isolated from other app processes
- [x] Fail-closed local route after Xray startup/health failure, restored from saved routing state before HTTP clients start on app relaunch
- [x] Physical-network change detection and tunnel engine restart/recovery handling
- [x] Xray Java binding and native library presence verified in every ABI APK during CI
- [x] Native Xray running-state checks after startup and during service health monitoring
- [x] Direct TCP reachability diagnostic for TCP-based proxy endpoints, with IPv4 and IPv6 DNS/TCP results reported separately
- [x] YUNO-only route diagnostic using SOCKS5 CONNECT with RFC 1928 reply-code explanations, certificate-validated TLS, and an HTTP response check against YouTube's `/generate_204` endpoint
- [x] Configurable periodic YouTube HTTPS route health checks (15–120 seconds, 45 seconds by default) with sequential backup-profile failover after two consecutive failures
- [x] Optional launch-time auto-connect to the previously selected server in YUNO-only mode (disabled by default)
- [x] Neighbor-country server selection with country profiles inferred from explicit labels or country-code hostnames, including Russia and its land-border neighbors

## Current limitations

- The discovery screen is category-based search and recommendations related to the last watched video. It is not YouTube's personalized home feed, private recommendation algorithm or official trending feed.
- The Shorts feed uses public search results filtered by NewPipe's short-form metadata. It is not the official Shorts API, ranking system or recommendation feed.
- Local subscriptions are stored on this device only. Google/YouTube sign-in, cloud synchronization and subscription management through the user's YouTube account are not implemented.
- NewPipe Extractor may stop working temporarily if YouTube changes its website/API or requires additional anti-bot verification. Some videos may be unavailable because of age, region, account or DRM restrictions.
- Happ encrypted subscription containers (happ://crypto / happ://crypt / happ://crypt5) are deliberately rejected because their private decryption keys are not available to YUNO. Import support is limited to the public URI and Xray JSON formats handled by the parser; not every advanced Happ/Xray feature has been verified.
- YUNO-only routing uses a local Xray SOCKS service inside the app process. NewPipe Extractor, Coil image loading and Media3 playback share its process-local HTTP proxy route. After an Xray startup or health failure, the local HTTP selector stays pinned to loopback until the user explicitly disconnects or reconnects; the guard is restored on app relaunch from the saved routing state. The system TUN mode remains separate and routes only selected third-party apps. The local route still needs physical-device checks for DNS, failure and lifecycle behaviour; arbitrary native sockets are not automatically captured by the Java proxy selector.
- VPN CONNECTED is published only while the native Xray instance reports itself running and Android reports a validated internet-capable underlay/default network (for both TUN and YUNO-only modes). It still does not prove that the configured server authenticated or that application Internet traffic successfully passed through the route. If the physical underlay disappears, the TUN service passes an explicit empty network array to Android (no underlying network); it does not pass `null`, which would mean using the system default network.
- The direct server check resolves the proxy endpoint through the selected physical network and probes IPv4 and IPv6 addresses separately, with an independent timeout budget for each family. Missing DNS records or TCP failure for one family are shown separately; a successful other family still counts as endpoint reachable. This is a proxy-endpoint check, not a full VPN-traffic test. In YUNO-only mode, the route diagnostic additionally performs SOCKS5 CONNECT and translates standard SOCKS5 reply codes (general failure, policy denial, network/host unreachable, refused connection, expired TTL, unsupported command/address type) into separate explanations and displays the raw hexadecimal REP code for support/debugging; it then validates the TLS certificate and hostname, requests YouTube's `/generate_204` endpoint and requires an HTTP 2xx response through Xray. This verifies one HTTPS request/response path, but does not prove that video extraction, playback, every CDN, DNS handling or native-socket traffic works. The selected-app TUN mode cannot currently be end-to-end tested from YUNO itself because YUNO is deliberately excluded from its own VPN allow-list. Hysteria2 uses UDP and is not assessed by the direct TCP check.
- YouTube route health checks, backup-profile failover and launch-time auto-connect currently apply to the YUNO-only local SOCKS route. The selected-app TUN mode does not use this HTTPS health check. Launch-time auto-connect is opt-in, disabled by default, and uses the previously selected server rather than automatically choosing a neighboring country. Neighbor-country selection supports Russia as an origin country and lists its land-border neighbors; it only selects profiles already imported by the user. Country detection uses explicit profile labels or country-code hostnames and does not geolocate arbitrary IP addresses. Users can manually assign a country to an imported profile when its endpoint is an IP address or cannot be recognized; this metadata is stored locally on the device and does not alter the proxy endpoint.
- IPv4/IPv6 routing, DNS handling, Wi-Fi-to-mobile recovery, battery behavior and proxy traffic must be tested on physical devices before the VPN can be called production-ready.
- Background playback compiles into the app but still needs physical-device checks for media notification, lock-screen controls, audio focus, headphone disconnect and task removal.
- Picture-in-Picture compiles into the app but still needs testing with actual devices and Android launchers.
- Android Share-sheet and protocol deep-link intake handle YouTube links and supported VPN configuration text/JSON/URIs. They still need testing against different source apps, URL handlers and their share payload formats.
- The current build is a debug APK. Release signing, Play distribution and device-specific QA remain future work.

## Build

Open the project in Android Studio or run the Gradle task :app:assembleDebug.

Gradle produces one standalone debug APK per ABI in app/build/outputs/apk/debug/. GitHub Actions publishes separate artifacts: YUNO-debug-arm64-v8a, YUNO-debug-armeabi-v7a, YUNO-debug-x86 and YUNO-debug-x86_64. Choose the ABI matching the Android device; most modern Android phones use arm64-v8a. CI runs on pushes to branches and pull requests targeting main.

## License

This project is licensed under GNU General Public License v3.0 only. See LICENSE.

Third-party dependencies retain their own licenses. YUNO is independent and is not affiliated with or endorsed by YouTube or Google.
