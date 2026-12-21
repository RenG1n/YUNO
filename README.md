# YUNO

YUNO is an independent Android client project. The current repository contains an early Compose-based application scaffold; streaming, account integration, and VPN routing are not yet implemented.

## License

This project is licensed under the **GNU General Public License v3.0 only**. See [LICENSE](LICENSE).

Unless a file says otherwise, source files contributed to this repository are intended to be distributed under GPL-3.0-only. When distributing modified versions, comply with the license's source-code, notice, and licensing requirements.

Third-party dependencies retain their own licenses. Any future third-party code or assets must be reviewed for license compatibility before inclusion. The project does not claim affiliation with or endorsement by YouTube or Google.

## Build

Open the project in Android Studio or run:

```bash
gradle :app:assembleDebug
```

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`.

## Current status

- [x] Android project scaffold
- [x] Jetpack Compose foundation
- [x] GitHub Actions debug build workflow
- [ ] Real video discovery and playback
- [ ] Search and subscriptions backed by a supported data source
- [ ] VPN service and configuration import
- [ ] Optional account integration
