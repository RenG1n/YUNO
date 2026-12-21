# YUNO VPN engine integration

YUNO pins the Xray-core `v26.11.9` source tag by its immutable commit `676eaf66f8f05d4d558ee7a74b4736623d3feeb9` (Go pseudo-version `v0.0.0-20261109052709-676eaf66f8f0`) as a separate Go module dependency and builds an Android AAR with gomobile in CI.

## Runtime bridge

- `xraybridge.Start(configJSON, tunFD)` sets `xray.tun.fd` and starts Xray from JSON.
- `xraybridge.Stop()` closes the active instance.
- The bridge imports Xray's normal protocol registrations and the `proxy/tun` inbound registration.
- Android owns the TUN descriptor. Xray duplicates it; the app must keep its original descriptor open until the service stops.

## Build

GitHub Actions installs Go 1.27, Android NDK 27.2.12479018 and gomobile, then generates `app/libs/xray.aar` before Gradle builds the APK.

For local builds, install Go 1.27, Android SDK/NDK 27.2.12479018, set `ANDROID_HOME`, then run `scripts/build-xray-aar.sh`.

## Safety boundary

This commit packages the engine bridge; it does not yet expose a user-facing VPN connection. A later Android `VpnService` implementation must create the TUN interface, build a validated Xray config, protect/bind Xray's own sockets to the physical network, and close the engine before closing the TUN descriptor. Do not claim a VPN connection is active until traffic tests pass.

## Licensing

Xray-core is distributed under MPL-2.0. Its license text is included at `LICENSES/XRAY-MPL-2.0.txt`. Xray remains a separate dependency; its license and notices must accompany distributed builds. See also https://github.com/XTLS/Xray-core/tree/v26.11.9.
