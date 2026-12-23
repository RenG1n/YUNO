# YUNO VPN engine integration

YUNO packages Xray-core v26.11.9 from immutable commit
676eaf66f8f05d4d558ee7a74b4736623d3feeb9 as a separate Go module dependency and
builds an Android AAR with gomobile in GitHub Actions.

## Runtime bridge and Android service

- xraybridge.Start(configJSON, tunFD) starts Xray using the Android-owned TUN file descriptor.
- xraybridge.StartLocalProxy(configJSON) starts Xray without a TUN descriptor for a loopback-only SOCKS inbound.
- xraybridge.Stop() stops the active process-wide Xray instance.
- YunoVpnService creates the TUN interface, configures IPv4 and IPv6 default routes,
  and applies Android's per-app allow-list.
- YunoLocalProxyService binds the local SOCKS inbound to 127.0.0.1:10808. A
  process-local ProxySelector routes YUNO HTTP requests through it; other Android
  applications are not included in this route.
- The Media3 player uses OkHttpDataSource with the same dynamic ProxySelector,
  so HLS/DASH/progressive playback follows the selected YUNO route as well.
- Coil image requests and Media3 playback share one OkHttp client. When the
  local route changes, active calls are cancelled and pooled sockets are evicted;
  the current media item is re-prepared at its previous position.
- NewPipe Extractor uses the same client, so search, metadata, comments and
  stream resolution follow the same route and are cancelled when it changes.
- Xray outbound sockets are bound to a physical network interface to avoid
  routing Xray's own connections back into the VPN tunnel.
- Network callbacks track non-VPN physical networks and attempt to restart
  Xray when the active interface changes.
- The local SOCKS service monitors Android's default network and restarts Xray
  after Wi-Fi/mobile handover. During the transition the SOCKS route remains
  active and pooled HTTP connections are invalidated; requests stay fail-closed.
- Both VPN modes require Android's internet-capable underlay/default network to
  report NET_CAPABILITY_VALIDATED before publishing CONNECTED. The local SOCKS
  mode also reevaluates readiness when capabilities change on the same Network
  object (for example, after a captive portal is cleared).
- CONNECTED still means Xray is running and Android validated the network; it
  does not prove successful proxy authentication or end-to-end app traffic.
- Runtime states and startup errors are persisted and broadcast to the UI.

## Supported configuration input

The current parser supports public share links and ordinary Xray JSON outbound
profiles/arrays for VLESS, VMess, Shadowsocks, SOCKS5, Trojan and Hysteria2.
Encrypted Happ subscription containers (happ://crypto / happ://crypt) are
not supported because their decryption format has not been implemented.

The VPN screen includes a direct TCP endpoint diagnostic for TCP-based protocols.
It resolves the configured server on a physical network and measures TCP
connection time; this does not authenticate to the proxy. For YUNO-only mode,
the live route diagnostic connects to the local SOCKS5 inbound, sends a CONNECT
request for www.youtube.com:443 through Xray, validates the TLS certificate chain
and hostname, then requests /generate_204 and requires a successful HTTP 2xx
response. This proves an HTTPS request/response through the configured Xray route,
but does not prove YouTube video extraction or playback, nor every app network
stack end-to-end. Hysteria2 is covered by the Xray route test rather than a
direct TCP port probe.

## Build and automated checks

GitHub Actions installs Go 1.27, Android NDK 27.2.12479018 and gomobile, then
generates app/libs/xray.aar before running the Android JVM unit tests and building
the debug APK.

The XrayConfigBuilder unit tests check that imported JSON outbounds retain
advanced fields (including mux, sockopt, packetEncoding and streamSettings),
that mismatched protocol definitions are rejected, that missing settings are
rejected, and that a TUN interface cannot be selected as the physical egress. Additional
cases cover VLESS Reality fields, Hysteria2 TLS/UDP mapping, SOCKS5 credentials,
and rejection of unsupported transports.

For local builds, install Go 1.27, Android SDK/NDK 27.2.12479018, set
ANDROID_HOME, then run scripts/build-xray-aar.sh.

## Known limitations and verification

- 'YUNO only' uses the local SOCKS route, not Android's system VpnService. The
  route is implemented for the app process, but still needs physical-device
  validation across NewPipe, Media3, image loading, DNS behaviour and app
  lifecycle. A failed local proxy must remain fail-closed; no direct fallback
  is intended while this mode is active.
- IPv6 routes are configured, but leak resistance has not been proven on
  physical devices or across all Android OEM implementations.
- Automatic network recovery is implemented for TUN and local SOCKS modes, but
  Wi-Fi/mobile handover and repeated reconnect behaviour still require
  physical-device testing.
- Local SOCKS mode is mutually exclusive with the system TUN mode because the
  embedded Go bridge intentionally permits only one Xray instance at a time.
- The UI deliberately labels a successful Xray start as 'Xray запущен · трафик не проверен'; it is not presented as verified proxy connectivity.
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
