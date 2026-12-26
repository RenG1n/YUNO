# YUNO

YUNO is an independent Android YouTube client project built with Kotlin and Jetpack Compose. It uses NewPipe Extractor for public YouTube content discovery and AndroidX Media3 for playback.

The project is under active development. A successful CI build confirms compilation, not full runtime compatibility. YouTube extraction and playback must still be tested on physical devices and may be affected by upstream YouTube changes or anti-bot requirements.

## Implemented

- [x] Android app foundation and GitHub Actions debug APK build
- [x] YouTube search with paginated results
- [x] Video metadata, thumbnails and channel links
- [x] Video stream resolution and Media3 playback
- [x] Playback speed controls (0.5x–2x)
- [x] Playback quality ceiling selection (Auto, up to 2160p, subject to source availability)
- [x] Subtitle enable/disable and available audio/subtitle track selection
- [x] Local watch history and saved videos
- [x] Local channel subscriptions (device-local, not Google account sync)
- [x] Channel pages with avatar, banner, description, subscriber count when exposed by the extractor, verification state, and paginated video list
- [x] Subscription feed with bounded concurrent channel loading and manual refresh
- [x] Related-video recommendations based on the most recently watched video
- [x] Category-based discovery screen backed by real YouTube searches
- [x] Vertical Shorts-like feed with paging, active-item playback and watch-history recording
- [x] Shared dark/glass-inspired visual system
- [x] Parser for public Happ-compatible proxy links: VLESS, VMess, Shadowsocks, SOCKS5, Trojan and Hysteria2/Hy2
- [x] VPN configuration screen with clipboard paste, HTTPS subscription import, server list and deletion
- [x] AES-GCM encrypted local storage for proxy credentials using Android Keystore
- [x] Saved per-app VPN routing policy (YUNO-only or selected launchable apps; applied when the VPN service is completed)

## Current limitations

- The discovery screen is category-based search, not YouTube's personalized home/recommendation algorithm or official trending feed.
- The Shorts screen uses search results filtered for short videos. It is not the official Shorts API, feed ranking, or recommendation system.
- Local subscriptions are stored on this device only. Google/YouTube account sign-in and cloud synchronization are not implemented.
- Stream extraction can fail if YouTube changes its website/API behavior or requires additional anti-bot verification.
- Android VpnService and live proxy connections are not implemented yet. Per-app routing choices are stored locally but are not applied until the service is wired to Xray. The Xray Go bridge is built as an Android AAR in CI. Standard HTTPS subscriptions and public URI links can be imported and stored, but Happ encrypted subscriptions (`happ://crypto` / `happ://crypt`) and advanced Xray JSON arrays are not yet decrypted or imported.
- Runtime compatibility and playback quality need testing across Android versions and devices.

## Build

Open the project in Android Studio or run:

```bash
gradle :app:assembleDebug
```

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions also publishes the debug APK as a workflow artifact.

## License

This project is licensed under **GNU General Public License v3.0 only**. See [LICENSE](LICENSE).

Third-party dependencies retain their own licenses. YUNO is independent and is not affiliated with or endorsed by YouTube or Google.

## Просмотр, Shorts и настройки

Обычное видео, Shorts и мини-плеер используют один ExoPlayer в MediaSessionService. Кнопка и жест «Назад» сворачивают обычное видео в мини-плеер, если он включён. В настройках доступны Liquid Glass, мини-плеер, переход к следующему видео и фоновое воспроизведение при сворачивании или блокировке экрана. В меню плеера доступны варианты качества из дорожек самого потока. Выбранное ограничение сохраняется на устройстве.

GitHub Actions собирает Xray AAR, выполняет модульные тесты и собирает debug APK. Файл доступен в артефакте YUNO-debug успешного запуска рабочей ветки.
