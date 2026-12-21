# YUNO VPN engine integration

YUNO packages Xray-core v26.11.9 from immutable commit
676eaf66f8f05d4d558ee7a74b4736623d3feeb9 as a separate Go module dependency and
builds an Android AAR with gomobile in GitHub Actions.

## Runtime bridge and Android service

- xraybridge.Start(configJSON, tunFD) starts Xray using the Android-owned TUN file descriptor.
- xraybridge.Stop() stops the active Xray instance.
- YunoVpnService creates the TUN interface, configures IPv4 and IPv6 default routes,
  and applies Android's per-app allow-list.
- Xray outbound sockets are bound to a physical network interface to avoid
  routing Xray's own connections back into the VPN tunnel.
- Network callbacks track non-VPN physical networks and attempt to restart
  Xray when the active interface changes.
- Runtime states and startup errors are persisted and broadcast to the UI.

## Supported configuration input

The current parser supports public share links and ordinary Xray JSON outbound
profiles/arrays for VLESS, VMess, Shadowsocks, SOCKS5, Trojan and Hysteria2.
When a JSON outbound is imported, YUNO retains the complete outbound object
(including Xray-only fields such as mux, sockopt, multi-server lists and
transport/TLS options) and only remaps its tag and canonical protocol name.
Public URI links are still generated from the supported share-link fields.
Encrypted Happ subscription containers (happ://crypto / happ://crypt) are
not supported because their decryption format has not been implemented.

The VPN screen includes a TCP endpoint diagnostic for TCP-based protocols. It
resolves the configured server on a physical network and measures TCP connection
time. Hysteria2 uses UDP, so a TCP probe is explicitly marked as inapplicable;
a real Xray handshake test is still needed. These diagnostics do not authenticate
to the proxy or prove that remote Internet traffic traverses the tunnel.

## Build

GitHub Actions installs Go 1.27, Android NDK 27.2.12479018 and gomobile, then
generates app/libs/xray.aar before Gradle builds the APK.

For local builds, install Go 1.27, Android SDK/NDK 27.2.12479018, set
ANDROID_HOME, then run scripts/build-xray-aar.sh.

## Known limitations and verification

- The 'YUNO only' routing mode is not available yet. Android's standard
  per-app VPN allow-list cannot include the VPN-owning application itself.
  A separate local-proxy architecture is needed for this mode.
- IPv6 routes are configured, but leak resistance has not been proven on
  physical devices or across all Android OEM implementations.
- Automatic network recovery is implemented, but Wi-Fi/mobile handover and
  repeated reconnect behaviour still require physical-device testing.
- A successful Xray start is not equivalent to a successful end-to-end
  Internet connectivity test through the proxy.
- Encrypted Happ subscription support and protocol-specific integration tests
  remain outstanding.

Do not claim leak-free operation or production readiness until these cases
have been tested on real Android devices.

## Licensing

Xray-core is distributed under MPL-2.0. Its license text is included at
LICENSES/XRAY-MPL-2.0.txt. Xray remains a separate dependency; its license and
notices must accompany distributed builds. See also
https://github.com/XTLS/Xray-core/tree/v26.11.9.


### WireGuard compatibility

The public `wireguard://` share-link format is supported alongside Xray JSON
WireGuard client outbounds. YUNO validates 32-byte private/public keys, peer
endpoint ports, local interface address CIDRs, allowed IP ranges, MTU and the
three-byte `reserved` parameter.

On Android, generated WireGuard outbounds set `noKernelTun: true` so Xray uses
its userspace stack rather than attempting to create an additional privileged
kernel TUN device. For imported JSON, the original outbound is preserved while
that Android-specific setting is forced on. WireGuard `remoteDNS` values must
be literal IP addresses; hostnames are rejected because Xray v26.11.9 parses
these values as numeric IP addresses internally.
